package com.lightnotes.app.core.cache

import android.os.SystemClock
import androidx.collection.LongSparseArray
import androidx.collection.MutableLongSet
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.core.model.NoteIdRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Velocity-adaptive sliding window Note cache backed by a flat primitive LongArray handle index
 * and LongSparseArray<Note> payload store. Tracks scroll velocity with a zero-allocation
 * 4 x 500ms ring buffer (2-second window).
 */
class AdaptiveNoteCache(
    private val scope: CoroutineScope,
    private val fetchNotesByIds: suspend (List<String>) -> List<Note>,
    private val onRangeLoaded: (startPosition: Int, count: Int) -> Unit,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clockMs: () -> Long = { SystemClock.uptimeMillis() },
    private val burstThresholdPxPerSec: Float = DEFAULT_BURST_THRESHOLD_PX_PER_SEC,
    private val settleThresholdPxPerSec: Float = DEFAULT_SETTLE_THRESHOLD_PX_PER_SEC
) {
    companion object {
        const val NORMAL_CAPACITY = 30
        const val BURST_CAPACITY = 120
        const val NORMAL_PREFETCH = 20
        const val BURST_PREFETCH = 50
        const val TOP_EVICT_MARGIN = 10
        const val BOTTOM_EVICT_MARGIN = 15

        private const val BUCKET_COUNT = 4
        private const val BUCKET_MS = 500L
        private const val WINDOW_MS = 2000L
        const val DEFAULT_BURST_THRESHOLD_PX_PER_SEC = 1500f
        const val DEFAULT_SETTLE_THRESHOLD_PX_PER_SEC = 400f
    }

    private var indexHandles: LongArray = LongArray(0)
    private val payloadCache = LongSparseArray<Note>(BURST_CAPACITY)
    private val inFlightHandles = MutableLongSet()
    private val protectedHandles = MutableLongSet()

    // 4 x 500ms ring buffer for zero-allocation 2-second scroll velocity tracking
    private val bucketDistances = IntArray(BUCKET_COUNT)
    private val bucketStartTimes = LongArray(BUCKET_COUNT) { -1L }
    private var currentBucket = 0

    var currentCapacity: Int = NORMAL_CAPACITY
        private set
    var currentPrefetchChunk: Int = NORMAL_PREFETCH
        private set
    var isBurstMode: Boolean = false
        private set
    var currentVelocityPxPerSec: Float = 0f
        private set

    private var lastFirstVisible = 0
    private var lastLastVisible = 0
    private var hasSeenFullIndex = false

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    val size: Int
        get() = indexHandles.size

    val cachedCount: Int
        get() = payloadCache.size()

    fun seedInitialPage(notes: List<Note>) {
        if (notes.isEmpty() || hasSeenFullIndex) return
        val handles = LongArray(notes.size)
        for (i in notes.indices) {
            val note = notes[i]
            val h = NoteIdRegistry.intern(note.globalId)
            handles[i] = h
            payloadCache.put(h, note)
        }
        if (indexHandles.isEmpty()) {
            indexHandles = handles
        }
    }

    fun handleAt(position: Int): Long {
        val handles = indexHandles
        return if (position in handles.indices) handles[position] else NoteIdRegistry.INVALID_HANDLE
    }

    fun copyHandles(): LongArray = indexHandles.copyOf()

    fun getAt(position: Int): Note? {
        val handle = handleAt(position)
        return if (handle == NoteIdRegistry.INVALID_HANDLE) null else payloadCache.get(handle)
    }

    fun getByHandle(handle: Long): Note? {
        return if (handle == NoteIdRegistry.INVALID_HANDLE) null else payloadCache.get(handle)
    }

    fun updateIndex(newHandles: LongArray, visibleStart: Int = lastFirstVisible, visibleEnd: Int = lastLastVisible) {
        val wasFirstFullIndex = !hasSeenFullIndex
        hasSeenFullIndex = true
        indexHandles = newHandles
        // Drop cached payloads for handles no longer in the active view and refresh visible slice
        if (payloadCache.size() > 0) {
            protectedHandles.clear()
            for (h in newHandles) {
                protectedHandles.add(h)
            }
            for (i in payloadCache.size() - 1 downTo 0) {
                val k = payloadCache.keyAt(i)
                if (!protectedHandles.contains(k)) {
                    payloadCache.removeAt(i)
                }
            }
            protectedHandles.clear()
        }

        if (newHandles.isEmpty()) {
            _isLoading.value = false
            return
        }

        val safeStart = visibleStart.coerceIn(0, newHandles.lastIndex)
        val safeEnd = visibleEnd.coerceIn(safeStart, newHandles.lastIndex)
        lastFirstVisible = safeStart
        lastLastVisible = safeEnd

        // Skip re-fetching seeded handles on the very first full index arrival; refresh on subsequent DB mutations
        val prefetchEnd = minOf(newHandles.size, safeStart + currentPrefetchChunk)
        requestSlice(safeStart, maxOf(prefetchEnd - safeStart, safeEnd - safeStart + 1), forceRefresh = !wasFirstFullIndex)
    }

    fun onMissingSlot(position: Int) {
        if (position !in indexHandles.indices) return
        val start = maxOf(0, position - 2)
        requestSlice(start, currentPrefetchChunk, forceRefresh = false)
    }

    fun onScrollDelta(absDy: Int, firstVisible: Int, lastVisible: Int, scrollingDown: Boolean = true) {
        if (indexHandles.isNotEmpty()) {
            lastFirstVisible = firstVisible.coerceIn(0, indexHandles.lastIndex)
            lastLastVisible = lastVisible.coerceIn(lastFirstVisible, indexHandles.lastIndex)
        }

        val now = clockMs()
        advanceBuckets(now)
        if (absDy > 0) {
            bucketDistances[currentBucket] += absDy
        }

        val velocity = computeWindowVelocity(now)
        currentVelocityPxPerSec = velocity

        if (!isBurstMode && velocity >= burstThresholdPxPerSec) {
            isBurstMode = true
            currentCapacity = BURST_CAPACITY
            currentPrefetchChunk = BURST_PREFETCH
            _isLoading.value = true
            val prefetchStart = if (scrollingDown) {
                lastFirstVisible
            } else {
                maxOf(0, lastFirstVisible - BURST_PREFETCH / 2)
            }
            requestSlice(prefetchStart, BURST_PREFETCH, forceRefresh = false)
        } else if (isBurstMode && velocity <= settleThresholdPxPerSec) {
            evictOutsideWindowAndShrink(lastFirstVisible, lastLastVisible)
        } else if (absDy > 0 && indexHandles.isNotEmpty()) {
            val aheadStart = if (scrollingDown) lastLastVisible else maxOf(0, lastFirstVisible - currentPrefetchChunk)
            requestSlice(aheadStart, currentPrefetchChunk, forceRefresh = false)
        }
    }

    fun onScrollSettled(firstVisible: Int, lastVisible: Int) {
        onScrollDelta(0, firstVisible, lastVisible, scrollingDown = true)
    }

    fun putNotes(notes: List<Note>) {
        for (note in notes) {
            val handle = NoteIdRegistry.intern(note.globalId)
            payloadCache.put(handle, note)
        }
        trimToCapacity(lastFirstVisible, lastLastVisible)
    }

    fun evictOutsideWindowAndShrink(firstVisible: Int, lastVisible: Int) {
        isBurstMode = false
        currentCapacity = NORMAL_CAPACITY
        currentPrefetchChunk = NORMAL_PREFETCH
        _isLoading.value = false

        if (indexHandles.isEmpty()) {
            payloadCache.clear()
            return
        }

        val clampedFirst = firstVisible.coerceIn(0, indexHandles.lastIndex)
        val clampedLast = lastVisible.coerceIn(clampedFirst, indexHandles.lastIndex)
        val keepStart = maxOf(0, clampedFirst - TOP_EVICT_MARGIN)
        val keepEnd = minOf(indexHandles.lastIndex, clampedLast + BOTTOM_EVICT_MARGIN)

        protectedHandles.clear()
        for (i in keepStart..keepEnd) {
            protectedHandles.add(indexHandles[i])
        }
        for (i in payloadCache.size() - 1 downTo 0) {
            if (!protectedHandles.contains(payloadCache.keyAt(i))) {
                payloadCache.removeAt(i)
            }
        }
        protectedHandles.clear()

        trimToCapacity(clampedFirst, clampedLast)
    }

    private fun trimToCapacity(firstVisible: Int, lastVisible: Int) {
        if (payloadCache.size() <= currentCapacity || indexHandles.isEmpty()) return

        val center = (firstVisible + lastVisible) / 2
        val halfCap = currentCapacity / 2
        val keepStart = (center - halfCap).coerceIn(0, indexHandles.lastIndex)
        val keepEnd = (keepStart + currentCapacity - 1).coerceAtMost(indexHandles.lastIndex)

        protectedHandles.clear()
        for (i in keepStart..keepEnd) {
            protectedHandles.add(indexHandles[i])
        }
        for (i in payloadCache.size() - 1 downTo 0) {
            if (payloadCache.size() <= currentCapacity) break
            if (!protectedHandles.contains(payloadCache.keyAt(i))) {
                payloadCache.removeAt(i)
            }
        }
        protectedHandles.clear()
    }

    private fun requestSlice(startPos: Int, count: Int, forceRefresh: Boolean) {
        val handles = indexHandles
        if (handles.isEmpty() || count <= 0) return

        val start = startPos.coerceIn(0, handles.lastIndex)
        val idsToFetch = ArrayList<String>(count)
        val requestedHandles = LongArray(count)
        var reqCount = 0
        var lastTouchedPos = start
        var i = start

        while (i < handles.size && reqCount < count) {
            val h = handles[i]
            if (h != NoteIdRegistry.INVALID_HANDLE) {
                val needFetch = forceRefresh || payloadCache.get(h) == null
                if (needFetch && !inFlightHandles.contains(h)) {
                    val globalId = NoteIdRegistry.resolve(h)
                    if (globalId != null) {
                        inFlightHandles.add(h)
                        requestedHandles[reqCount++] = h
                        idsToFetch.add(globalId)
                        lastTouchedPos = i
                    }
                }
            }
            if (forceRefresh && i - start + 1 >= count) break
            i++
        }

        if (reqCount == 0) {
            if (!isBurstMode) _isLoading.value = false
            return
        }

        if (isBurstMode) {
            _isLoading.value = true
        }

        scope.launch(ioDispatcher) {
            try {
                val loaded = fetchNotesByIds(idsToFetch)
                withContext(mainDispatcher) {
                    for (note in loaded) {
                        val h = NoteIdRegistry.intern(note.globalId)
                        payloadCache.put(h, note)
                    }
                    for (j in 0 until reqCount) {
                        inFlightHandles.remove(requestedHandles[j])
                    }
                    trimToCapacity(lastFirstVisible, lastLastVisible)
                    if (!isBurstMode && inFlightHandles.isEmpty()) {
                        _isLoading.value = false
                    }
                    val updatedCount = minOf(lastTouchedPos - start + 1, indexHandles.size - start)
                    if (start < indexHandles.size && updatedCount > 0) {
                        onRangeLoaded(start, updatedCount)
                    }
                }
            } catch (_: Throwable) {
                withContext(mainDispatcher) {
                    for (j in 0 until reqCount) {
                        inFlightHandles.remove(requestedHandles[j])
                    }
                    if (!isBurstMode && inFlightHandles.isEmpty()) {
                        _isLoading.value = false
                    }
                }
            }
        }
    }

    private fun advanceBuckets(now: Long) {
        val lastStart = bucketStartTimes[currentBucket]
        if (lastStart < 0L) {
            bucketStartTimes[currentBucket] = now
            return
        }
        val elapsed = now - lastStart
        if (elapsed >= WINDOW_MS) {
            for (i in 0 until BUCKET_COUNT) {
                bucketDistances[i] = 0
                bucketStartTimes[i] = -1L
            }
            currentBucket = 0
            bucketStartTimes[0] = now
        } else if (elapsed >= BUCKET_MS) {
            val steps = (elapsed / BUCKET_MS).toInt().coerceAtMost(BUCKET_COUNT)
            for (s in 1..steps) {
                currentBucket = (currentBucket + 1) % BUCKET_COUNT
                bucketDistances[currentBucket] = 0
                bucketStartTimes[currentBucket] = lastStart + s * BUCKET_MS
            }
        }
    }

    private fun computeWindowVelocity(now: Long): Float {
        var totalDistance = 0L
        for (i in 0 until BUCKET_COUNT) {
            val start = bucketStartTimes[i]
            if (start >= 0L && (now - start) < WINDOW_MS) {
                totalDistance += bucketDistances[i]
            }
        }
        return (totalDistance * 1000f) / WINDOW_MS
    }
}

package com.lightnotes.app

import android.view.View
import androidx.collection.MutableLongSet
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.test.core.app.ApplicationProvider
import com.lightnotes.app.core.cache.AdaptiveNoteCache
import com.lightnotes.app.core.model.Note
import com.lightnotes.app.core.model.NoteIdRegistry
import com.lightnotes.app.data.AppDatabase
import com.lightnotes.app.platform.DeviceIdentityProvider
import com.lightnotes.app.storage.repository.LocalNoteRepository
import com.lightnotes.app.ui.MainActivity
import com.lightnotes.app.ui.NotesAdapter
import androidx.test.core.app.ActivityScenario
import com.lightnotes.app.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdaptiveCacheAndRegistryTest {

    @Before
    fun setUp() {
        NoteIdRegistry.clear()
    }

    @After
    fun tearDown() {
        NoteIdRegistry.clear()
    }

    @Test
    fun testNoteIdRegistryFnv1aRoundTripLinearProbeCollisionAndEviction() {
        val total = 500
        val ids = (0 until total).map { "uuid-note-$it" }
        val handles = NoteIdRegistry.internAll(ids)

        assertEquals(total, handles.size)
        val uniqueHandles = MutableLongSet(total)
        for (i in 0 until total) {
            val h = handles[i]
            assertNotEquals(NoteIdRegistry.INVALID_HANDLE, h)
            assertEquals("Deterministic FNV-1a hash", NoteIdRegistry.hash64(ids[i]), h)
            assertTrue("Handle $h must be unique", uniqueHandles.add(h))
            assertEquals("Idempotent interning", h, NoteIdRegistry.intern(ids[i]))
            assertEquals("Reverse lookup", ids[i], NoteIdRegistry.resolve(h))
        }
        assertEquals(total, uniqueHandles.size)

        val resolvedBatch = NoteIdRegistry.resolveAll(uniqueHandles)
        assertEquals(total, resolvedBatch.size)
        assertTrue(resolvedBatch.containsAll(ids))

        // Linear-probe collision safety: force two distinct IDs to share the exact same initial 64-bit hash
        val forcedHash = 0x123456789ABCDEF0L
        val colA = "collision-id-alpha"
        val colB = "collision-id-beta"
        val hA = NoteIdRegistry.internWithHash(colA, forcedHash)
        val hB = NoteIdRegistry.internWithHash(colB, forcedHash)

        assertEquals(forcedHash, hA)
        assertEquals(forcedHash + 1L, hB)
        assertEquals(colA, NoteIdRegistry.resolve(hA))
        assertEquals(colB, NoteIdRegistry.resolve(hB))

        // Evicting colA leaves tombstone so colB remains resolvable AND re-interning colB keeps hB
        NoteIdRegistry.evict(hA)
        assertNull(NoteIdRegistry.resolve(hA))
        assertEquals(colB, NoteIdRegistry.resolve(hB))
        assertEquals(hB, NoteIdRegistry.internWithHash(colB, forcedHash))

        // Re-interning colA reuses the evicted slot hA cleanly
        val reInternedA = NoteIdRegistry.internWithHash(colA, forcedHash)
        assertEquals(hA, reInternedA)
        assertEquals(colA, NoteIdRegistry.resolve(reInternedA))
    }

    @Test
    fun testVelocitySpikeExpandsToBurstCapacityAndTogglesLoadingState() {
        var nowMs = 1000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val pendingFetch = CompletableDeferred<List<Note>>()
        var requestedBatchSize = 0
        var lastRangeCount = 0

        val cache = AdaptiveNoteCache(
            scope = scope,
            fetchNotesByIds = { ids ->
                if (ids.size <= AdaptiveNoteCache.NORMAL_PREFETCH) {
                    ids.map { Note(globalId = it, title = it) }
                } else {
                    requestedBatchSize = ids.size
                    pendingFetch.await()
                }
            },
            onRangeLoaded = { _, count -> lastRangeCount = count },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            clockMs = { nowMs }
        )

        val handles = NoteIdRegistry.internAll((0 until 150).map { "burst-note-$it" })
        cache.updateIndex(handles, visibleStart = 0, visibleEnd = 10)

        assertFalse(cache.isBurstMode)
        assertEquals(AdaptiveNoteCache.NORMAL_CAPACITY, cache.currentCapacity)
        assertEquals(AdaptiveNoteCache.NORMAL_PREFETCH, cache.currentPrefetchChunk)
        assertFalse(cache.isLoading.value)

        // Simulate high-speed scroll spike: 2000px + 2000px within 500ms -> 2000 px/s >= 1500 px/s
        cache.onScrollDelta(absDy = 2000, firstVisible = 10, lastVisible = 20, scrollingDown = true)
        nowMs = 1500L
        cache.onScrollDelta(absDy = 2000, firstVisible = 20, lastVisible = 30, scrollingDown = true)

        assertTrue("Cache must enter burst mode on velocity spike", cache.isBurstMode)
        assertEquals(AdaptiveNoteCache.BURST_CAPACITY, cache.currentCapacity)
        assertEquals(AdaptiveNoteCache.BURST_PREFETCH, cache.currentPrefetchChunk)
        assertTrue("Loading state must be true during burst mode", cache.isLoading.value)
        assertEquals("Burst prefetch must request 50 notes", AdaptiveNoteCache.BURST_PREFETCH, requestedBatchSize)

        pendingFetch.complete((20 until 70).map { Note(globalId = "burst-note-$it", title = "Title $it") })
        assertTrue(lastRangeCount > 0)
        scope.cancel()
    }

    @Test
    fun testSustainedTwoSecondSlowdownEvictsTopAndShrinksCapacityPreservingIndex() {
        var nowMs = 1000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val cache = AdaptiveNoteCache(
            scope = scope,
            fetchNotesByIds = { ids -> ids.map { Note(globalId = it, title = it) } },
            onRangeLoaded = { _, _ -> },
            ioDispatcher = Dispatchers.Unconfined,
            mainDispatcher = Dispatchers.Unconfined,
            clockMs = { nowMs }
        )

        val allIds = (0 until 100).map { "window-note-$it" }
        val handles = NoteIdRegistry.internAll(allIds)
        cache.updateIndex(handles, visibleStart = 0, visibleEnd = 10)

        // Trigger burst mode and populate 80 notes (0..79)
        cache.onScrollDelta(absDy = 4000, firstVisible = 0, lastVisible = 10)
        assertTrue(cache.isBurstMode)
        assertEquals(AdaptiveNoteCache.BURST_CAPACITY, cache.currentCapacity)

        cache.putNotes((0 until 80).map { Note(globalId = "window-note-$it", title = "Note $it") })
        assertEquals(80, cache.cachedCount)

        // Advance clock by > 2 seconds so 2-second average drops to 0 (below settle threshold)
        nowMs = 3500L
        cache.onScrollSettled(firstVisible = 50, lastVisible = 60)

        assertFalse("Cache must exit burst mode after 2s slowdown", cache.isBurstMode)
        assertEquals(AdaptiveNoteCache.NORMAL_CAPACITY, cache.currentCapacity)
        assertEquals(AdaptiveNoteCache.NORMAL_PREFETCH, cache.currentPrefetchChunk)
        assertFalse("Loading indicator must hide on slowdown", cache.isLoading.value)

        // Index size must remain strictly intact (100 handles)
        assertEquals(100, cache.size)

        // Top entries above firstVisible - 10 (50 - 10 = 40 -> positions 0..39) must be evicted
        assertNull("Position 0 must be evicted", cache.getAt(0))
        assertNull("Position 39 must be evicted", cache.getAt(39))
        // Far bottom entries below lastVisible + 15 (60 + 15 = 75 -> positions 76..79) must be evicted
        assertNull("Position 78 must be evicted", cache.getAt(78))
        // Viewport entries remain cached and count is bounded to <= 30
        assertNotNull("Visible position 50 must stay cached", cache.getAt(50))
        assertNotNull("Visible position 60 must stay cached", cache.getAt(60))
        assertTrue("Cached count (${cache.cachedCount}) must shrink to <= 30", cache.cachedCount <= AdaptiveNoteCache.NORMAL_CAPACITY)
        scope.cancel()
    }

    @Test
    fun testRoomPaginatedIdQueryAndSliceFetch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = AppDatabase.getDatabase(context)
        val repo = LocalNoteRepository(db, DeviceIdentityProvider.getInstance(context))

        try {
            for (i in 0 until 5) {
                repo.saveNote(
                    Note(
                        globalId = "page-note-$i",
                        title = "Paginated $i",
                        content = "Body content $i",
                        updatedAtUtc = 1000L + i
                    )
                )
            }

            val handles = repo.observeActiveNoteIds().first()
            assertEquals(5, handles.size)

            val firstTwoIds = listOfNotNull(
                NoteIdRegistry.resolve(handles[0]),
                NoteIdRegistry.resolve(handles[1])
            )
            val slice = repo.getNotesByGlobalIds(firstTwoIds)
            assertEquals(2, slice.size)
        } finally {
            for (i in 0 until 5) {
                repo.permanentlyDelete("page-note-$i")
            }
        }
    }

    @Test
    fun testEnterSelectionModeViaSelectButtonAndLongPressWithoutCrash() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = AppDatabase.getDatabase(context)
        val repo = LocalNoteRepository(db, DeviceIdentityProvider.getInstance(context))

        runBlocking {
            for (i in 0 until 6) {
                repo.saveNote(
                    Note(
                        globalId = "select-note-$i",
                        title = "Selectable $i",
                        content = "- [ ] Item $i",
                        updatedAtUtc = 5000L + i
                    )
                )
            }
        }

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                val deadline = System.currentTimeMillis() + 3000L
                var bound = false
                while (!bound && System.currentTimeMillis() < deadline) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    scenario.onActivity { activity ->
                        val rv = activity.findViewById<RecyclerView>(R.id.rvNotes)
                        if ((rv.adapter?.itemCount ?: 0) > 0) {
                            rv.measure(
                                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                            )
                            rv.layout(0, 0, 1080, 1920)
                            bound = rv.findViewHolderForAdapterPosition(0) != null
                        }
                    }
                    if (!bound) Thread.sleep(25)
                }

                scenario.onActivity { activity ->
                    val rv = activity.findViewById<RecyclerView>(R.id.rvNotes)
                    val btnSelect = activity.findViewById<View>(R.id.btnSelect)
                    val selectionToolbar = activity.findViewById<View>(R.id.selectionToolbar)
                    val btnCloseSelection = activity.findViewById<View>(R.id.btnCloseSelection)

                    // 1. Enter selection mode via Select button and exit
                    btnSelect.performClick()
                    assertEquals(View.VISIBLE, selectionToolbar.visibility)
                    rv.measure(
                        View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                    )
                    rv.layout(0, 0, 1080, 1920)
                    btnCloseSelection.performClick()
                    assertEquals(View.GONE, selectionToolbar.visibility)

                    // 2. Enter selection mode via card long-press
                    val firstCard = rv.findViewHolderForAdapterPosition(0)?.itemView
                    assertNotNull("First card must be laid out", firstCard)
                    firstCard!!.performLongClick()
                    assertEquals(View.VISIBLE, selectionToolbar.visibility)
                    rv.measure(
                        View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                    )
                    rv.layout(0, 0, 1080, 1920)
                    btnCloseSelection.performClick()
                    assertEquals(View.GONE, selectionToolbar.visibility)
                }
            }
        } finally {
            runBlocking {
                for (i in 0 until 6) {
                    repo.permanentlyDelete("select-note-$i")
                }
            }
        }
    }
}

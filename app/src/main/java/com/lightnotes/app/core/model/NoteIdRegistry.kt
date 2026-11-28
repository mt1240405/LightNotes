package com.lightnotes.app.core.model

import androidx.collection.LongSparseArray
import androidx.collection.MutableLongSet

/**
 * Single-table 64-bit FNV-1a hash registry mapping String UUID globalIds <-> primitive Long handles
 * in RAM with zero forward HashMap<String, Long> allocations.
 * Uses only androidx.collection.LongSparseArray<String> with linear probing on hash collisions.
 */
object NoteIdRegistry {

    const val INVALID_HANDLE = 0L

    private const val FNV_OFFSET_BASIS = -3750763034362895579L // 0xcbf29ce484222325
    private const val FNV_PRIME = 1099511628211L                 // 0x100000001b3
    private val TOMBSTONE = String(charArrayOf('\u0000', '_', 'E', 'V', '_'))

    private val lock = Any()
    private val reverse = LongSparseArray<String>(1024)

    fun hash64(globalId: String): Long {
        var h = FNV_OFFSET_BASIS
        for (i in 0 until globalId.length) {
            val ch = globalId[i].code
            h = (h xor (ch and 0xFF).toLong()) * FNV_PRIME
            val hi = ch ushr 8
            if (hi != 0) {
                h = (h xor hi.toLong()) * FNV_PRIME
            }
        }
        return if (h == INVALID_HANDLE) 1L else h
    }

    fun intern(globalId: String): Long {
        if (globalId.isEmpty()) return INVALID_HANDLE
        val initialHash = hash64(globalId)
        synchronized(lock) {
            return internLocked(globalId, initialHash)
        }
    }

    internal fun internWithHash(globalId: String, initialHash: Long): Long {
        if (globalId.isEmpty()) return INVALID_HANDLE
        synchronized(lock) {
            return internLocked(globalId, initialHash)
        }
    }

    private fun internLocked(globalId: String, initialHash: Long): Long {
        var h = if (initialHash == INVALID_HANDLE) 1L else initialHash
        var firstTombstone = INVALID_HANDLE
        while (true) {
            val existing = reverse.get(h)
            if (existing == null) {
                val target = if (firstTombstone != INVALID_HANDLE) firstTombstone else h
                reverse.put(target, globalId)
                return target
            }
            if (existing === TOMBSTONE) {
                if (firstTombstone == INVALID_HANDLE) firstTombstone = h
            } else if (existing == globalId) {
                return h
            }
            h++
            if (h == INVALID_HANDLE) h = 1L
        }
    }

    fun resolve(handle: Long): String? {
        if (handle == INVALID_HANDLE) return null
        synchronized(lock) {
            val value = reverse.get(handle)
            return if (value == null || value === TOMBSTONE) null else value
        }
    }

    fun internAll(ids: Collection<String>): LongArray {
        val handles = LongArray(ids.size)
        synchronized(lock) {
            var i = 0
            for (id in ids) {
                handles[i++] = if (id.isEmpty()) INVALID_HANDLE else internLocked(id, hash64(id))
            }
        }
        return handles
    }

    fun resolveAll(handles: MutableLongSet): List<String> {
        val resolved = ArrayList<String>(handles.size)
        synchronized(lock) {
            handles.forEach { handle ->
                val id = reverse.get(handle)
                if (id != null && id !== TOMBSTONE) resolved.add(id)
            }
        }
        return resolved
    }

    fun evict(handle: Long) {
        if (handle == INVALID_HANDLE) return
        synchronized(lock) {
            val existing = reverse.get(handle)
            if (existing == null || existing === TOMBSTONE) return
            val next = if (handle + 1L == INVALID_HANDLE) 1L else handle + 1L
            if (reverse.get(next) != null) {
                reverse.put(handle, TOMBSTONE)
            } else {
                reverse.remove(handle)
            }
        }
    }

    fun evictByGlobalId(globalId: String) {
        if (globalId.isEmpty()) return
        var h = hash64(globalId)
        synchronized(lock) {
            while (true) {
                val existing = reverse.get(h) ?: return
                if (existing !== TOMBSTONE && existing == globalId) {
                    val next = if (h + 1L == INVALID_HANDLE) 1L else h + 1L
                    if (reverse.get(next) != null) {
                        reverse.put(h, TOMBSTONE)
                    } else {
                        reverse.remove(h)
                    }
                    return
                }
                h++
                if (h == INVALID_HANDLE) h = 1L
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            reverse.clear()
        }
    }
}

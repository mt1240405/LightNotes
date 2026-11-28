# LightNotes Lite — Repository Context

## Architecture & Invariants
- **Schema & Sync:** Room v3 database (`AppDatabase`) and transactional `sync_outbox` must stay intact with zero schema changes.
- **UI & Footprint:** Material 3 (`1.14.0`), true `#000000` OLED dark mode, `#FFB200` amber accent, zero WebViews, zero Coil/Glide, release APK strictly under 10 MB.

## Primitive Long ID Handles & Sliding Window Cache
- **`NoteIdRegistry` (`core/model/NoteIdRegistry.kt`):**
  - Thread-safe single-table RAM registry backed solely by `androidx.collection.LongSparseArray<String>` (no forward `HashMap<String, Long>`).
  - Forward `String -> Long` mapping computes a zero-allocation 64-bit FNV-1a hash directly over `globalId` characters with linear probing (`h++`) and tombstone markers on eviction so collision chains stay intact.
  - Hot-path UI selection (`NotesAdapter.selectedNoteHandles`) and cache tracking (`AdaptiveNoteCache.inFlightHandles`, `protectedHandles`) use `androidx.collection.MutableLongSet` and `LongArray` with zero boxing.
  - Handles are resolved back to `String` `globalId`s only at storage, sync outbox, Intent extra, and backup/export boundaries (`NoteDao`, `LocalNoteRepository`, `BackupService`, `BatchExportHelper`, `NoteEditorActivity`).
- **Paginated Room Loading (`NoteDao.kt`, `LocalNoteRepository.kt`):**
  - Ordered `globalId` queries (`observeActiveNoteIds`, `observeFavoriteNoteIds`, `observeArchivedNoteIds`, `observeDeletedNoteIds`, `observeNoteIdsByFolder`, `searchNoteIdsFts`, `searchNoteIdsLike`) avoid loading note bodies at startup and emit `LongArray` handles via `NoteIdRegistry.internAll`.
  - Payloads load in chunks via `getNotesByGlobalIds(globalIds)` on `Dispatchers.IO`.
- **Velocity-Adaptive Cache (`core/cache/AdaptiveNoteCache.kt`):**
  - Stable `LongArray` handle index keeps `RecyclerView.itemCount` constant (`setHasStableIds(true)`) so scroll position never jumps.
  - `LongSparseArray<Note>` payload cache operates in Normal mode (`capacity = 30`, `prefetch = 20`) and expands to Burst mode (`capacity = 120`, `prefetch = 50`, showing `progressBurstLoading` in `MainActivity`) when a zero-allocation `4 x 500ms` (2-second) scroll velocity tracker exceeds `1500 px/s`.
  - When the 2-second average drops to `<= 400 px/s`, `AdaptiveNoteCache` hides the loading bar, evicts top (`< firstVisible - 10`) and far bottom (`> lastVisible + 15`) payloads, and shrinks capacity back to `30`.

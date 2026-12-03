# LightNotes — Repository Context

## Architecture & Invariants
- **Schema & Sync (`AppDatabase`, Room v4):**
  - Two-table metadata/content split: `notes` (`NoteEntity`) stores full note bodies and sync metadata; `note_metadata` (`NoteMetadataEntity`, linked via `ForeignKey.CASCADE` on `notes.id` with unique index `index_note_metadata_noteId`) stores lightweight home-list fields (`noteId`, `globalId`, `title`, `preview`, `updatedAt`, `isPinned`, `isFavorite`, `isArchived`, `deletedAtUtc`, `folderId`, `folderGlobalId`, `checklistChecked`, `checklistTotal`).
  - `MIGRATION_3_4` creates `note_metadata`, adds `index_note_metadata_noteId`, and backfills all existing rows from `notes`.
  - `AppDatabase.Callback.onOpen` executes `PRAGMA cache_size = -1024;` (1 MiB SQLite page cache cap).
  - Transactional `sync_outbox` (`SyncOutboxEntity` / `SyncOutboxDao`) remains intact.
- **UI & Footprint:** Material 3 (`1.14.0`), true `#000000` OLED dark mode, `#FFB200` amber accent, zero WebViews, zero Coil/Glide, zero custom native JNI, manual dependency wiring (`getInstance(context)` singletons — no Hilt/Dagger/Koin), release APK strictly under 10 MB.

## Metadata/Content Split Pipeline (`v1.2.1`)
- **Write-Time Preview & `@Transaction` DAO Sync (`NoteMetadataEntity.kt`, `NoteDao.kt`):**
  - `NoteMetadataEntity.computePreview(content)` truncates `preview` at the first `\n` or 100 characters (whichever comes first) and counts `- [ ]` / `- [x]` checkboxes in a single pass.
  - `NoteDao` is an `abstract class` whose `@Transaction` methods (`insert`, `update`, `delete`, `togglePinSync`, `toggleFavoriteSync`, `updateFolderSync`, `emptyTrash`) atomically keep `notes` and `note_metadata` synchronized.
- **Home List (`MainActivity.kt`, `NotesViewModel.kt`, `NotesAdapter.kt`, `RecyclerFastScrollView.kt`):**
  - `NotesViewModel.notesMetadata` (`Flow<List<NoteMetadata>>`) queries `note_metadata` directly (`observeActiveMetadata`, `observeFavoriteMetadata`, `observeArchivedMetadata`, `observeDeletedMetadata`, `observeMetadataByFolder`, `searchMetadataFts`, `searchMetadataLike`) and `MainActivity` collects with `collectLatest` so superseded queries cancel immediately.
  - `NotesAdapter` is a `ListAdapter<NoteMetadata, NoteViewHolder>` using `MutableLongSet` (`selectedNoteIds`) and strictly zero-I/O, zero-parsing `onBindViewHolder()`.
  - `RecyclerFastScrollView` (`ui/home/RecyclerFastScrollView.kt`) overlays a non-blocking `24dp` right-edge hit strip anchored statically at `appBarLayout.height + 20px` top padding, observes `AdapterDataObserver` + layout/scroll changes so it stays accurate across folders, triggers on launch and scroll (`2500ms` auto-fade), and scrubs 1:1 via `scrollToPositionWithOffset`.
  - `NoteIdRegistry` and `AdaptiveNoteCache` (sliding-window cache) have been removed.
- **Editor & Lazy Preview (`NoteEditorActivity.kt`, `dialog_ai_result.xml`):**
  - `MainActivity` passes only `EXTRA_NOTE_ID` (`item.noteId`) to `NoteEditorActivity`.
  - `NoteEditorActivity` loads the note body on `Dispatchers.IO` directly into plain-text `EditText` without initializing Markwon; `markdownEngineLazy` initializes Markwon only when `btnToggleMode` switches to Preview, and `onDestroy()` clears preview views/listeners/text and `searchMatches`.
  - `scrollThumb` (`scroll_thumb_pill.xml`) provides relative-delta dragging on `NestedScrollView` in both Editor and Preview modes, triggering on open/scroll/Preview toggle with `4000ms` auto-fade and `#B38E8E93` idle / `#FFB200` pressed colors.
  - `btnInsertDivider` (`ic_divider.xml`) and the `Divider` slash command insert `\n---\n` at the cursor and register snapshots in `EditHistoryManager` for Undo/Redo.
  - AI Result dialog (`dialog_ai_result.xml`) uses a bounded scrollable `ScrollView` with `Append`, `Replace`, and `Copy` pinned at the bottom (`✕` Close in header); `Append` wraps AI output in `\n---\n<ai_output>\n---\n` and both `Append` and `Replace` commit snapshots to `EditHistoryManager`.

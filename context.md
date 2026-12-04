# LightNotes — Repository Context

## 1. Overview & Constraints
- **Product:** Offline-first Android Markdown notebook (`com.lightnotes.app`, `minSdk = 26`, `targetSdk = 35`, `versionCode = 7`, `versionName = "1.3.0"`).
- **Footprint & Dependencies:** Material 3 (`1.14.0`), true `#000000` OLED dark mode, `#FFB200` amber accent, zero WebViews, zero Coil/Glide, zero custom native JNI/C++ code, thread-safe double-checked singletons (`getInstance(context)` — no Hilt/Dagger/Koin), Release APK size `2.54 MiB` (`2,658,741` bytes, budget `< 10 MB`).
- **Entrypoints:**
  - `LightNotesApplication` (`LightNotesApplication.kt`) — Applies persisted `theme_mode` on startup via `UiFormatUtils.applyThemeMode`.
  - `MainActivity` (`ui/MainActivity.kt`) — Launcher, biometric lock gate + background re-lock + home-screen shortcut router, fixed non-scrolling top header + search + static 4-tab default folder bar (`All Notes`, `Favorites`, `Archive`, `Trash`), top-right `btnFolders` custom-folder picker & `+ New Folder` / `Manage...` dialog (amber tint + active folder name in note count), list/grid home (`homeContentContainer` strictly below folder bar), filter-scoped search, batch multi-select & ZIP export.
  - `NoteEditorActivity` (`ui/NoteEditorActivity.kt`) — Non-exported (`exported="false"`) editor, lazy dynamic-theme Markdown Preview, `/` slash commands, continued ordered lists (`2. ` after `1. `), blank-line-spaced code blocks, MIME-typed gallery image picker with EXIF orientation, Find-in-Note (title + body + preview highlights with `offsetDescendantRectToMyCoords` scroll jumps), BYOK AI assistant (`dialog_ai_result.xml`), Archive/Trash state guards, and single-note Share sheet (`ShareBottomSheet.kt`).
  - `SettingsActivity` (`ui/SettingsActivity.kt`) — Theme selector, biometric app lock gate, SAF backup/restore (`.json`, encrypted `.enotes`, Realme/HeyTap import) with async I/O & saved passphrase state, and validated BYOK AI configuration.

---

## 2. Architecture & Data Flow

### Core (`core/`)
- **`core/markdown/MarkdownTextUtils.kt`:** Pure-Kotlin utilities (`computePreview`, code-fence-aware `countCheckboxes` & `toggleTaskItem`, `buildCodeFormattingReplacement`, `transformBlockLinePrefix`, `countWords`, `stripMarkdown`, `sanitizeFilename`) shared across Room indexing/migrations, editor formatting/lists, Markdown rendering, and exports.
- **Theming & XML Resources (`res/values*`, `res/drawable`, `res/layout`):** `Base.Theme.LightNotes` in `values/themes.xml` & `values-night/themes.xml` aligns Material 3 surface/container/outline/`colorOnSurfaceVariant`/`colorControlNormal` tokens with `colors.xml`; `values-v27/themes.xml` & `values-night-v27/themes.xml` configure `android:windowLightNavigationBar` safely on API 27+; vector drawables (`ic_divider`, `ic_text_format`, `ic_image`) reference `@color/text_primary` directly without hardcoded white fills; and `dialog_ai_result.xml` uses an M3 `MaterialCardView` (`28dp` corners, `?attr/colorSurfaceContainer`, `1dp` `?attr/colorOutlineVariant`) with an inset `?attr/colorSurface` output well and responsive `Flow` full-pill buttons (`Copy` / `Append` / `Replace`).
- **`core/model/Models.kt`:** `@Serializable` domain models (`Note`, `Folder`, `SyncOutboxEvent`), home-list projection `NoteMetadata`, shared `SyncJson.codec`, and sync enums (`SyncState`, `SyncEntityType`, `SyncOperation`, `OutboxStatus`). Identity uses persistent UUID `globalId`; soft-delete uses `deletedAtUtc` (`deletedAtUtc != null` via computed `isDeleted`).
- **`core/repository/Repositories.kt`:** Contracts `NoteRepository` and `FolderRepository`.
- **`core/search/SearchRanker.kt`:** Pure-Kotlin search ranker using cached `WHITESPACE_REGEX` and bounded normalized recency scoring (`0..50`, no modulo wrap-around).

### Persistence (`data/` & `storage/`) — Room v5 (`AppDatabase.kt`)
- **Two-Table Note Split (`notes` + `note_metadata`):**
  - `NoteEntity` (`notes`, indexed on `global_id` & `folder_global_id`): stores canonical note state without legacy duplicate columns (`uuid`, `previewText`, `isDeleted`, `isLocked`, `isEncrypted`, `tagsCsv`, `reminderTime`, `tags` removed in `MIGRATION_4_5`; legacy `attachments`/`todos`/`note_tags`/`note_links` SQLite tables remain intact on disk without live Room entity overhead).
  - `NoteMetadataEntity` (`note_metadata`): lightweight home-list projection linked to `notes(id)` via `ForeignKey.CASCADE` (no duplicate `noteId` index), populated using `MarkdownTextUtils.computePreview` (leading-blank-line safe) and code-fence-aware `countCheckboxes`.
  - `FolderEntity` (`folders`, indexed on `global_id` & `name`): includes `createdAt`, `updatedAt`, and `deleted_at_utc` tombstones.
- **FTS4 & Sync Outbox:**
  - `NoteFtsEntity` (`notes_fts`) uses `@Fts4(contentEntity = NoteEntity::class)` over `(title, content)` maintained exclusively by Room's SQLite FTS4 triggers. Queries containing FTS-unsafe characters (`_`, `%`, `#`, etc.) cleanly route to backslash-escaped `LIKE ... ESCAPE '\'`, and all non-archive views filter `isArchived = 0 AND deleted_at_utc IS NULL`.
  - `SyncOutboxEntity` (`sync_outbox`) + `SyncOutboxDao` log `CREATE`/`UPDATE`/`ARCHIVE`/`RESTORE`/`MOVE`/`DELETE` events atomically inside `db.withTransaction`, preserving pending `CREATE` events during updates and enforcing a 5,000-row cap (`deviceId` guarded by `Mutex` in `DeviceIdentityProvider`).
  - `MIGRATION_1_2` -> `MIGRATION_2_3` -> `MIGRATION_3_4` -> `MIGRATION_4_5` migrate cleanly without data loss, stepping `PRAGMA cache_size = -1024;` properly on open.
- **`PreferencesRepository.kt`:** Double-checked singleton over Jetpack DataStore (`lightnotes_preferences`) storing `theme_mode`, `biometric_lock_enabled`, `ai_api_key`, `ai_endpoint`, and `ai_model`.

### Home List (`MainActivity.kt`, `NotesViewModel.kt`, `NotesAdapter.kt`, `RecyclerFastScrollView.kt`)
- `NotesViewModel.notesMetadata` scopes search within the active `NotesFilter` (`ALL`, `FAVORITES`, `FOLDER`, `ARCHIVE`, `TRASH`) and exposes folder CRUD (`createFolder`, `renameFolder`, `deleteFolder`) plus `runBatchAction` / `togglePin` accurate counts.
- `FolderTabAdapter` renders the 4 static fixed default tabs (`All Notes`, `Favorites`, `Archive`, `Trash`) in a non-scrolling 4-column `GridLayoutManager` anchored above `homeContentContainer`, keeping custom folder selection/management in `btnFolders`.
- `RecyclerFastScrollView` sits inside `homeContentContainer` spanning strictly from right below the fixed folder bar (`4dp` top padding) to the bottom inset (`systemBars.bottom`), re-attaches listeners safely in `onAttachedToWindow()`, ignores faded (`alpha < 0.05f`) touches, tracks adapter changes, and scrubs via row/viewport `computeScrubTarget` + post-layout `scheduleBottomClamp` so the list never scrolls past the last note.

### Editor, Markdown, Undo/Redo, AI & Export
- **Plain-Text Open & Lazy Markwon (`NoteEditorActivity.kt`, `MarkdownEngine.kt`, `MarkdownTableHelper.kt`):** `MarkdownEngine` keeps separate lazy day/night `Markwon` instances (`markwonFor(isNight)`). Complex segments (Prose, Table, Image) are parsed/decoded off the UI thread and rendered via `MarkdownTableHelper.renderSegmentsIntoContainer` with `setParsedMarkdown`.
- **Undo/Redo & Formatting (`EditHistoryManager.kt`, `EditorViewModel.kt`):** Incremental keystrokes and immediate programmatic snapshots share a 100-entry `ArrayDeque` history without dropping first edits; `EditorViewModel` protects Archive/Trash notes against resurrection on pause/exit.
- **Security & Network (`BiometricHelper.kt`, `AndroidManifest.xml`, `res/xml/network_security_config.xml`, `res/xml/file_paths.xml`):** API-aware authenticators (`BIOMETRIC_WEAK | DEVICE_CREDENTIAL` below API 30, `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on API 30+), `allowBackup="false"`, scoped `FileProvider` directories (`shared_notes/` and `images/`), and HTTPS default network security with local LLM exceptions (`localhost`, `127.0.0.1`, `10.0.2.2`, `10.0.3.2`, `*.local`).
- **Exports & Backups (`ShareBottomSheet.kt`, `PdfExportHelper.kt`, `BatchExportHelper.kt`, `BackupService.kt`, `HeyTapImporter.kt`):** Fragment arguments preserve `ShareBottomSheet` state across rotation; exports run asynchronously with resource cleanup (`PdfDocument.close()`, `Bitmap.recycle()` in `finally`); backups preserve archive/trash state and remap folder name collisions cleanly.

---

## 3. Verification & Test Suites (`app/src/test/java/com/lightnotes/app/`)
Verified with `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease` (`43/43` tests passing across 7 Robolectric JVM suites, 0 failures, 0 skipped):
- `BackupAndSecurityTest.kt` (4 tests: JSON round-trip, `.enotes` crypto, import conflict safety, biometric gate)
- `BugFixVerificationTest.kt` (13 tests: API 28/29 biometrics, search monotonicity, FTS `_`/`%`/archive exclusion, code-fence checkboxes, backup/HeyTap fidelity, folder-collision remapping, outbox `CREATE` preservation, folder unlink, first-edit undo, trash non-resurrection, batch ZIP duplicate collisions, continued ordered lists + blank-spaced code blocks, 4 fixed default folder tabs + bottom-clamped fast-scroll math, and M3 AI result dialog inflation)
- `EditorRegressionTest.kt` (14 tests: Markdown/table/checkbox rendering, `EditHistoryManager`, shortcuts, divider undo, scroll inflation, PDF/PNG/ZIP export)
- `MetadataSplitAndLazyPreviewTest.kt` (4 tests: `computePreview`, `MIGRATION_1_2`->`4_5` backfill & v5 schema/indices, `@Transaction` DAO sync, lazy Markwon init)
- `PerformanceBenchmarkTest.kt` (2 tests: 1,200-note search & 5,000-char render timing)
- `SearchAndFolderTest.kt` (4 tests: `SearchRanker`, folder filtering, note lifecycle)
- `SyncOutboxAndMigrationTest.kt` (2 tests: `MIGRATION_1_2`->`4_5` legacy preservation, atomic outbox logging)

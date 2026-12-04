# LightNotes — System Architecture Document
**Target Version:** LightNotes v1.3.0  
**Status:** Living Engineering Standard  
**Architectural North Star:** *Local-first now. Sync-ready by design. Cloud when needed.*  
**Product Core Promise:** *Open -> Write -> Read -> Share*

---

## 1. Architectural Philosophy & Overview

LightNotes is an ultra-fast, local-first technical notebook and developer scratchpad for Android. It eliminates heavy runtimes (zero Rust/Cargo, zero Node/JavaScript bridges, zero WebViews in the core editing and reading workflow) in favor of pure Kotlin/JVM, Android Views, Material 3 Expressive aesthetics, and native SQLite FTS4.

The system is decoupled into four strictly bounded logical layers:

```mermaid
graph TD
    subgraph Layer 1: App UI
        MainActivity["MainActivity (Notes List & Navigation)"]
        NoteEditorActivity["NoteEditorActivity (Open -> Write -> Read -> Share)"]
        SettingsActivity["SettingsActivity (Theme, Biometrics, Backups)"]
        NotesViewModel["NotesViewModel"]
        EditorViewModel["EditorViewModel"]
        SettingsViewModel["SettingsViewModel"]
    end

    subgraph Layer 2: Core Domain & Services
        NoteModel["Domain Models (Models.kt: Note, NoteMetadata, Folder, SyncState, SyncOutboxEvent)"]
        NoteRepoInterface["Repository Interfaces (Repositories.kt: NoteRepository, FolderRepository)"]
        SearchRanker["SearchRanker (Pure Kotlin Title-Weighted Ranking)"]
        EditHistoryMgr["EditHistoryManager (Bounded Undo/Redo)"]
        MarkdownEng["MarkdownEngine (Lazy Native Markwon Core)"]
    end

    subgraph Layer 3: Storage & Persistence
        LocalNoteRepo["LocalNoteRepository"]
        LocalFolderRepo["LocalFolderRepository"]
        AppDb["AppDatabase (Room v5 + PRAGMA cache_size = -1024)"]
        NoteDao["NoteDao (Abstract + @Transaction Sync)"]
        FolderDao["FolderDao"]
        SyncOutboxDao["SyncOutboxDao"]
        NotesFts["notes_fts (SQLite FTS4 Virtual Table)"]
    end

    subgraph Layer 4: Platform Services
        DeviceIdentity["DeviceIdentityProvider (UUID v4)"]
        PrefsRepo["PreferencesRepository (Jetpack DataStore)"]
        BiometricHlp["BiometricHelper (BiometricPrompt)"]
        NativeShare["Material 3 ShareBottomSheet & Native Sharesheet"]
    end

    MainActivity --> NotesViewModel
    NoteEditorActivity --> EditorViewModel
    SettingsActivity --> SettingsViewModel

    NotesViewModel --> NoteRepoInterface
    NotesViewModel --> FolderRepoInterface
    EditorViewModel --> NoteRepoInterface
    EditorViewModel --> EditHistoryMgr
    EditorViewModel --> MarkdownEng

    NoteRepoInterface -.-> LocalNoteRepo
    FolderRepoInterface -.-> LocalFolderRepo

    LocalNoteRepo --> NoteDao
    LocalNoteRepo --> SyncOutboxDao
    LocalNoteRepo --> NotesFts
    LocalFolderRepo --> FolderDao
    LocalFolderRepo --> SyncOutboxDao

    NoteDao --> AppDb
    FolderDao --> AppDb
    SyncOutboxDao --> AppDb

    LocalNoteRepo -.-> DeviceIdentity
    SettingsViewModel --> PrefsRepo
    SettingsViewModel --> BiometricHlp
    NoteEditorActivity --> NativeShare
```

---

## 2. Layer Breakdown & Boundaries

### Layer 1: App UI
* **Responsibility:** User presentation, gesture handling, touch responsiveness, 144Hz high refresh rate orchestration, and state observation.
* **Strict Boundary Rule:** UI components never communicate directly with Room DAOs or SQLite databases. All data flows through ViewModels (`NotesViewModel`, `EditorViewModel`, `SettingsViewModel`) observing `StateFlow` streams exposed by repository interfaces.

### Layer 2: Core Domain & Logic
* **Responsibility:** Platform-independent business logic, data models, search ranking, and text manipulation.
* **Domain Models & Metadata/Content Split (`v1.2.1`–`v1.3.0`):**
  * `Note`: UUID `globalId`, `title`, `content` (canonical Markdown), `folderGlobalId`, `createdAtUtc`, `updatedAtUtc`, `isPinned`, `isFavorite`, `isArchived`, `deletedAtUtc` (tombstone), `schemaVersion`, `revision`, `syncState`.
  * `NoteMetadata`: Lightweight home-list projection (`noteId`, `globalId`, `title`, `preview`, `updatedAt`, `isPinned`, `isFavorite`, `isArchived`, `deletedAtUtc`, `folderId`, `folderGlobalId`, `checklistChecked`, `checklistTotal`). Replaces the earlier `NoteIdRegistry` and `AdaptiveNoteCache` sliding-window cache, eliminating mid-scroll database queries and keeping `NotesAdapter` (`ListAdapter<NoteMetadata, NoteViewHolder>`) strictly zero-I/O and zero-parsing in `onBindViewHolder()`.
  * `Folder`: UUID `globalId`, `name`, `color`, `createdAtUtc`, `updatedAtUtc`, `deletedAtUtc`, `revision`, `syncState`.
  * `SyncOutboxEvent`: Transactional mutation event for offline delta synchronization.
* **Dependency Wiring:** Strictly manual singleton wiring (`getInstance(context)`) with zero Hilt, Dagger, or Koin overhead, and zero custom native JNI/C++ libraries.
* **Search Ranker:** Pure Kotlin title-weighted scoring algorithm prioritizing exact matches, title prefix matches, pinned items, and recency without NDK overhead.

### Layer 3: Storage & Persistence
* **Responsibility:** SQLite database management, schema migrations (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`, `MIGRATION_4_5`), transactional atomicity, and FTS virtual table maintenance.
* **Two-Table Architecture (`notes` + `note_metadata`):**
  * `NoteMetadataEntity` (`note_metadata`) links to `NoteEntity` (`notes.id`) via `ForeignKey.CASCADE` with `noteId` as its primary key (no redundant secondary index).
  * `NoteMetadataEntity.computePreview(content)` delegates to `MarkdownTextUtils.computePreview` (trimming leading blank lines up to the first `\n` or 100 characters) and code-fence-aware `MarkdownTextUtils.countCheckboxes` in a single pass.
  * `NoteDao` is an `abstract class` whose `@Transaction` methods (`insert`, `update`, `delete`, `togglePinSync`, `toggleFavoriteSync`, `updateFolderSync`, `emptyTrash`) atomically keep `notes` and `note_metadata` in sync.
  * `LocalNoteRepository` exposes `Flow<List<NoteMetadata>>` queries (`observeActiveMetadata`, `observeFavoriteMetadata`, `observeArchivedMetadata`, `observeDeletedMetadata`, `observeMetadataByFolder`, `searchMetadata`); `MainActivity` collects `NotesViewModel.notesMetadata` with `collectLatest` so superseded queries cancel immediately on search/folder/filter changes.
  * `AppDatabase.Callback.onOpen` executes `PRAGMA cache_size = -1024;` to bound SQLite page cache memory to 1 MiB.

### Layer 4: Platform Services
* **Responsibility:** Android OS integration, hardware biometrics, DataStore preferences, and the native Sharesheet.
* **Device Identity:** `DeviceIdentityProvider` generates an anonymous RFC 4122 UUID v4 on install, persisting it in DataStore to identify the origin device on sync events without requiring cloud accounts.

---

## 3. Database Architecture & Room v5 Schema

### 3.1 Migration Strategy (`MIGRATION_2_3` -> `MIGRATION_4_5`)
The database transitions from Room v2 to Room v3 non-destructively using a robust **Canonical SQLite Table Recreation** pattern:
* **Zero Data Loss Guarantee:** 100% of existing rows across `notes` and `folders` are preserved with full fidelity (all titles, contents, timestamps, pinned states, and favorite flags intact).
* **Canonical Schema Recreation:** Rather than relying on fragile, incremental `ALTER TABLE` statements—which cannot drop columns or modify default value string representations across Android SQLite versions—`MIGRATION_2_3` inspects existing tables dynamically via `PRAGMA table_info` and reconstructs `notes` and `folders` via temporary tables (`notes_temp`, `folders_temp`). This pattern:
  * Creates clean tables matching Room's compiled schema (`RoomOpenHelper.onValidateSchema()`) with 1:1 precision.
  * Strips obsolete legacy columns from previous v2 iterations (such as `syncState: Int`).
  * Normalizes column default values to eliminate SQLite metadata discrepancies (`defaultValue = null` vs `'undefined'`).
  * Transfers all data safely, gracefully falling back to defaults if optional columns are absent in older builds.
* **Sync-Ready Column Additions & Backfilling:**
  * `notes`: `global_id TEXT NOT NULL DEFAULT ''`, `folder_global_id TEXT`, `schema_version INTEGER NOT NULL DEFAULT 1`, `revision INTEGER NOT NULL DEFAULT 1`, `deleted_at_utc INTEGER`, `sync_state TEXT NOT NULL DEFAULT 'LOCAL_ONLY'`.
  * `folders`: `global_id TEXT NOT NULL DEFAULT ''`, `deleted_at_utc INTEGER`, `revision INTEGER NOT NULL DEFAULT 1`, `sync_state TEXT NOT NULL DEFAULT 'LOCAL_ONLY'`.
  * Existing `uuid` values are preserved as `global_id`, or generated via SQLite random UUID blobs if missing or empty.
  * Tombstones (`deleted_at_utc`) are backfilled from `updatedAt` for legacy soft-deleted notes (`isDeleted = 1`).
  * `folder_global_id` UUID foreign keys are automatically backfilled by querying the associated folder's `global_id`.
* **Legacy Tables & Index Consistency:**
  * Dormant legacy tables (`attachments`, `todos`, `note_tags`, `note_links`) are fully retained.
  * Secondary indices on `note_tags` (`index_note_tags_tag`, `index_note_tags_noteId`) and `note_links` (`index_note_links_sourceNoteId`, `index_note_links_targetTitle`) are explicitly created if absent.
* **Local Outbox & FTS4 Maintenance:**
  * `sync_outbox` table and compound indices (`syncStatus`, `createdAtUtc` & `entityId`, `localRevision`) are created for Stage A offline mutation capture, with pending `CREATE` events preserved across updates and row growth bounded at 5,000 events.
  * `notes_fts` FTS4 virtual table is owned exclusively by Room `@Fts4` SQLite content triggers; `MIGRATION_3_4` introduces `note_metadata` and `MIGRATION_4_5` drops redundant legacy columns (`uuid`, `previewText`, `isDeleted`, `isLocked`, `isEncrypted`, `tagsCsv`, `reminderTime`, `tags`) + `index_note_metadata_noteId`, migrates `folders.updatedAt`, and backfills clean `MarkdownTextUtils.computePreview` + code-fence-aware `countCheckboxes`.

---

## 4. Note Editor Pipeline (`Open -> Write -> Read -> Share`)

### 4.1 Plain-Text Load, Lazy Markwon & Non-Blocking Autosave
* `MainActivity` passes only `EXTRA_NOTE_ID` (`item.noteId`) when opening a note.
* `NoteEditorActivity` loads the note body on `Dispatchers.IO` directly into plain-text `EditText` (`etNoteContent`) without initializing Markwon. `markdownEngineLazy` initializes Markwon only when `btnToggleMode` switches to Preview mode, and `onDestroy()` clears preview text/listeners/dynamic child views and `searchMatches`.
* Keystrokes directly mutate `etNoteTitle` and `etNoteContent`, increment `documentRevision`, and trigger a debounced (~400ms) Room save on `Dispatchers.IO` (flushed synchronously via `viewModel.flushSync()` on `onPause`/`onStop`).

### 4.2 Bounded Undo/Redo (`EditHistoryManager`)
* Coalesces rapid typing within a 450ms window to prevent ballooning memory.
* Retains exact cursor and selection positions across undo/redo actions.
* Hard cap of 100 snapshots, gracefully dropping the oldest entry when bounded capacity is reached.

### 4.3 Native Markdown Preview, Tables & Interactive Checklists
* Pure JVM native Markwon rendering without WebViews.
* **Native TableLayout Rendering (`MarkdownTableHelper`):**
  * Markdown content is parsed into alternating Prose blocks and Markdown Table blocks while respecting code fence boundaries (` ``` ` and `~~~`).
  * Table rows are pre-normalized before rendering: `<br>`, `<br/>`, and `<br />` variants are converted to real `\n` newlines, bare autolinks (`<https://...>`) are converted to standard clickable Markdown links, and column counts across all data rows are strictly normalized (padded with empty cells or trimmed) to match the header column count.
  * Each table block renders inside a native `HorizontalScrollView` containing a `TableLayout` with individual `TableRow` and `TextView` cells (`minWidth = 88dp`, `maxWidth = 240dp`, `padding = 12dp`, `textSize = 14sp`, `lineSpacingMultiplier = 1.25f`, `LinkMovementMethod`).
  * Tables are styled with 1dp `#2C2C2E` borders (dark) / `#D1D1D6` (light), `#1C1C1E` header background (dark) / `#F2F2F7` (light), and alternating `#0D0D0F` / `#000000` rows (dark) or `#FAFAFC` / `#FFFFFF` (light).
* **Touch-Accurate Checkbox Toggling Across Multi-Segment Documents:**
  * In preview mode, each prose `TextView` receives an `OnTouchListener` that captures `ACTION_DOWN` coordinates and validates tap slop (`distance < scaledTouchSlop`) on `ACTION_UP`.
  * Checkbox indices are synchronized globally using `checkboxOffset = runningCheckboxCount`, allowing the user to tap checkboxes in any prose section above or below tables, flip the matching `$k$-th` Markdown token (`- [ ]` <-> `- [x]`) in raw Markdown via `MarkdownEngine.toggleTaskItem()`, preserve `NestedScrollView.scrollY`, and dispatch autosave.

### 4.4 Material 3 Edge-to-Edge Window Insets
* Edge-to-edge layout is orchestrated via `ViewCompat.setOnApplyWindowInsetsListener`:
  * **Top Toolbar:** `paddingTop = sysBars.top` ensures the navigation buttons (`Back`, `Toggle Mode`, `Share`, `Overflow Menu`) sit cleanly below the status bar clock and battery icons without layout overlap.
  * **Bottom Formatting Toolbar:** `paddingBottom = maxOf(sysBars.bottom, ime.bottom)` provides generous clearance above gesture navigation bars when closed, and sits flush with `8dp` padding directly above the keyboard when typing.
  * **Content ScrollView:** Adjusts bottom padding dynamically between editing mode and full-screen preview mode (`previewBottomPadding = sysBars.bottom`).

### 4.5 Material 3 Primary UI Components & True `#000000` OLED Hierarchy
* **Zero-Pixel OLED Palette:** The canvas sets `android:windowBackground`, `colorSurface`, `colorBackground`, and `colorSurfaceContainerLowest` to `#000000` in night mode, with tonal elevation disabled (`elevationOverlayEnabled = false`) to eliminate muddy grey/purple overlays.
* **Surface Hierarchy:**
  * **Note Cards:** Flat `#121214` surface with a crisp `1dp` `#242426` hairline border and `14dp` corner radius.
  * **Popups & Menus:** `#1C1C1E` surface with `1dp` `#242426` hairline border and `16dp` corner radius (`bg_m3_popup_surface`).
  * **Modal Bottom Sheets:** `#1C1C1E` surface with `20dp` top corner radius and `BottomSheetDragHandleView`.
* **Typography & Spacing Rhythm:** Primary text `#F5F5F7` (crisp off-white), secondary metadata `#8E8E93` (`13sp`), amber accent `#FFB200`. Clean `16dp` vertical rhythm between title (`22sp` bold), metadata row, and editor body (`16sp`, `1.4f` line spacing multiplier, `20dp` horizontal padding).

### 4.6 Pinned Undo/Redo, Formatting Toolbar & Interactive Scrollbars
* **Fixed Thumb-Reach Controls:** The bottom toolbar anchors **Undo (`↶`)** and **Redo (`↷`)** fixed to the left of the container, outside the `HorizontalScrollView`. They are immediately accessible without horizontal scrolling during typing, dimming smoothly (`alpha = 0.35f`) when disabled.
* **Scrollable Formatting Tools:** Bold, Italic, Heading, Bullet List, Numbered List, Checklist, Image, Link, Code Block, Blockquote, and **Horizontal Divider (`btnInsertDivider`, `\n---\n` with `EditHistoryManager` undo/redo)** scroll smoothly horizontally to the right.
* **Lightweight `/` Slash Command Popup:** Typing `/` opens an M3 `ListPopupWindow` for instant inline Markdown and AI inserts (`H1`, `H2`, `To-do`, `Bullet`, `Number`, `Image`, `Code`, `Quote`, `Divider`, `AI`).
* **XML Theme & Navigation Contrast Alignment:** Shared drawable vectors (`ic_divider`, `ic_text_format`, `ic_image`) reference `@color/text_primary` directly, `Base.Theme.LightNotes` aligns Material 3 container/surface/outline/`colorOnSurfaceVariant` tokens with `colors.xml`, `values-v27`/`values-night-v27` themes toggle `android:windowLightNavigationBar` safely on API 27+, and `dialog_ai_result.xml` uses an outlined `28dp` M3 `MaterialCardView` with an inset `?attr/colorSurface` output card and responsive `Flow` pill buttons (`Copy` / `Append` / `Replace`).
* **Static Fixed Home Header & 4-Tab Folder Bar (`activity_main.xml`):** Header toolbar, search bar, and a 4-column non-scrolling `GridLayoutManager` folder bar (**All Notes**, **Favorites**, **Archive**, **Trash**) remain permanently fixed above `homeContentContainer`, preventing notes from scrolling beneath the bar. Custom folders live in `btnFolders` (`showAllFoldersDialog()` with amber active-folder indicator).
* **Interactive Scrollbar Thumbs:**
  * **Home List (`RecyclerFastScrollView`):** Non-blocking `24dp` right-edge hit-strip overlay inside `homeContentContainer` spanning from right below the fixed folder bar (`4dp` top padding) down to the bottom inset (`systemBars.bottom`), synced via `AdapterDataObserver` + layout/scroll listeners across folders, triggering on launch/scroll (`2500ms` auto-fade), mapping `computeScrubTarget` to viewport range (`clampToBottom`) so scrubbing stops cleanly at the last note without blank overscroll.
  * **Editor & Preview (`scrollThumb`):** Relative-delta draggable thumb (`scroll_thumb_pill.xml`, `#B38E8E93` idle / `#FFB200` pressed) bound to `NestedScrollView`, triggering on note open, scroll, and Preview toggle with `4000ms` auto-fade.

### 4.7 Zero-Dependency Full Markdown Document Export Pipeline (`PdfExportHelper`)
* **Full Markdown PDF Rendering:** Exported PDFs render complete formatted Markdown (headings, bold, italic, bullet & numbered lists, interactive checkboxes, blockquotes, code blocks, styled tables, and synchronous inline images) without WebViews or third-party engines.
  * **Off-Screen Layout Measurement:** Builds an off-screen `LinearLayout` measured and laid out strictly at 1080px width using clean print palette styling (`#FFFFFF` background, `#111111` body text, `#555555` metadata, `#D1D1D6` hairline dividers and table borders, `#F2F2F7` code/table header backgrounds) or OLED Dark styling (`#000000` canvas, `#F5F5F7` text, `#8E8E93` metadata, `#242426` borders, `#FFB200` links).
  * **Proportional Table Sizing:** In PDF export, tables configure `isShrinkAllColumns = true`, `isStretchAllColumns = true`, and assign `TableRow.LayoutParams(0, WRAP_CONTENT, 1.0f)` with `BREAK_STRATEGY_SIMPLE` and `HYPHENATION_FREQUENCY_NORMAL` across all cells, guaranteeing wide 4-column tables fit cleanly within the 515pt printable width without horizontal clipping.
  * **Synchronous Inline Images:** Local `file://` images are downsampled to printable width via `BitmapFactory.Options` and inserted as native `ImageView`s (`adjustViewBounds = true`, `FIT_CENTER`) into the off-screen layout before measuring.
  * **Intelligent Split-Point Detection:** Scans child view layouts to detect exact candidate split points from line boundaries (`TextView.layout.getLineBottom(line)`) and row boundaries (`TableRow.bottom`).
  * **Clean Multi-Page Pagination:** Scales the 1080px layout onto standard A4 pages (595x842 pt, 40 pt margins, scale factor $515 / 1080 \approx 0.47685$) via `android.graphics.pdf.PdfDocument`. Pages break cleanly between lines or table rows without slicing characters or cells across page margins.
* **Full Markdown High-Res PNG Image:** Renders the 1080px layout onto a native `Bitmap` and `Canvas` with theme-aware palettes (pure OLED `#000000` dark or `#FFFFFF` light), compressing to lossless PNG in `cacheDir/shared_notes/`.
* **Security & Sandboxing:** Exported files are served exclusively through `FileProvider` (`${applicationId}.fileprovider`) with temporary read permissions.

### 4.8 Zero-Library Local Inline Images Pipeline
* **Photo Picker:** Uses standard Android Jetpack `PickVisualMedia(ImageOnly)` contract, eliminating legacy storage permission requirements.
* **Local Isolation:** Selected images are streamed into private internal storage (`filesDir/images/img_<timestamp>.jpg`), referenced as standard Markdown `![image](file://...)`.
* **Off-Thread Downsampled Rendering:** Markwon's `ImagesPlugin` is registered with `FileSchemeHandler` and `DefaultDownScalingMediaDecoder`, decoding images on background threads via `BitmapFactory.Options(inSampleSize)` downsampled to display width, preventing OOM crashes and eliminating heavy Coil/Glide dependencies.

### 4.9 Add to Home Screen Shortcuts
* Pin any note directly to the Android launcher via `ShortcutManagerCompat.requestPinShortcut(...)`.
* Configures `ShortcutInfoCompat` with deep-link intent (`Intent.ACTION_VIEW` targeting `NoteEditorActivity` with note UUID and local ID) and app icon.

### 4.10 Tiny Zero-SDK BYOK AI Assistant Pipeline
* **Design Philosophy:** Minimal (~15 KB bytecode), zero external AI SDKs, off by default, 100% private.
* **Architecture:** Communicates directly with user-configured OpenAI-compatible endpoints (`https://api.openai.com/v1/chat/completions`, OpenRouter, Groq, DeepSeek, or local Ollama/LM Studio) via standard `java.net.HttpURLConnection` and `org.json.JSONObject`.
* **Security:** API key is stored locally in Jetpack DataStore preferences with zero telemetry.
* **Actions & Restyled AI Result Dialog (`dialog_ai_result.xml`):** One-tap `Summarize`, `Fix Grammar & Tone`, and `Format as Clean Markdown`. Results render in a constrained scrollable `ScrollView` (`matchConstraintMaxHeight` capped at 50% of viewport height) with `Append`, `Replace`, and `Copy` pinned at the bottom and `✕` Close in the header. `Append` wraps the inserted AI output with horizontal dividers (`\n---\n<ai_output>\n---\n`), and both `Append` and `Replace` commit snapshots to `EditHistoryManager` so edits undo cleanly.

### 4.11 Backup, Export & Import Serialization (`BackupService` & `LocalNoteRepository.importNotes`)
* **Portable JSON (`lightnotes-backup` v1):** `BackupService.exportToJson` writes `format`, `version` (`1`), `exportedAt` (UTC ISO-8601), `folders[]` (`id`, `name`, `color`, `createdAt`), and `notes[]` (`id`, `title`, `content`, `createdAt`, `updatedAt`, `folder` name, `pinned`, `favorite`). `BackupService.parseFromJson` also accepts `archived`/`isArchived` and `deleted`/`isDeleted` and auto-creates missing single-level folders.
* **Encrypted `.enotes` Archives:** `exportEncrypted`/`importEncrypted` wrap the UTF-8 JSON payload with `ENOTES1` magic bytes + 16-byte random salt + 12-byte IV + AES-256-GCM ciphertext (`PBKDF2WithHmacSHA256`, 10,000 iterations).
* **Atomic Import:** `LocalNoteRepository.importNotes()` runs inside `db.withTransaction`, deduplicates folders by `globalId` or `name`, merges existing notes non-destructively (updating only when incoming `updatedAtUtc > existing.updatedAt`), populates `note_metadata` previews, and updates `notes_fts`.

### 4.12 Batch Multi-Selection & Native ZIP Export Pipeline (`BatchExportHelper`)
* **Contextual Selection:** Long-pressing any note card or tapping the selection icon activates multi-selection mode with custom amber checkmarks and tactile card borders.
* **Zero Combined Merging:** To preserve note atomicity, notes are NEVER merged into a monolithic document. Instead, each selected note is rendered individually to a discrete file (`.md`, `.txt`, `.pdf` light/dark, or `.png`).
* **Filename Deduplication & Sanitization:** Automatically scrubs illegal filesystem characters (`\ / : * ? " < > |`) and appends collision indices (`_2`, `_3`) for duplicate titles.
* **Native Streaming ZIP:** Bundles all rendered files into `lightnotes_export_<timestamp>.zip` using `java.util.zip.ZipOutputStream` with temporary file cleanup in `finally`.
* **Standard Sharesheet:** Shares the resulting `.zip` via `FileProvider` (`application/zip`) for seamless AirDrop, Bluetooth, Drive, or messaging transfers.

### 4.13 Repository-Only Documentation & Settings Navigation
* **Decoupled Assets:** The comprehensive user manual (`docs/USER_GUIDE.md`) resides strictly in repository documentation—completely excluded from APK assets to preserve the 2.50 MB binary footprint.
* **Direct Link Navigation:** `SettingsActivity` provides direct external browser intents to view the User Guide and GitHub source code.

---

## 5. Bloat Removal & Pruning Rationale

| Pruned Subsystem | Rationale | Replaced With | APK Savings |
|:---|:---|:---|:---|
| **C++17 NDK / JNI Search** | Native compiler overhead, ABI bloat, slow build times | Pure Kotlin `SearchRanker` + SQLite FTS4 | ~2.5 MB |
| **KaTeX & JLaTeXMath** | Bundled JS/CSS web assets, heavy formula engine | Clean native text & Markwon core | ~1.8 MB |
| **Mermaid Diagram Engine** | Bundled `mermaid.html` WebView bridge | Plain code fences & diagrams | ~1.2 MB |
| **AI Assistant Client** | Legacy heavy AI client pruned as out of scope | Zero-SDK `HttpURLConnection` + `org.json` BYOK client with Material 3 `dialog_ai_result.xml` output modal (`v1.3.0`) | ~0.5 MB |
| **Developer Toolbox** | Niche formatting tools cluttering the editor | Clean lightweight scratchpad | ~0.4 MB |
| **WebView PDF Exporter** | Heavy Chromium print compositor and custom CSS editor | Native plain text & `.md` share | ~1.1 MB |
| **ZXing QR Codes** | Heavy barcode matrix generation libraries | Native Android Sharesheet | ~0.6 MB |
| **WorkManager Background** | Persistent background battery consumption | On-demand SAF JSON backup | ~0.8 MB |

---

## 6. Automated Test Coverage Matrix

The codebase is backed by a 7-suite Robolectric + Espresso JVM test suite (`app/src/test/java/com/lightnotes/app/`):

1. **`EditorRegressionTest.kt`:**
   * Plain-text typing and live text capture.
   * Native Markdown preview rendering across all standard syntax and malformed input resilience.
   * Interactive preview checkbox toggles and markdown source synchronization.
   * Formatting selection wrap and cursor insertion without text truncation.
   * Undo/Redo stack restoration and selection position preservation.
   * Physical hardware keyboard shortcuts (`Ctrl+B`, `Ctrl+I`, `Ctrl+Z`, `Ctrl+Y`).
   * Live unsaved text propagation to Android's native share intent.
   * Horizontal divider (`btnInsertDivider`) insertion at cursor with `EditHistoryManager` undo support, plus `scrollThumb` and `RecyclerFastScrollView` layout inflation.
   * Multi-line `<br>` variants, uneven column padding/truncation, and autolink normalization in tables.
   * Native `TableLayout` creation and 1dp border/palette styling.
   * Wide 4-column tables in PDF export with proportional weighted column distribution and zero text truncation.
   * Valid `%PDF-` document export from rich Markdown documents without raw Markdown syntax leaks.
   * True `#000000` OLED Dark PDF generation with pure black background canvas and `%PDF-` magic header.
   * Native ZIP batch archive generation (`BatchExportHelper`) verifying exact entry count, deduplication suffixes, and filename sanitization.
2. **`SearchAndFolderTest.kt`:**
   * Offline FTS4 search ranking title matches strictly above body matches.
   * Exclusion of deleted/trashed notes from search results.
   * Folder filtering, note moving, and folder lifecycle.
   * Pinning, favoriting, and soft-delete/restore/empty trash cycles.
3. **`SyncOutboxAndMigrationTest.kt`:**
   * End-to-end verification of `MIGRATION_2_3` from legacy Room v2 schemas via `Room.databaseBuilder(...).addMigrations(...)`:
     * Verifies that `RoomOpenHelper.onUpgrade()` and `RoomOpenHelper.onValidateSchema()` succeed with 0 warnings or schema mismatch errors.
     * Guarantees 100% data preservation across active notes, folders, and legacy tables (`attachments`, `todos`, `note_tags`, `note_links`).
     * Confirms UUID `globalId` backfilling, tombstone derivation, and `folder_global_id` cross-table resolution.
     * Verifies that Room DAO queries (`getNoteById()`, `getAllFoldersSync()`) operate seamlessly on the migrated database.
   * Atomic `sync_outbox` event logging with persistent `deviceId` and monotonically incrementing revisions.
4. **`BackupAndSecurityTest.kt`:**
   * Full round-trip validation of portable `lightnotes-backup` v1 JSON schema.
   * Passphrase-protected AES-256-GCM `.enotes` encrypted export and import.
   * Non-destructive conflict safety on import (newer timestamp preservation).
   * Biometric app lock authentication gate in `SettingsActivity`.
5. **`PerformanceBenchmarkTest.kt`:**
   * In-memory search ranking latency across 1,200 generated notes (< 100ms).
   * Large 5,000+ character Markdown document rendering performance (< 1000ms under CPU emulation).
6. **`MetadataSplitAndLazyPreviewTest.kt`:**
   * `MarkdownTextUtils.computePreview` leading-blank-line handling and truncation at first `\n` or 100 characters.
   * End-to-end `MIGRATION_2_3` + `MIGRATION_3_4` + `MIGRATION_4_5` v5 schema validation and `note_metadata` backfill from `notes`.
   * Atomic `@Transaction` DAO sync (`insert`, `update`, `togglePinSync`, `toggleFavoriteSync`, `updateFolderSync`, `delete`) keeping `notes` and `note_metadata` synchronized.
   * `NoteEditorActivity` plain-text load via `EXTRA_NOTE_ID` keeping `isMarkdownEngineInitialized() == false` until `btnToggleMode` switches to Preview.

7. **`BugFixVerificationTest.kt`:**
   * API 28/29 `BiometricHelper` authenticator combinations, `SearchRanker` normalized recency monotonicity, FTS4 special character `LIKE` escaping & archive exclusion, code-fence-aware checkboxes, backup/HeyTap fidelity & folder collision remapping, outbox `CREATE` preservation, 4 fixed default folder tabs & bottom-clamped `RecyclerFastScrollView` scrub targets, continued numbered-list / spaced code-block formatting, first-edit undo & trash non-resurrection, M3 AI result dialog inflation, and batch ZIP collision handling.

---

## 7. Full Technical Benchmark Comparison (ADB Telemetry)

Measured via identical non-debuggable Release APK ADB scripts on a **Realme RMX3867 (Android 16, 120 Hz)**:

| Metric | ColorOS Notes (`v16.7.5`) | Moto Notes (`v36.00.05.32.1`) | LightNotes `v1.2.0` (Release) | LightNotes `v1.2.1` (Release) |
| :--- | ---: | ---: | ---: | ---: |
| **APK Size (`base.apk`)** | `245.73 MiB` | `54.90 MiB` | **`2.50 MiB`** | `2.52 MiB` |
| **ART Dexopt / Processes** | `speed-profile` / 1 | `verify` / 2 (`:UI`+BG) | `speed-profile` / 1 | `speed-profile` / 1 |
| **Dataset Tested** | ~250 notes (`904 KB`) | 999 notes (`1.84 MiB`) | **2,394 notes** | **2,394 notes** |
| **Cold Start Mean (`Total`/`Wait`)** | `558.3 / 575.3 ms` | `621.0 / 639.0 ms` | `421.3 / 455.0 ms` | **`407.0 / 436.3 ms`** |
| **Hot Resume Mean (`Total`/`Wait`)** | `92.5 / 105.5 ms` | `94.0 / 105.0 ms` | `71.0 / 80.5 ms` | **`70.5 / 79.5 ms`** |
| **List Scroll Frames Rendered** | `380` | `618` | `462` | `493` |
| **List Scroll Jank (120 Hz)** | `0.79%` (`3` frames) | **`0.00%` (`0` frames)** | **`0.00%` (`0` frames)** | **`0.00%` (`0` frames)** |
| **List Scroll Frames `≤ 8 ms`** | `31.6%` | `98.9%` | `99.4%` | **`99.8%`** |
| **List Scroll (`p50/90/95/99`)** | `9 / 12 / 14 / 24 ms` | `5 / 6 / 6 / 9 ms` | `5 / 5 / 6 / 8 ms` | **`5 / 5 / 5 / 6 ms`** |
| **List Scroll GPU `≤ 3 ms` Share** | `0.8%` | `93.4%` | **`100.0%`** | **`100.0%`** |
| **List Scroll CPU (`Ticks/Frame`)** | `1.392` (`5.29 s`) | `0.417` (`2.58 s`, `:UI`) | `0.621` (`2.87 s`) | **`0.375` (`1.85 s`)** |
| **List Scroll Faults (`min`/`maj`)** | `+62,237` / `+9` | `+4,430` / `+7` | `+14,241` / `+16` | **`+1,047` / `+9`** |
| **List Scroll Combined `TOTAL PSS`** | `292.2 MiB` | `112.8 MiB` | `129.7 MiB` | **`76.2 MiB`** |
| **List Scroll Combined `TOTAL RSS`** | `440.5 MiB` | `323.1 MiB` | `236.5 MiB` | **`182.2 MiB`** |
| **List Scroll Peak `VmHWM` (`:UI`)** | `576.7 MiB` | `220.0 MiB` | `243.1 MiB` | **`198.7 MiB`** |
| **List Scroll SQLite `MEM`/`Ovfl`** | — | — | — | **`0.70 / 0.48 MiB`** |
| **List Views / Threads / WebViews** | `887 / 172 / 1` | `527 / 81 / 0` | **`175 / 49 / 0`** | `205 / 52 / 0` |
| **In-Note Frames Rendered** | `919` (4 Rich View) | `594` (1 Check + 2 Jrnl) | `1,150` (4 Preview) | `1,169` (4 Preview) |
| **In-Note Open & Scroll Jank** | `5.22%` (`48` frames) | `4.21%` (`25` frames) | `2.17%` (`25` frames) | **`1.80%` (`21` frames)** |
| **In-Note Frames `≤ 8 ms` (120 Hz)** | `16.9%` | `53.7%` | `93.6%` | **`95.1%`** |
| **In-Note (`p50/90/95/99`)** | `11 / 17 / 27 / 73 ms` | `8 / 12 / 25 / 73 ms` | `6 / 8 / 9 / 38 ms` | **`6 / 8 / 8 / 36 ms`** |
| **In-Note GPU `≤ 4 ms` Share** | `73.7%` | `88.0%` | `99.8%` | **`99.9%`** |
| **In-Note CPU (`Ticks/Frame`)** | `1.443` (`13.26 s`) | `0.860` (`5.11 s`, `:UI`) | `0.572` (`6.58 s`) | **`0.525` (`6.14 s`)** |
| **In-Editor Combined `TOTAL PSS`** | `332.9 MiB` | `182.6 MiB` | `103.8 MiB` | **`92.4 MiB`** |
| **Peak Kernel RSS (`VmHWM`, `:UI`)** | `582.5 MiB` | `348.2 MiB` | `231.3 MiB` | **`230.7 MiB`** |
| **Post-Close Retained `TOTAL PSS`** | `305.6 MiB` | `164.9 MiB` | `100.4 MiB` | **`99.5 MiB`** |
| **Editor `WebViews` / Peak `Bitmaps`** | `1` / `30` (`32.94 MiB`) | `1` / `8` (`0.94 MiB`) | **`0` / `7` (`1.29 MiB`)** | **`0` / `9` (`1.41 MiB`)** |

- All builds were tested as non-debuggable Release APKs on Realme RMX3867 (Android 16, 120 Hz). LightNotes `v1.2.0`, LightNotes `v1.2.1`, and native ColorOS Notes ran at `dexopt: speed-profile`.
- Moto Notes was patched to remove Motorola framework dependencies for Realme compatibility, runs at `dexopt: verify` (no `.prof` baseline profile), and splits across two processes (`com.motorola.stylus` + `:UI`).
- In-note tests opened and scrolled 4 notes in LightNotes (Markwon Preview mode) and ColorOS Notes (Rich View), and 3 notes in Moto Notes (1 Checklist + 2 Journal).

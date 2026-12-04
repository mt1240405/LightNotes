> [!WARNING]
> **Use Official Releases Only:** The `main` branch is under active development and may contain unfinished features or bugs. For daily use, always download the latest stable APK from the **Releases** page.

<div align="center">

# ⚡ LightNotes

### *The 2.54 MiB Local-First Technical Notebook for Android*

> **Open ➔ Write ➔ Read ➔ Share**  
> *Local-first now. Sync-ready by design. Cloud when needed.*

[![Android](https://img.shields.io/badge/Platform-Android%208.0%2B%20(API%2026%E2%80%9335)-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com)
[![Release](https://img.shields.io/badge/Release-v1.3.0-FFB200?style=flat-square)](https://github.com/mt1240405/LightNotes/releases/tag/v1.3)
[![APK Size](https://img.shields.io/badge/Release%20APK-2.54%20MiB-00E676?style=flat-square)](https://github.com/mt1240405/LightNotes/releases/tag/v1.3)
[![UI](https://img.shields.io/badge/UI-100%25%20Native%20Views%20%2B%20M3-000000?style=flat-square)](https://m3.material.io)
[![Refresh Rate](https://img.shields.io/badge/Display-144Hz%20Peak-7C4DFF?style=flat-square)](#-key-features)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=flat-square)](LICENSE)

<br/>

**[📥 Download Latest Release APK (v1.3.0)](https://github.com/mt1240405/LightNotes/releases/tag/v1.3)** • **[📖 Architecture Guide](docs/ARCHITECTURE.md)** • **[📘 Complete User Guide](docs/USER_GUIDE.md)** • **[✅ Resolved Issues](docs/USER_GUIDE.md#9-known-issues--what-is-not-fixed-yet)** • **[📦 Import & Export Guide](HOW_TO_IMPORT_AND_EXPORT.md)** • **[🔄 Sync Specification](docs/SYNC_ARCHITECTURE.md)**

<br/>

---

</div>

## 💡 Why LightNotes?

Modern default note applications on phones (ColorOS Notes, Samsung Notes, Apple Notes, Google Keep) have quietly transformed into bloated 70–140 MB web portals. They take 1.5–2.5 seconds to open, force you past cloud account banners, render through heavy Chromium WebViews, and lock your technical notes into proprietary formats.

**LightNotes was built to reject that bloat.** It is an uncompromising personal developer scratchpad and markdown notebook engineered with strict mechanical sympathy:

### 📊 Benchmarks (Measured via ADB on Realme RMX3867, Android 16, 120 Hz)

| Metric | ColorOS / Realme Notes (`v16.7.5`) | Moto Notes (`v36.00.05.32.1`) | LightNotes `v1.2.0` (Release) | LightNotes `v1.2.1` (Release) | LightNotes `v1.3.0` (Release) | LightNotes `v1.3A` (`no-scroll`) |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: |
| **APK Size (`base.apk`)** | 245.73 MiB | 54.90 MiB | **2.50 MiB** | 2.52 MiB | 2.54 MiB | 2.53 MiB |
| **Dataset Tested** | ~250 notes (`904 KB` DB) | 999 notes (`1.84 MiB` DB) | 2,394 notes | 2,394 notes | **2,396 notes** | Same device DB |
| **Cold Start (Mean)** | 558.3 ms | 621.0 ms* | 421.3 ms | 407.0 ms | 445.0 ms | **379.0 ms** |
| **Hot Resume (Mean)** | 92.5 ms | 94.0 ms | 71.0 ms | 70.5 ms | 75.0 ms | **68.5 ms** |
| **List Scroll Jank (120 Hz)** | 0.79% | **0.00%** | **0.00%** | **0.00%** | **0.00%** | 0.24% |
| **List Scroll `≤ 8 ms` (120 Hz)** | 31.6% | 98.9% | 99.4% | **99.8%** | 99.3% | 98.3% |
| **List Scroll Frame Times (p50/90/95/99)** | 9 / 12 / 14 / 24 ms | 5 / 6 / 6 / 9 ms | 5 / 5 / 6 / 8 ms | **5 / 5 / 5 / 6 ms** | 5 / 6 / 7 / 8 ms | 5 / 6 / 6 / 10 ms |
| **List Scroll Combined PSS** | 292.2 MiB | 112.8 MiB (`:UI` + BG) | 129.7 MiB | 76.2 MiB | 63.7 MiB | **54.3 MiB** |
| **In-Note Open & Scroll Jank** | 5.22% | 4.21% | 2.17% | **1.80%** | 2.43% | 2.06% |
| **In-Note `≤ 8 ms` (120 Hz)** | 16.9% | 53.7% | 93.6% | **95.1%** | 92.2% | 91.3% |
| **In-Note CPU (Ticks / Frame)** | 1.443 | 0.860 | 0.572 | 0.525 | 0.531 | **0.510** |
| **In-Editor Combined PSS** | 332.9 MiB | 182.6 MiB (`:UI` + BG) | 103.8 MiB | 92.4 MiB | 95.8 MiB | **82.6 MiB** |
| **Peak Kernel RSS (`VmHWM`, `:UI`)** | 582.5 MiB | 348.2 MiB | 231.3 MiB | **230.7 MiB** | 269.2 MiB | 267.8 MiB |
| **Post-Close Retained PSS** | 305.6 MiB | 164.9 MiB (`:UI` + BG) | 100.4 MiB | 99.5 MiB | 100.8 MiB | **87.3 MiB** |
| **Live WebViews / Peak Bitmaps** | 1 / 30 (32.94 MiB) | 1 / 8 (0.94 MiB) | **0 / 7 (1.29 MiB)** | **0 / 9 (1.41 MiB)** | **0 / 10 (1.60 MiB)** | **0 / 10 (1.60 MiB)** |

- All builds were tested as non-debuggable Release APKs via identical ADB scripts on a Realme RMX3867 (Android 16, 120 Hz). LightNotes `v1.2.0`, `v1.2.1`, `v1.3.0`, `v1.3A`, and native ColorOS / Realme Notes ran at `dexopt: speed-profile`.
- `*` Moto Notes was patched to remove Motorola framework dependencies for Realme compatibility, runs at `dexopt: verify` (no `.prof` baseline profile), and splits across two processes (`com.motorola.stylus` + `:UI`).
- In-note tests opened and scrolled 4 notes in LightNotes (Markwon Preview mode) and ColorOS Notes (Rich View), and 3 notes in Moto Notes (1 Checklist + 2 Journal).
- LightNotes `v1.2.1` splits lightweight list metadata (`note_metadata` with write-time preview pre-computation) from full note bodies and loads Markwon lazily on Preview—cutting home-list PSS to `76.2 MiB`, list CPU to `0.375` ticks/frame, and SQLite memory to `0.70 MiB` while maintaining `0.00%` list-scroll jank (`99.8% ≤ 8 ms`) across 2,394 notes.
- LightNotes `v1.3.0` drops home-list PSS further to `63.7 MiB` (`192.2 MiB` peak RSS, `0.62 MiB` SQLite, `0.00%` list jank across 2,396 notes) via Room v5 schema pruning while adding the static 4-tab home bar, custom Folders dialog, Material 3 AI result sheet, and non-blocking fast-scroll overlays.
- LightNotes [`v1.3A`](https://github.com/mt1240405/LightNotes/releases/tag/v1.3A) ([`no-scroll`](https://github.com/mt1240405/LightNotes/tree/no-scroll) branch) removes custom fast-scroll overlay views (`RecyclerFastScrollView` and editor `scrollThumb`), reaching **379.0 ms** cold start, **68.5 ms** hot resume, **54.3 MiB** list PSS (`189.3 MiB` peak RSS), **82.6 MiB** in-editor PSS, **0.510 ticks/frame** in-note CPU, and **87.3 MiB** post-close PSS.

---

## 📸 Screenshots

<div align="center">
<table>
  <tr>
    <td align="center"><b>Home List (OLED Dark)</b></td>
    <td align="center"><b>2-Column Grid View</b></td>
    <td align="center"><b>Batch Multi-Select</b></td>
  </tr>
  <tr>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-30-46-67_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="Home List (OLED Dark)" width="220"/></td>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-32-24-22_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="2-Column Grid View" width="220"/></td>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-30-50-11_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="Batch Multi-Select" width="220"/></td>
  </tr>
  <tr>
    <td align="center"><b>Note Editor &amp; Toolbar</b></td>
    <td align="center"><b>Editor Overflow Menu</b></td>
    <td align="center"><b>Settings &amp; Backups</b></td>
  </tr>
  <tr>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-32-34-12_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="Note Editor &amp; Toolbar" width="220"/></td>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-32-40-20_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="Editor Overflow Menu" width="220"/></td>
    <td align="center"><img src="captures/Screenshot_2026-12-03-11-32-29-14_2666ac7dec1cdef96ac7c00f24807bab.jpg" alt="Settings &amp; Backups" width="220"/></td>
  </tr>
</table>
</div>

---

## ✨ Key Features

### 🖤 True `#000000` OLED Dark Canvas & Material 3
* **Zero-Pixel Black:** True `#000000` canvas across all activities, app bars, and system navigation bars.
* **No Muddy Greys:** Material 3 surface elevation overlays are strictly disabled (`elevationOverlayEnabled = false`), keeping dark surfaces pure pitch-black.
* **Crisp Hierarchy:** Flat `#121214` note cards with subtle `1dp` `#242426` hairline borders and `14dp` rounded corners. Popups and bottom sheets use `#1C1C1E` surfaces with `16–20dp` corners.
* **Static Home Bar & Organized Custom Folders:** Non-scrolling header, search bar, and a fixed 4-tab filter bar (`All Notes`, `Favorites`, `Archive`, `Trash`) sit permanently above the notes list so notes never slide beneath them, while custom folders open via a dedicated top-right **Folders** button with active folder indicators.
* **Refined Typography:** Primary text in anti-glare `#F5F5F7` off-white (dark) / `#1A1B1E` (light), secondary metadata in `#8E8E93` / `#636773` (`13sp`), consistent Day/Night navigation bar icon contrast (`API 27+`), and signature `#FFB200` amber gold accent.

### ✍️ Developer-Grade Markdown & Interactive Checklists
* **Instant Native Preview:** Fast Markwon markdown parsing with zero WebViews.
* **Interactive Preview Checkboxes:** Checkbox taps (`- [ ]` / `- [x]`) in preview mode compute touch slop accurately, flip the raw markdown tokens in-place, preserve scroll position, and trigger autosave seamlessly.
* **Spacious Tables & Code Blocks:** Custom `TableTheme` with `12dp` cell padding, styled `1dp` borders, and distinct header/odd row colors. Fenced code blocks sit on flat `#121214` backgrounds.
* **Lightweight `/` Slash Command Menu:** Type `/` anywhere to trigger a floating menu for instant inserts (`H1`, `H2`, `Checkbox`, `Bullet`, `Number`, `Image`, `Code`, `Quote`, `AI`).

### ↶ Pinned Undo/Redo, Formatting & Interactive Scrollbars
* **Always in Reach:** Undo (`↶`) and Redo (`↷`) buttons are permanently pinned to the left of the bottom formatting toolbar—accessible instantly without horizontal scrolling while typing, alongside Bold, Italic, Heading, Bullet/Numbered Lists, Checklists, Image, Link, Code Block, Blockquote, and Horizontal Divider (`---`) controls.
* **Adaptive Dimming:** Automatically dims (`alpha = 0.35f`) when the history stack is empty.
* **Interactive Fast-Scroll Thumbs:** Non-blocking right-edge draggable scrollbar thumbs in both the home notes list (`RecyclerFastScrollView`, spanning strictly from right below the fixed folder bar to the bottom inset with bottom clamping at the last note) and editor/preview (`scrollThumb`) let you scrub through long notes and 2,400+ note libraries smoothly without blocking normal taps or overscrolling.

### 🗂️ Batch Multi-Select & Native ZIP Archive Export
* **Contextual Selection Bar:** Tap the selection icon or long-press any note card to enter batch mode with tactile checkmarks and vivid `#FFB200` amber borders.
* **Batch Operations:** Select All, Pin/Unpin, or Delete/Restore multiple notes in one tap.
* **Discrete ZIP Archive:** Export selected notes as an isolated `.zip` archive via `java.util.zip.ZipOutputStream` with ZERO external dependencies. Choose from Markdown, Plain Text, PDF (Light), PDF (OLED Dark), or PNG Images—each note is rendered individually into its own file with automatic filename deduplication (NO combined document merging).

### 📤 Zero-Dependency 1-Tap Document Export & OLED Dark PDF
Share individual notes instantly in any format with zero heavy export libraries:
* **📄 Multi-Page Document (PDF):** Generates standard printable A4 (595x842 pt) multi-page PDF documents with proportional table layouts and downsampled inline images via native `android.graphics.pdf.PdfDocument`.
* **🖤 OLED Dark PDF Mode:** Fill the entire A4 canvas with true `#000000` pitch black, `#F5F5F7` crisp off-white typography, and `#FFB200` amber accents.
* **🖼️ High-Resolution Card Image (PNG):** Renders a pixel-perfect 1080px note card with theme background, title, metadata timestamp, separator line, and wrapped typography via native `Canvas` + `Bitmap`.
* **📝 Raw Markdown (.md):** Exports standard Markdown files for Obsidian, Logseq, Notion, or GitHub.
* **📋 Clean Plain Text:** Copies or shares text with Markdown formatting tokens cleanly stripped.

### 🖼️ Zero-Library Local Inline Images
* Pick photos directly from your gallery via Android Jetpack `PickVisualMedia(ImageOnly)` with zero legacy storage permissions.
* Images are streamed to private internal storage (`filesDir/images/`) and referenced via standard Markdown `![image](file://...)`.
* Decoded on background threads using Markwon's `ImagesPlugin` + `DefaultDownScalingMediaDecoder` with `BitmapFactory.Options(inSampleSize)` scaled to screen width—preventing OOM errors with **ZERO Coil or Glide overhead**.

### 📌 Add to Home Screen Shortcuts
* Pin any high-frequency note directly to your Android launcher home screen via `ShortcutManagerCompat.requestPinShortcut(...)` for instant one-tap access.

### 🤖 Tiny Zero-SDK BYOK AI Assistant *(Off by Default)*
* **Zero Bloat (~15 KB):** Built with pure `HttpURLConnection` and `org.json.JSONObject`. Zero external AI SDKs, zero third-party analytics, zero tracking.
* **Bring Your Own Key (BYOK):** Completely optional and disabled by default. Configure your endpoint URL (compatible with OpenAI, OpenRouter, Groq, DeepSeek, or local Ollama / LM Studio), model name, and API key in Settings.
* **1-Tap Actions (Material 3 Result Modal):** Summarize note, fix grammar & tone, or convert messy text into clean Markdown inside an outlined `28dp` Material 3 dialog with copyable surface container output and responsive `Copy` / `Append` / `Replace` pill buttons.

### 🔒 Biometric Security & Portable Encrypted Backups
* **Biometric App Lock:** Secure your notes behind hardware fingerprint or facial authentication (`BiometricPrompt`).
* **Portable `lightnotes-backup` JSON:** Open, versioned JSON backup format preserving notes, folders, and timestamps.
* **AES-256-GCM Encrypted Archives (`.enotes`):** Passphrase-protected encrypted backups via standard `javax.crypto` (PBKDF2WithHmacSHA256, 10,000 iterations, 16-byte random salt, 12-byte IV).
* **HeyTap / ColorOS Notes Importer:** Built-in 1-tap migration for users moving away from stock Realme/OPPO notes backups.

### 🔍 SQLite FTS4 Full-Text Search & `note_metadata` Index Split
* **Lightweight `note_metadata` Table:** Home screen queries read precomputed `NoteMetadata` rows (`title`, 100-char/first-line `preview`, `updatedAt`, flags, and checklist counts) using `Flow` + `collectLatest`, keeping `RecyclerView` binding strictly zero-I/O and zero-parsing with no mid-scroll body fetches.
* **On-Demand Body Loading & Lazy Preview:** Opening a note loads the full body into the plain-text editor on `Dispatchers.IO`, while Markwon initializes lazily only when switching to Preview mode.
* **Fast FTS4 Search:** Instant search powered by SQLite FTS4 with title-prioritized ordering and pure Kotlin `SearchRanker`.

---

## 🏛️ System Architecture

LightNotes is organized into four strictly decoupled layers following a **Sync-Ready Local-First Architecture** (`notes` + `note_metadata` Room v5 split, lazy native Markwon preview, manual Kotlin dependency wiring, and zero custom native JNI).

> For the full 4-layer architecture diagram, database schema & migration details, and technical telemetry, read **[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)**.  
> For the 11-step synchronization specification (delta synchronization, CRDT LWW-element-set conflict resolution, and REST protocol design), read **[docs/SYNC_ARCHITECTURE.md](docs/SYNC_ARCHITECTURE.md)**.

---

## 📦 Verified Build Footprint

LightNotes enforces a strict **Release APK budget under 10 MB**. Verified measurements with R8 code and resource shrinking:

| Variant | File | Size | Verification |
|:---|:---|:---|:---|
| **Release APK** | `app-release.apk` | **2.54 MiB** (`2,658,741` bytes) | **PASS (`v1.3.0`, 75% below 10 MB limit)** |
| **Debug APK** | `app-debug.apk` | **8.14 MiB** (`8,537,392` bytes) | Clean unminified debug build (`v1.3.0`) |

### How 5+ MB of Bloat Was Eliminated:
* ✂️ **NDK / C++ Subsystem Removed:** Replaced native C++ search with pure Kotlin `SearchRanker` + SQLite FTS4 (**-2.5 MB**).
* ✂️ **KaTeX & JLaTeXMath Removed:** Bundled math web assets and formula runtimes removed in favor of clean markdown text (**-1.8 MB**).
* ✂️ **Mermaid WebView Removed:** Diagram webviews removed in favor of native code fences and plaintext diagrams (**-1.2 MB**).
* ✂️ **Chromium PDF Exporter Removed:** Replaced with Android's native `android.graphics.pdf.PdfDocument` (**-1.1 MB**).
* ✂️ **Coil / Glide Image Loaders Removed:** Replaced with native `BitmapFactory.Options` downscaling decoder (**-0.8 MB**).
* ✂️ **ZXing QR Code Library Removed:** Replaced with Android's native Sharesheet (**-0.6 MB**).

---

## 🧪 Automated JVM Test Suite

LightNotes is covered by 7 automated Robolectric + Espresso JVM test suites:

```powershell
.\gradlew.bat testDebugUnitTest
```

* `EditorRegressionTest.kt`: Markdown parsing, undo/redo state preservation, interactive checkbox touch toggling, formatting shortcuts (`Ctrl+B/I/Z/Y`), horizontal divider (`---`) button & undo, fast-scroll view inflation, live unsaved text sharing.
* `SearchAndFolderTest.kt`: FTS4 search ranking (title matches strictly prioritized), exclusion of deleted notes, folder filtering, and note lifecycle.
* `SyncOutboxAndMigrationTest.kt`: Non-destructive Room `MIGRATION_2_3` from v2 (100% data preservation, canonical table recreation, UUID backfilling) and transactional outbox event logging.
* `BackupAndSecurityTest.kt`: JSON backup round-trip, AES-256-GCM `.enotes` encrypted archives, conflict safety, biometric authentication gate.
* `PerformanceBenchmarkTest.kt`: Search latency across 1,200 notes (< 100ms) and large 5,000-character Markdown rendering benchmark.
* `MetadataSplitAndLazyPreviewTest.kt`: `MarkdownTextUtils.computePreview` truncation, `MIGRATION_2_3` through `MIGRATION_4_5` schema & backfill verification, atomic `@Transaction` DAO sync, and plain-text editor load vs. lazy Markwon Preview initialization.
* `BugFixVerificationTest.kt`: API 28/29 biometric authenticators, search recency monotonicity, FTS special characters & archive filtering, code-fence checkboxes, backup/HeyTap fidelity, folder collision remapping, outbox `CREATE` preservation, 4 fixed default folder tabs & bottom-clamped `RecyclerFastScrollView` scrub targets, continued numbering / code-fence formatting, M3 AI result dialog inflation, and batch ZIP duplicate handling.

---

## 🔨 Building from Source

### Prerequisites
* JDK 17 (e.g. OpenJDK 17 or Microsoft JDK 17)
* Android SDK 35 (compileSdk 35, minSdk 26)

### Clone & Build
```bash
git clone https://github.com/mt1240405/LightNotes.git
cd LightNotes

# Run JVM Unit Tests
./gradlew testDebugUnitTest

# Build Optimized Release APK (2.54 MiB)
./gradlew assembleRelease
# Output: app/build/outputs/apk/release/app-release.apk

# Build Debug APK
./gradlew assembleDebug
# Output: app/build/outputs/apk/debug/app-debug.apk

# Install Debug APK to Connected Device via ADB
adb install -r -d ./app/build/outputs/apk/debug/app-debug.apk
```

---

## 📂 Portable Backup Specification (`lightnotes-backup` v1)

Backups are completely open, human-readable JSON files:

```json
{
  "format": "lightnotes-backup",
  "version": 1,
  "exportedAt": "2026-11-24T17:00:00Z",
  "notes": [
    {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "title": "Architecture Overview",
      "content": "# Architecture Overview\nSystem design notes...",
      "createdAt": 1700000000000,
      "updatedAt": 1700005000000,
      "folder": "Engineering",
      "pinned": true,
      "favorite": false
    }
  ],
  "folders": [
    {
      "id": "330e8400-e29b-41d4-a716-446655440011",
      "name": "Engineering",
      "color": "#FFB200",
      "createdAt": 1700000000000
    }
  ]
}
```

---

## 📄 License

LightNotes is open-source software licensed under the **[Apache License 2.0](LICENSE)**.

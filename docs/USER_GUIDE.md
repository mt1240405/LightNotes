# LightNotes User Guide

> **Applies to:** **LightNotes v1.3.0**

Welcome to **LightNotes** — a fast, private, offline-first notebook designed so you can open, write, read, and share your notes without clutter or account sign-ins.

---

## 1. Home Screen & Navigating Your Notes

When you open LightNotes, you land directly on your notes list:

- **Note Cards:** Each card shows the note's **title**, a short **preview** of the first line, a **checklist progress counter** (such as `2/5`) when the note has to-do items, and the **last updated** timestamp.
- **Total Note Count & Active Folder Indicator:** Below the search bar, the home screen displays how many notes match your current filter (along with the active custom folder name when viewing a custom folder).
- **Pinned Notes:** Notes you pin always stay anchored at the top of the list so important reminders and daily lists stay within reach.
- **List & Grid Views:** Tap the view toggle button in the top bar to switch between a single-column **List** view and a two-column **Grid** view.
- **Fast-Scroll Thumb:** A right-edge non-blocking thumb spans cleanly below the static folder bar to the bottom of the screen for rapid scrubbing across 2,400+ notes without scrolling past the last note.

---

## 2. Creating, Writing & Formatting Notes

Tap the **+** button in the bottom-right corner to start a new note, or tap any card to open an existing one.

- **Automatic Saving:** Your title and note body save automatically while you type and whenever you leave the note.
- **Pinned Undo (`↶`) & Redo (`↷`):** Both buttons stay pinned to the left side of the bottom formatting bar so you can undo or redo edits without scrolling the toolbar.
- **Scrollable Formatting Toolbar:** Swipe across the bottom bar to use every formatting tool:
  - **Bold** and *Italic* (wraps selected text or inserts markers at your cursor)
  - **Headings** (adds a heading prefix to the line)
  - **Bullet Lists**, **Numbered Lists**, and **Checklists**
  - **Links**, **Quotes**, **Code Blocks**, and **Horizontal Dividers**
  - **Gallery Photos** (inserts a photo from your device)
- **Quick Slash (`/`) Menu:** Type **`/`** anywhere in your note to open a popup menu for instant inserts: **H1**, **H2**, **Checkbox**, **Bullet**, **Number**, **Image**, **Code**, **Quote**, and **AI**.

---

## 3. Preview Mode, Interactive Checklists & Photos

- **Toggle Preview (Eye Icon):** Tap the **eye icon** at the top of the editor to switch between plain Writing mode and formatted **Preview** mode, where headings, tables, clickable web links, horizontal dividers, code blocks, and photos appear cleanly formatted.
- **Interactive Checklists:** In Preview mode, tap any checkbox directly to check or uncheck the item without switching back to Writing mode—your change is saved automatically.
- **Gallery Photos:** Pick photos safely from your gallery using the system photo picker with no extra storage permissions required.

---

## 4. Organizing & Finding Notes

- **Static Folder Bar & Folders Button:** Switch cleanly across the 4 fixed default tabs (**All Notes**, **Favorites**, **Archive**, **Trash**) in a non-scrolling static bar below the search box, or tap the **Folders** icon in the top-right toolbar to browse, switch between, create, rename, or delete custom folders (the **Folders** icon highlights amber and shows the active folder name beside the note count).
- **Move to Folder:** Inside a note, tap **`⋮` → `Move to folder...`** to assign the note to a folder or return it to the main list.
- **Pin & Favorite:** Pin priority notes to keep them at the top, or mark notes as **Favorites** so they appear in the **Favorites** tab.
- **Home Screen Shortcuts:** Inside a note, tap **`⋮` → `Add to Home screen`** to place a one-tap shortcut to that note directly on your phone's launcher.
- **Archive vs. Trash:** **Archive** hides finished notes from your main list while keeping them searchable and safe; **Trash** holds deleted notes until you restore them or delete them permanently.
- **Searching:** Type in the home screen search bar to filter across your notes, or open a note and tap **`⋮` → `Find in note`** to search inside that note.

---

## 5. Batch Actions & ZIP Export

1. Long-press any note card (or tap the **checkmark icon** in the top-right bar) to enter multi-select mode.
2. Tap additional notes or tap **Select All**.
3. From the selection bar, you can **Pin/Unpin**, **Move to Trash** (or **Restore** / **Delete Permanently** in Trash), or tap **Share** to export all selected notes as a **`.zip` archive** containing one individual file per note in any of 5 formats: **Markdown**, **Plain Text**, **PDF (Light)**, **PDF (OLED Dark)**, or **PNG Image**.

---

## 6. Sharing & Exporting Individual Notes

Inside any note, tap the **Share** button to export that note in any of 5 formats:
- **Plain Text:** Shares clean text with formatting markers removed.
- **Markdown (`.md`):** Shares a standard `.md` file compatible with other Markdown notebooks.
- **High-Res Card Image (`.png`):** Renders your note as a crisp, shareable image card.
- **Printable Light PDF:** Exports a multi-page printable document on a clean white page.
- **OLED Dark PDF:** Exports a multi-page document on a pure pitch-black background.

---

## 7. Settings, Themes, Security & Backups

Tap the **Settings** (gear) icon in the top-right corner of the home screen:
- **Theme:** Switch between **System Default**, **Light**, and true pitch-black **OLED Dark**.
- **Biometric App Lock:** Turn on **Biometric App Lock** to require fingerprint, face recognition, or device PIN when opening LightNotes.
- **Backups & Migration:** Export portable backups (**`Export JSON Backup`**), restore portable backups (**`Restore JSON Backup`**), create or restore passphrase-protected encrypted backups (**`Export Encrypted Backup (.enotes)`** / **`Restore Encrypted Backup (.enotes)`**), or import directly from ColorOS/Realme Notes (**`Import Realme / HeyTap Backup`**).
- For complete backup, restore, and cross-app migration instructions, see **[How to Import & Export](../HOW_TO_IMPORT_AND_EXPORT.md)**.

---

## 8. Optional AI Assistant

LightNotes includes an optional **AI Assistant (Optional BYOK)** that is turned off by default:
1. Open **Settings** → **AI Assistant (Optional BYOK)** and enter your **API Key**, **API Endpoint URL** (compatible with Groq, Gemini OpenAI-compatible endpoints, OpenRouter, OpenAI, or local Ollama), and **Model Name**.
2. Inside any note, tap **`⋮` → `AI Assistant`** (or type **`/AI`**) and choose **Summarize Note**, **Fix Grammar & Tone**, or **Format as Clean Markdown**.
3. In the **AI Result** window, scroll through long responses while the action buttons remain visible at the bottom:
   - **Replace Selection / Replace Note:** Replaces your highlighted text or the full note body.
   - **Append:** Adds the AI response to the end of your note wrapped with horizontal divider lines above and below.
   - **Copy / Close (`✕`):** Copies the text or closes the window.

---

## 9. Known Issues & What Is Not Fixed Yet

All previously tracked known issues listed in `v1.2.x` releases have been resolved in **LightNotes v1.3.0**:

- **In-Note Search (`Find in note`):** Searches both note title and body/preview matches dynamically and smoothly scrolls Edit, Preview, and Title views to the active match (`Previous`/`Next`).
- **Unarchiving Notes:** Tapping **Unarchive** restores notes cleanly back to All Notes and displays `"Note restored from Archive"`.
- **Pinned Notes in Archive & Trash:** Archiving and trashing protect pin/restore invariants, and Pin controls are guarded/hidden inside Archive and Trash views.
- **Restoring from Trash:** Opening a trashed note shows read-only protection with **Restore note** and **Delete permanently** inside the **`⋮`** overflow menu.
- **Folders Toolbar & "Add to Folder":** Home bar displays a fixed non-scrolling 4-tab row (**All Notes**, **Favorites**, **Archive**, **Trash**) beneath a static search/header area, custom folders are accessed and managed cleanly via the dedicated top-right **Folders** button, and **Move to folder...** inside notes eagerly loads all folders.
- **Undo History on Formatting Toolbar:** Formatting toolbar buttons, `/` slash commands, gallery photos, horizontal dividers, and preview checkbox toggles register cleanly with undo/redo.
- **Formatting Toolbar Quirks:** **Code Block** inserts clean blank-line-spaced ```` ``` ```` fences (or inline backticks for single-line selections), **Numbered List** continues sequential numbering (`2. `, `3. `, ...) after preceding numbered lines, and **Heading** cycles `#` -> `##` -> `###` -> clear without adding duplicate spaces.
- **XML & Day/Night Theme Consistency:** Toolbar/editor vector drawables (`ic_divider`, `ic_text_format`, `ic_image`), M3 surface/border tokens across Light (`#F6F7F9`) and OLED Dark (`#000000`), and API 27+ light/dark navigation bar icon contrast (`values-v27` / `values-night-v27`) are unified.

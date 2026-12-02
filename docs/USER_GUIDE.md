# LightNotes User Guide

Welcome to **LightNotes** — a fast, private, offline-first notebook designed so you can open, write, read, and share your notes without clutter or account sign-ins.

---

## 1. Home Screen & Navigating Your Notes

When you open LightNotes, you land directly on your notes list:

- **Note Cards:** Each card shows the note's **title**, a short **preview** of the first line, a **checklist progress counter** (such as `2/5`) when the note has to-do items, and the **last updated** timestamp.
- **Total Note Count:** Below the search bar, the home screen displays how many notes match your current folder or search.
- **Pinned Notes:** Notes you pin always stay anchored at the top of the list so important reminders and daily lists stay within reach.
- **List & Grid Views:** Tap the view toggle button in the top bar to switch between a single-column **List** view and a two-column **Grid** view.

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

- **Top Filter Tabs:** Switch between **All Notes**, **Favorites**, **Archive**, **Trash**, and your single-level flat folders using the tabs near the top of the home screen.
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

The following issues are known in the current build and have not been fixed yet:

- **In-Note Search (`Find in note`):** Match counts currently ignore words in the note title, and the next/previous jump buttons do not move to the highlighted match.
- **Unarchiving Notes:** Tapping **Unarchive** on an archived note fails to move it back and incorrectly shows a *"Note archived"* message.
- **Pinned Notes in Archive & Trash:** Pinned notes cannot be archived until unpinned first, and the **Pin** option still appears inside Archive and Trash folders where pinning should not apply.
- **Restoring from Trash:** There is currently no **Restore** button inside a note when opened directly from the Trash folder (use multi-select **Restore** from the Trash list instead).
- **Folders Toolbar & "Add to Folder":** Folders currently appear in a scrolling bar at the top instead of keeping 4 quick folders with a dedicated **View Folders** icon button in the top-right corner, and the folder list fails to load when tapping **Add to folder** inside a note.
- **Undo History on Toolbar & AI Edits:** Formatting toolbar buttons and AI Assistant insertions do not currently register as undoable steps.
- **Formatting Toolbar Quirks:** The **Code Block** button does not insert a clean blank block with surrounding spacing, the **Numbered List** button only inserts `1.` instead of continuing the numbering, and the **Heading** button adds an extra space on every tap even when a heading `#` is already at the start of the line.

# How to Import & Export Notes in LightNotes

This guide covers:
1. Exporting your notes from LightNotes (default full backup & individual/ZIP exports)
2. Importing backups into LightNotes (including conflict handling, flat folder rules, and automatic preview generation)
3. A **ready-to-paste AI conversion prompt** to migrate notes from any external app into LightNotes

---

## 1. Exporting Notes from LightNotes (Default App Export)

### Full Library Backup (`lightnotes-backup` JSON or Encrypted `.enotes`)
1. Open **LightNotes** and tap the **Settings** (gear) icon in the top-right corner of the home screen.
2. Scroll to **Backup & Restore** and choose:
   - **Export JSON Backup**: Opens Android's system file picker (`CreateDocument`) so you can choose any save location on your phone (for example, `Downloads` or Google Drive). The default filename is `LightNotes_Backup_YYYYMMDD_HHmmss.json`.
   - **Export Encrypted Backup**: Prompts you to enter a passphrase, then opens Android's system file picker to save `LightNotes_Backup_YYYYMMDD_HHmmss.enotes` (AES-256-GCM encrypted using PBKDF2WithHmacSHA256, 10,000 iterations, 16-byte random salt, and 12-byte IV).
3. **What the exported JSON contains:**
   - Top-level metadata: `"format": "lightnotes-backup"`, `"version": 1`, `"exportedAt"` (UTC ISO-8601 timestamp).
   - `"folders"`: All folders with `id` (UUID), `name`, `color`, and `createdAt` (epoch ms).
   - `"notes"`: All notes with `id` (UUID), `title`, `content` (Markdown), `createdAt` (epoch ms), `updatedAt` (epoch ms), `folder` (folder name or `""` for root), `pinned`, and `favorite`.

### Single-Note & Batch ZIP Exports
- **Single Note:** Open any note → tap **Share** to export as Markdown (`.md`), Plain Text, PDF (Light or OLED Dark), or a PNG card image.
- **Batch Multi-Select ZIP:** Long-press any note card (or tap **Select** on the home screen), select multiple notes, and tap **Share** to export a `.zip` archive containing one separate file per note in Markdown, Plain Text, PDF (Light / OLED Dark), or PNG.

---

## 2. Importing Notes into LightNotes

1. Open **LightNotes** → tap **Settings** (gear) → scroll to **Backup & Restore**.
2. Choose one of:
   - **Restore JSON Backup**: Select any valid `lightnotes-backup` `.json` file.
   - **Restore Encrypted Backup (.enotes)**: Enter your passphrase and select your `.enotes` file.
   - **Import Realme / HeyTap Backup**: Select a Realme / OPPO / ColorOS Notes JSON backup to convert and import directly.
3. LightNotes imports your notes inside a single atomic database transaction and shows a toast with the number of imported/merged notes.

### How Conflicts, Folders & Previews Work on Import
- **Conflict & Duplicate Handling:** Folders are matched by `id` (`globalId`) or `name` so existing folders are never duplicated. Notes are matched by `id` (`globalId`):
  - New notes are inserted cleanly.
  - Existing notes with the same `id` are updated **only if** the incoming note's `updatedAt` timestamp is strictly newer than the local copy; otherwise your local note is preserved.
- **Flat Single-Level Folder Structure:** LightNotes keeps notes at a single flat level—**root** (`folder: ""` or omitted) by default, or inside **one single-level folder** (`folder: "<Folder Name>"`). Nested subfolders are not used. If a note references a folder name that does not exist yet, LightNotes creates that folder automatically on import.
- **Automatic Preview & Search Indexing:** Every imported note is inserted into `notes`, automatically generates its `note_metadata` row (computing the first-line / 100-character `preview` and checklist counts), and updates the `notes_fts` full-text search index for active notes.

---

## 3. Complete Copy-Pasteable AI Conversion Prompt

Copy the entire prompt inside the code block below and paste it into any AI assistant (ChatGPT, Claude, Gemini, etc.) along with your exported notes from Apple Notes, Google Keep, Notion, Obsidian, Moto Notes, ColorOS Notes, Samsung Notes, or a folder of `.md`/`.txt` files.

```text
You are a data migration assistant. Convert the attached/provided notes export into a valid LightNotes backup JSON file named `lightnotes_import.json` that can be imported directly into the LightNotes Android app.

========================================================================
1. CONTEXT & GOAL
========================================================================
- Source export: Notes exported from an external app (Apple Notes, Google Keep, Notion, Obsidian, Moto Notes, ColorOS Notes, Samsung Notes, or plain `.md`/`.txt` files).
- Target output: One valid UTF-8 `.json` file named `lightnotes_import.json` matching the exact `lightnotes-backup` v1 schema below.
- Preserve all original note titles, body text, checklists, and timestamps without dropping content.

========================================================================
2. EXACT LIGHTNOTES BACKUP / IMPORT SCHEMA (VERIFIED)
========================================================================
Top-level JSON object:
{
  "format": "lightnotes-backup",
  "version": 1,
  "exportedAt": "2026-12-02T12:00:00Z",
  "folders": [
    {
      "id": "330e8400-e29b-41d4-a716-446655440011",
      "name": "Engineering",
      "color": "#FFB200",
      "createdAt": 1700000000000
    }
  ],
  "notes": [
    {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "title": "Architecture Overview",
      "content": "# Architecture Overview\n\n- [x] Finalize design\n- [ ] Write tests",
      "createdAt": 1700000000000,
      "updatedAt": 1700005000000,
      "folder": "Engineering",
      "pinned": true,
      "favorite": false,
      "archived": false,
      "deleted": false
    }
  ]
}

Field Reference:
- Top-level:
  - `format` (string, required): Always `"lightnotes-backup"`.
  - `version` (integer, required): Always `1`.
  - `exportedAt` (string, optional): Current UTC ISO-8601 timestamp (`yyyy-MM-dd'T'HH:mm:ss'Z'`).
  - `folders` (array, optional): Array of folder objects.
  - `notes` (array, required): Array of note objects.

- `folders[]` item:
  - `id` (string, optional): Unique UUID v4 string.
  - `name` (string, required): Display name of the folder.
  - `color` (string, optional): Hex color string; default `"#FFB200"`.
  - `createdAt` (integer, optional): Creation timestamp in **epoch milliseconds** (13-digit UTC integer).

- `notes[]` item:
  - `id` (string, optional): Unique UUID v4 string (alias: `uuid`; auto-generated if omitted).
  - `title` (string, required): Note title (`""` if untitled; never null).
  - `content` (string, required): Full note body in standard Markdown with `\n` line breaks (never null).
  - `createdAt` (integer, required): Creation timestamp in **epoch milliseconds** (13-digit UTC integer).
  - `updatedAt` (integer, required): Last modified timestamp in **epoch milliseconds** (13-digit UTC integer).
  - `folder` (string, optional): Exact single-level folder `name` (e.g. `"Engineering"`), or `""` for root/unfiled notes.
  - `pinned` (boolean, optional): `true` if pinned, else `false` (alias: `isPinned`).
  - `favorite` (boolean, optional): `true` if starred/favorited, else `false` (alias: `isFavorite`).
  - `archived` (boolean, optional): `true` if archived, else `false` (alias: `isArchived`).
  - `deleted` (boolean, optional): `true` if in Trash, else `false` (alias: `isDeleted`).

========================================================================
3. STRICT CONVERSION RULES
========================================================================
1. **Flat Single-Level Folder Structure (NO Nested Subfolders):**
   - Notes live at root (`"folder": ""`) or inside one single-level folder (`"folder": "<Folder Name>"`).
   - Flatten any nested paths (e.g., `Work/Projects/Q4` -> `"Work - Projects - Q4"` or leaf folder name) and ensure every non-empty `note.folder` has a matching entry in `folders[]`.
2. **Timestamps in Milliseconds:**
   - Convert ISO-8601 strings or 10-digit Unix seconds to 13-digit **epoch milliseconds**. If `updatedAt` is missing, set it equal to `createdAt`.
3. **Preserve Formatting & Checklists:**
   - Convert HTML, rich-text, or proprietary checklists into clean Markdown (`# Heading`, `**bold**`, `*italic*`, `- [ ] ` unchecked, `- [x] ` checked, `---` horizontal divider, fenced ``` code blocks).
   - Preserve original titles; if untitled, derive a title from the first Markdown heading or filename (without extension).
4. **Attachments & Unsupported Blocks:**
   - Binary attachments (images/PDFs/audio/drawings) cannot be embedded in JSON. Keep their captions or filenames inline as plain Markdown text (e.g., `[Attachment: diagram.png]`) so no context is lost.
5. **Output & Next Steps:**
   - Output valid UTF-8 JSON only (no trailing commas, no comments).
   - After outputting `lightnotes_import.json`, summarize the total notes/folders converted and give these import instructions:
     1. Copy `lightnotes_import.json` to your Android phone.
     2. Open **LightNotes** → **Settings** (gear icon) → **Backup & Restore**.
     3. Tap **Restore JSON Backup** and select `lightnotes_import.json`.
```

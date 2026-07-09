# Petika — Design Document

**Petika — Own Your Digital Life.**

*This document describes what Petika actually is, as built: every section, where it stores data, in what format, and exactly what happens when the user touches anything. Companion docs: [CodeCoverage.md](CodeCoverage.md) (code walkthrough) and [TestCaseOverview.md](TestCaseOverview.md) (test catalogue).*

---

# 1. What is Petika?

Petika is a **private, offline-first Android app** that keeps every important part of your personal life in **one folder on your phone** — the **Vault** — as plain, human-readable files.

It replaces the scatter of a todo app + finance app + notes app + gallery folders + voice recorder + document folders with one app writing to one folder tree that you own, can browse with any file manager, back up as a single zip, and read without Petika installed.

**Hard guarantees (by construction, not policy):**
- **No internet** — the app does not declare the INTERNET permission; the OS blocks all network access.
- **No account, no login, no analytics, no ads, no cloud.**
- **Files are the database** — everything is JSON and standard media formats in the Vault. Uninstall Petika and your data is still there, readable.
- **One deliberate exception**: the Secure section is encrypted and unrecoverable without your password — that is its job (a user-written hint on the lock screen guards against forgetting it).

**Identity**: package `com.petika.app` · Version 1.0 · Developer: Srikanth Srimalla · Kotlin + Jetpack Compose (Material 3) · minSdk 26 (Android 8.0) · targetSdk 35.

---

# 2. The Vault — where everything lives

**Storage rule.** Two homes, on purpose: the **Vault** holds your life *data* (portable, backed up, yours). **DataStore** holds this *device's preferences* — sidebar order, theme, language (platform-managed), notification switch, regional and auto-lock choices. Device preferences are deliberately **not** in backups: a restored zip on a new phone starts with default UI preferences. Secure key material for the fingerprint path lives in a **separate** DataStore file (`secure_keys`), never mixed with general prefs.

On first launch the user **must** pick a vault folder (mandatory gate screen, e.g. `Documents` or a new `Documents/Petika`). The app remembers it forever (survives updates; re-asks only if the folder becomes unreachable). On every launch the app silently ensures this structure exists:

```
Vault/
├── Documents/                 user's important files (identity, insurance…)
├── Photos/                    user's precious photos
├── Videos/                    user's important videos
├── Memories/                  memories.json + attachment media files
├── Voice/                     all voice recordings (.m4a)
├── Notes/                     one <slug>-<shortId>.md per note
├── Channels/                  <channelId>/meta.json + numbered chunk files (if the feature is used)
├── Expenses/                  expenses-2026-07.json  (one file per month)
├── Data/                      calendar.json · diary.json · health.json ·
│                              todo.json · links.json · reminders.json
├── Backups/                   petika-backup-v<code>-<date>_<time>.zip (+ backup-manifest.json inside)
├── vault-index.json           machine-readable catalog of the vault
└── secure.txt                 encrypted secure notes (Base64 of AES-GCM)
```

Rules:
- These nine folders are **internal**: auto-created if missing, cannot be renamed/deleted from the Vault UI (long-press shows a "System folder" notice). Users can add/delete their **own** folders freely.
- **All JSON in predictable places** — point any analysis tool (a spreadsheet, a script) at `Data/` + `Expenses/` and it has your entire life-tracking dataset (read-only: let it read your files, not rewrite them).
- All JSON is written pretty-printed (2-space indent), UTF-8, with a `"version"` field on object-wrapped files for future migrations.
- Every save **immediately** rewrites the whole file, **crash-safely**: content is written to a `.tmp` sidecar (flushed + fsync'd) and then renamed over the target, so a crash leaves either the old file or the new one — never a half-written file. There are no unsaved caches; the file is always the truth. See §5 *Failure semantics*.
- **Vault contract**: the vault is Petika-owned. You may read/copy any file with any app, but editing, renaming, or deleting Petika's files outside the app is unsupported (stated in About and Documents onboarding).

**App-private storage (DataStore)** holds this device's preferences, never in the vault: the vault folder pointer, the theme mode (system/light/dark), the sidebar order, the notifications master switch, Secure auto-lock, regional prefs (first day of week, time format, currency code), backup-nudge prefs, and the "Documents intro seen" flag — all in the `settings` file; the Secure section's key material lives in a separate `secure_keys` DataStore file.

---

# 3. App entry flow

1. **Cold start** → theme loads (saved mode: system / light / dark, no flash). The notification permission is requested **in context** — the first time you turn a reminder/suite on — not blindly at launch; if it's denied, the Reminders screen shows a persistent "notifications are off" banner with a settings link.
2. **Vault gate**: if no vault is set or the folder is unreachable → full-screen "Welcome to Petika / Own Your Digital Life" with a single *Choose vault folder* button (system folder picker; persistent permission taken). The app is unusable until chosen. Never shown again otherwise.
3. **Bootstrap**: internal folders created if missing; legacy layouts migrated (idempotent, never overwrites).
4. **Home** appears. Navigation is a **left drawer** (☰): Home · Memories · Calendar · Reminders · TODO · Expenses · Links · Notes · Health · Diary · Vault · Secure · Zip data · **Settings** · About. Home is pinned first; Settings and About are pinned last; everything between is **reorderable** (Settings → Reorder sections). The old drawer-footer dark switch is gone — theme now lives in Settings → Appearance. The drawer footer keeps the **Current size** readout.

---

# 4. Section specs

Format of each spec: **Purpose · Storage · Screen · Behaviors (action → result) · Rules/edge cases.**

---

## 4.1 Home — the life dashboard

**Purpose**: one glance = your day. Modules are secondary; the day is primary.

**Storage**: none of its own — it aggregates Calendar, Reminders, Expenses, TODO, Memories, and writes through their repos.

**Screen (top→bottom)**: brand hero (greeting by time of day, "Petika", tagline, today's date, logo) → *Today* card (today's calendar notes) → two stat cards (*Next reminder* countdown · *This month* ₹ total) → *Tasks* card (up to 3 open todos with checkboxes, "+N more") → *Recent memories* card (latest 3) → *Quick capture* grid (Expense · TODO · Diary · Voice · Memory · Docs).

**Behaviors**:

| User action | What happens |
|---|---|
| Opens Home | Loads calendar/reminders/todo/memories/current-month expenses from their JSON files; a 30-second ticker keeps the countdown fresh. |
| Taps ✓ on a task | That todo is marked done in `Data/todo.json` instantly; it leaves the card. |
| Taps Tasks / Recent memories card | Navigates to the TODO / Memories section. |
| Quick **Expense** | Dialog (amount ₹, note, day pre-filled today) → *Add* appends to `Expenses/expenses-YYYY-MM.json`; the "This month" card updates immediately. |
| Quick **TODO** | Dialog (task text) → *Add* appends to `Data/todo.json`. |
| Quick **Diary** | Dialog (text) → *Add* **appends** to today's entry in `Data/diary.json` (newline-joined), never overwrites. |
| Quick **Voice** | Full recorder dialog (see 4.8) → *Save* stores the .m4a in `Voice/` and creates a "Voice capture" note as its own `.md` in `Notes/`. |
| Quick **Memory** / **Docs** | Navigates to Memories / Vault. |

**Rules**: "Next reminder" is the soonest of all three reminder types; stale/disabled timers are ignored. All quick-capture tiles are disabled until the vault exists.

---

## 4.2 Memories ❤️ — life events timeline

**Purpose**: capture life events (vacations, birthdays, milestones) as rich timeline entries with photos, videos, voice, files, and text notes.

**Storage**: `Vault/Memories/` — index in `memories.json`; every file-attachment is **copied** into this folder, named `<first-8-of-memory-id>-<original name>`. Text-note attachments live inline in the JSON.

```json
{ "memories": [ {
    "id": "…", "title": "Goa trip", "description": "Best trip of the year",
    "date": "2026-07-05", "tags": ["vacation", "beach"],
    "attachments": [
      { "type": "photo", "name": "beach.jpg",  "file": "a1b2c3d4-beach.jpg" },
      { "type": "voice", "name": "Morning thoughts", "file": "a1b2c3d4-voice.m4a" },
      { "type": "note",  "name": "Journal", "text": "Day 1: arrived late…" } ] } ] }
```
Attachment types: `photo · video · voice · file · note` (unknown types degrade to `file`).

**Screen**: header → **horizontal calendar** (« year ‹ month › year », scrollable day chips 1–31, dot under days that have memories) → quick filters (*Recent · Today · This Month · This Year · All*) → search bar + sort menu (Newest/Oldest/Alphabetical) → type filter chips (Photos/Videos/Voice/Notes) → **timeline** of elevated cards (date badge, title, description, #tags, per-type attachment counts) → **FAB ＋**.

**Behaviors**:

| User action | What happens |
|---|---|
| Taps a day chip | Timeline filters to exactly that date (tap again to clear). Dots show which days have memories. |
| ‹ › / « » | Move calendar one month / one year. |
| Quick filter chip | Recent = latest 10; Today/Month/Year = date-bounded; All = everything. |
| Types in search | Live filter across title, description, tags, and date text. |
| Sort icon | Menu: newest first (default) / oldest first / alphabetical. |
| Type chip | Only memories containing that attachment type (toggle off to clear). |
| **FAB ＋** | Bottom sheet: *Write Note · Add Photos · Add Video · Record Voice · Import Files · Cancel* — each opens the editor with that capture already started (photo/video/file pickers, recorder, or note dialog). |
| Taps a memory card | Opens the editor with that memory. |

**Editor behaviors**: title/description/tags fields; date row opens a Material date picker (defaults to today); five ＋chips add more attachments any time. Per attachment row: tap = open (system viewer for media/files; inline ▶ player for voice; dialog for text notes), ✏ = rename (display name only), 🗑 = delete (removes the file too). *Save memory* writes `memories.json`. **Back without saving** = discard: any files already copied for this session are deleted (no orphans). Deleting a memory deletes all its files then removes it from the JSON.

---

## 4.3 Calendar — year-agnostic day notes + yearly reminders

**Purpose**: birthdays, anniversaries, recurring events. A note belongs to a **day of the year**, not a specific year — saved once, it shows every year.

**Storage**: `Data/calendar.json`, keys are `"MM-dd"`:

```json
{ "07-12": [
    { "title": "Amma bday", "summary": "Get cake", "reminder": "09:00" },
    { "title": "Anniversary", "summary": "" } ] }
```

**Screen**: month header with ‹ › → Sun-first day-of-week row → month grid (today = filled pill; days with notes = tinted cell showing first note's title + "+N") → hint text.

**Behaviors**:

| User action | What happens |
|---|---|
| ‹ › | Previous/next display month (notes follow MM-dd, so July notes appear in July of any year). |
| Taps a day | **Day dialog**: list of all that day's notes (title, ⏰ time if set, summary) with 🗑 per note, *＋ Add note*, *Close*. |
| ＋ Add note / taps a note | **Note editor dialog**: Title (≤30 chars, live counter — shown in the grid), Summary (≤500), and *Add reminder* → time picker (optional, clearable). |
| Save | Writes the day's list to `calendar.json` **and re-arms the calendar alarm chain** so the soonest upcoming reminder (scanning 366 days ahead) is scheduled. |
| 🗑 a note | Removes it (day key disappears when empty) and re-arms the chain. |

**Rules**: a reminder rings **yearly** at its time on that MM-dd; 29-Feb reminders ring on real leap years. Reminder notifications show the note's title + summary.

---

## 4.4 Reminders — suites + interval timer

**Purpose**: solve "my clock app can't hold sets of reminders." A **suite** is a named collection of daily times (e.g. "Sunday routine" = 7 times) toggled with one switch; plus a one-tap **every-X-minutes** repeater.

**Storage**: `Data/reminders.json`:

```json
{ "suites": [ { "id": "…", "name": "Sunday routine",
                "reminders": [ { "time": "08:00", "label": "Water plants" } ] } ],
  "activeSuiteIds": ["…"],
  "interval": { "enabled": true, "minutes": 30, "nextAt": 1783341000000 } }
```

**Screen**: exact-alarm permission banner (only if not granted) → *Every X minutes* card (minutes field + Start/Stop, "Running…" status) → *Reminder suites* header + *＋ New suite* → suite cards (icon, name, next-fire preview or count, ON/OFF switch).

**Behaviors**:

| User action | What happens |
|---|---|
| Start (interval) | Persists `enabled/minutes/nextAt` and arms an exact alarm for now+X. Each firing notifies and self-arms the next (chained), updating `nextAt`. Stop cancels + persists off. |
| Suite switch ON | Adds to `activeSuiteIds`, arms one exact alarm for the suite's next upcoming time **today** (or earliest time tomorrow). Each firing notifies with that reminder's label and arms the next occurrence. OFF cancels. |
| ＋ New suite | Name dialog → opens the suite editor. |
| Taps a suite card | **Suite editor**: rename (✏), Active switch, time-sorted reminder rows with 🗑, *Add reminder* (clock dial + "what is it about?" label), *Delete this suite* (confirm). Edits to an active suite instantly re-arm its alarm. |
| Banner "Open settings" | Jumps to the system *Alarms & reminders* toggle (Android 12+); without it, alarms fall back to inexact timing. |

**Rules**: active suites repeat **daily until switched off**. After reboot, a receiver reads this JSON and re-arms everything. All notifications use the single "Reminders" channel — the app sends nothing else, ever.

---

## 4.5 TODO — quick task list

**Storage**: `Data/todo.json` → `{"items":[{"id":"…","text":"Buy milk","done":false}]}`

**Screen**: title → *New task* field + ＋ → task cards (checkbox · text · 🗑), open tasks first, done ones struck-through below.

**Behaviors**: ＋ appends a task · checkbox toggles `done` · tap text → edit dialog · 🗑 deletes. Every touch writes the file immediately. Also reachable from Home (quick-add + tap-to-complete card).

---

## 4.6 Expenses — monthly money tracker

**Purpose**: two-tap expense capture, with each month a **self-contained JSON file** ready for analysis in any tool.

**Storage**: `Vault/Expenses/expenses-YYYY-MM.json` (one per month, entries day-sorted):

```json
{ "month": "2026-07",
  "expenses": [ { "id": "…", "day": 7, "amount": 249.5, "note": "Groceries" } ] }
```

**Screen**: month header ‹ › → scrollable **month chips** Jan–Dec of the shown year (future months disabled) → *Total spent* card → *＋ Add expense* → expense rows (day badge · ₹amount · note · 🗑).

**Behaviors**: chip/arrow → loads that month's file (empty months show "No expenses recorded") · ＋ → dialog (₹ amount with decimal keyboard, note, day-of-month pre-filled today) → appends + total updates · 🗑 removes. Home's quick-Expense writes to the current month and updates its stat card.

---

## 4.7 Links — reels & web links, searchable

**Purpose**: never lose an Instagram reel or article again — save with title + tags, find by search.

**Storage**: `Data/links.json` → `{"links":[{"id":"…","title":"Paneer recipe","url":"https://…","tags":["recipe","dinner"]}]}`

**Screen**: search bar + ＋ → link cards (🔗 badge · title · #tags · url · ✏ · 🗑).

**Behaviors**: search matches title/url/tags live · ＋ or ✏ → dialog (Link, Title, comma-separated Tags) · tap card → opens the link in its app (Instagram/browser) · 🗑 deletes. **Share-in**: choosing *Share → Petika* in any app opens Petika directly on Links with the Add dialog pre-filled with the shared URL (cancel = nothing saved).

---

## 4.8 Notes — colored notes + voice

**Purpose**: basic Keep-style notes: title, body, background color — plus an optional **voice note** per note. All searchable.

**Storage (schema 2)**: **one Markdown file per note** — `Notes/<slug>-<shortId>.md` — so editing a note rewrites only that small file, never the others (the section scales without O(all-notes) writes). Voice audio stays in `Vault/Voice/*.m4a`. Each file is a JSON-frontmatter block (a JSON object is also valid YAML, so Obsidian/markdown tools read it) followed by the verbatim body:

```
---
{"version":1,"id":"550e8400-…","title":"Shopping","color":"#C8E6C9","updated":"2026-07-07"}
---
Milk
Eggs
```

- `slug` = lowercased/hyphenated ASCII title (≤40 chars, "note" when unslugifiable); `shortId` = first 8 of the UUID. The **id is identity**; the slug is cosmetic and the file is renamed on a title change (kept as-is if rename fails).
- `title` lives in the frontmatter so it round-trips losslessly. `voiceFile`/`voiceName` appear only when a voice note is attached.
- **Malformed/absent frontmatter** on load → the whole file is treated as the body with a fresh id (repaired on next save only — never a mass rewrite).
- **Size**: hard cap **10 MB/note** (`NOTE_MAX_BYTES`, save refused above it); a soft **"very long note"** warning at 1 MB (`NOTE_WARN_BYTES`).
- **Migration** (schema 1→2, `VaultMigrations`): each note in the old `Notes/notes.json` is written as its `.md` (idempotent skip-if-exists, resumable); after all succeed, `notes.json` is renamed to `notes.json.migrated` (kept as a rollback artifact).

**Screen**: search bar + ＋ → color-tinted note cards (title, 3-line preview, updated date). **Editor** (full screen, tinted): back/🗑 header → 6-color palette row → Title → Body → voice row → Save.

**Voice recorder (shared component, also used by Memories & Home)**: mic permission → **Record → Pause/Resume → Stop → preview ▶ → Save/Discard**, with a live mm:ss timer. Records offline as AAC/.m4a.

**Behaviors**: ＋ → editor · color circle → retint · *Record voice note* → recorder; after save the row shows ▶ play/stop, name, ✏ rename, 🗑 delete (removes the audio file) · Save persists (updated = today) · deleting a note also deletes its voice file. Search matches title + body.

---

## 4.9 Health — weight, steps, exercise

**Storage**: `Data/health.json`, one optional-field entry per day:
`{"2026-07-07": {"weightKg": 72.5, "steps": 8250, "exercise": "30 min walk"}}` (absent fields omitted).

**Screen**: *Today* card (Weight kg · Steps · Exercise fields, pre-filled if already saved, *Save today*) → weight-delta line ("71.5 kg, −1.5 since previous entry") → *History* list, newest first.

**Behaviors**: Save today upserts today's entry (all fields optional; all empty = day removed). Each day holds one entry — saving again edits it.

---

## 4.10 Diary — one entry per day

**Storage**: `Data/diary.json` → `{"2026-07-07": "Morning walk\nEvening: met friends"}`

**Screen**: *Today* card (multiline field, pre-filled, **Save** → "Saved ✓" toast) → search bar → all past entries in one scrollable feed **grouped under month headers** ("July 2026", "June 2026"…), newest first.

**Behaviors**: Save writes today (blank = removes the day) · tap any past entry → dialog to read/edit/delete it · search filters every entry by text or date fragment · Home quick-Diary appends to today with a newline.

---

## 4.11 Vault — files & folders

**Purpose**: the file-manager face of Petika — important documents, photos, videos, in described folders.

**Storage**: the vault folders themselves, plus `vault-index.json` at the root — auto-maintained after every change:

```json
{ "folders": [ { "name": "Documents",
                 "description": "Identity documents, insurance, warranties, certificates",
                 "files": ["passport-scan.pdf"] } ],
  "rootFiles": ["vault-index.json", "secure.txt"] }
```

**Screen**: folder cards (type icon 📄🖼🎥, name, description, "N files") — internal folders first-class, `Memories` hidden (owned by that section) → *＋ New folder* FAB. Inside a folder: back header → *Add files* + *New note* → file rows (name, size).

**Behaviors**:

| User action | What happens |
|---|---|
| Opens **Documents** the first time | One-time onboarding: "Keep your important documents safe… Nothing is uploaded… Only you have access." → *Continue* (never shown again) / *Not now*. |
| Taps a folder | Opens its file list. |
| Long-press folder | User folder → Rename/Delete menu. **Internal folder → "System folder" notice** (can't rename/delete; recreated if removed externally). |
| ＋ New folder | Dialog: name + **mandatory description** → created + indexed. |
| Add files | System multi-picker → files are **copied** into the folder (originals untouched) → index synced. |
| Taps a file | Opens in the phone's default app (PDF viewer, gallery…). |
| Long-press file | Rename / Delete (confirmed) → index synced. |
| New note | Title + text → saved as a plain `.txt` in the folder. |

---

## 4.12 Secure 🔒 — encrypted notes

**Purpose**: passwords, account numbers, secrets — encrypted at rest. **Honest threat model**: this protects against casual browsing (a file manager sees only ciphertext) and, with a strong password, against an offline attack on a stolen phone image (AES-256-GCM + 600k-iteration PBKDF2-HMAC-SHA256). It is *not* proof against a determined forensic attacker if you choose a weak/short password — the password is the whole defense on the password path. Enabling fingerprint adds a hardware-backed (Android Keystore) key. While the Secure screen is open the window is `FLAG_SECURE` (no screenshots, no recents thumbnail), and the notes re-lock on backgrounding (`ON_STOP`) and on leaving the tab.

**Storage**: `secure.txt` at the vault root — a **self-contained** JSON envelope (v2): `{version, salt, wrappedKey, hint, data}`. A random data key encrypts the notes (AES-256-GCM); that key travels *inside the file*, wrapped by a PBKDF2 key derived from your password. The plaintext `hint` (max 3000 chars) is readable on the lock screen. Because the file is self-contained, it is **portable and included in backups**: restore it on any phone and the password alone unlocks it. Only the optional fingerprint fast-path keeps a device-bound key copy in app-private storage.

**Behaviors**:

| User action | What happens |
|---|---|
| First open | Setup: choose a **password of any length**, enter twice, plus an optional **password hint** (≤3000 chars). Warning shown: *forgotten password = unrecoverable* — hence the hint. |
| Later opens | Lock screen: password field, *Show password hint* button, and — if enabled — the **fingerprint prompt opens automatically**. Wrong entry → "Wrong password" (a cryptographic authentication failure, not a stored comparison). **Every 3rd unlock the fingerprint is paused and the password is required**, so it is never forgotten. |
| Unlocked | Free-text editor → *Save* re-encrypts and writes; *Lock* re-locks. **Leaving the tab or restarting auto-locks.** |
| Fingerprint switch | On: the key is additionally wrapped by an Android-Keystore key; next unlocks use `BiometricPrompt` without a password (except every 3rd). Off: fingerprint path removed. The unlocked editor also has *Add/Edit password hint*. |

---

## 4.13 Zip data — backup & phone migration

**Purpose**: one tap → one zip of your whole life, saved where **you** decide to copy it.

**Storage**: `Backups/petika-backup-v<versionCode>-YYYY-MM-DD_HH-mm.zip` (with a `backup-manifest.json` at the zip root carrying app versionCode/versionName/created/schema) — contains every vault file/folder **except** `Backups/` itself and the `.tmp`/`.corrupt` sidecars. `secure.txt` is **included** (it stays encrypted; only your Secure password opens it — stated in the confirm dialog). An optional "exclude photos & videos" mode produces a small JSON + Documents backup.

**Behaviors**:

| User action | What happens |
|---|---|
| Create backup zip | Confirm dialog shows **last backup date**, **estimated size**, the include-media choice, and that secure.txt travels encrypted → *Zip now*. |
| Zipping | Writes pause (point-in-time snapshot). Guards, in order: not already running → **no second zip in the same minute** → **free disk ≥ estimated size + 10 MB** (the estimate ≈ raw size, since media barely compresses). Progress bar while streaming. |
| Success | Green card with the **full path** + *Copy path* + hint to email it / copy to a new phone. "All backups" list (date, size) below; renamed zips still list (undated). |
| Restore from a backup zip | Only offered when the vault is **empty** (else a card explains why it's disabled). Picks a zip → extracts into the vault (path-traversal-guarded) → re-runs bootstrap + reloads all repos → confirmation with file count. |
| Failure | Clear error card (space, duplicate-minute, empty zip, etc.). |

**Migration recipe** (also in About): install Petika on the new phone → pick a fresh vault folder → **Restore from a backup zip** on the Zip data screen → everything appears, **including Secure notes** (unlock with the same password). (The older "unzip with a file manager" path still works but the in-app restore is the supported route.)

---

## 4.14 Settings — device preferences

A grouped screen (pinned second-to-last). Each setting stores to DataStore (see the storage rule in §2), never to the vault:

| Group | Setting | Key | Default | Notes |
|---|---|---|---|---|
| Appearance | Theme | `theme_mode` | `system` | tri-state system/light/dark; read synchronously at cold start (no flash); replaced the old drawer switch |
| Language | App language | *(platform)* | System default | English · Telugu · Kannada · Sanskrit · Hindi via `setApplicationLocales` (recreates activities; `locales_config.xml`) |
| Notifications | Master switch | `notifications_enabled` | on | off → `ReminderControl.cancelAll`; on → `reArmAll`; suite/interval controls disabled while off; effective-state subtitle when the OS blocks it |
| Security | Auto-lock | `auto_lock` | Immediately | Immediately / after 1 min; Secure honors it on `ON_STOP`/`ON_START`. Fingerprint + change-password stay in Secure (they need the unlocked key) |
| Vault | Location / Change folder | — | — | shows resolved path; change = confirm → picker → release old grant, take new, `resetAll` + `ReArmAll` (B-5) |
| Backup | Nudge / Last backup | `backup_nudge`, `last_backup_nudge_at` | Monthly | launch-time check, at most one notice per week when >30d stale ([BackupNudgeLogic]) |
| Regional | First day / Time format / Currency | `first_day_of_week`, `time_format`, `currency_code` | System / System / INR | first-day drives the Calendar grid; currency is a **picker of the top-20 currencies** (ISO code + symbol, ₹/INR first & default). **Display-only** — the chosen symbol is shown on the Expenses total/history and Home month card; expense JSON always stores raw numbers, and mixing currencies within a vault is not supported (`Currencies.symbolFor(code)`). |
| Layout | Reorder sections | `section_order` | default order | drag-free up/down (a11y custom actions); Home pinned first, Settings+About last; `resolveOrder` re-pins and re-inserts new sections at their default slot |

The section order and the two DataStore file names (`settings`, `secure_keys`) plus `section_order` are **frozen contract constants** (pinned by `SettingsStoreContractTest`).

## 4.15 About — identity, philosophy, map

Static reference: logo, **Petika · Own Your Digital Life · Version 1.0 · Developer: Srikanth Srimalla** → **Core philosophy** (the 10 principles + the promise "One Vault. One backup. Complete ownership.") → **Where your data lives** (actual vault path + Backups path, and the point-any-tool-at-Data tip) → a card per section explaining its use → **Updates** (v1.0 notes incl. the migration recipe).

---

# 5. Cross-cutting behavior

**Notifications**: exactly one channel ("Reminders"); notifications posted are suite / interval / calendar-note reminders, plus (at most weekly) the optional backup nudge. A single master switch (Settings) gates all of them — off cancels every armed alarm; on re-arms from JSON via the shared `ReminderControl`. Permissions used: notifications, exact alarms, boot (to re-arm alarms), vibrate, microphone (recording). **No INTERNET** (the only outbound intent is the optional "Update on Play Store" from the restore gate — an implicit intent, not a network call).

**Language**: five locales (English default · Telugu · Kannada · Sanskrit · Hindi) via platform per-app locales (`AppCompatDelegate.setApplicationLocales`); switching recreates activities. App-seeded strings already written into vault data (folder descriptions, "Voice capture" titles) are user data and are not retranslated on a language change.

**Alarm engine**: every reminder is a chained exact alarm (`setExactAndAllowWhileIdle`) — each firing schedules the next from the JSON, so chains survive Doze, process death, and (via the boot receiver) phone restarts. The receiver uses `goAsync()` so its SAF reads don't blow the broadcast budget. Without the exact-alarm permission the app falls back to inexact alarms and marks each active reminder card "≈ approximate timing".

**Diagnostics**: no network means no crash reporting — instead a global uncaught-exception handler writes the last crash to app-private `crash.log`, viewable/copyable/clearable in About. Orphaned files are GC'd at startup (unreferenced `Memories/` attachments older than 24h; stale voice recordings in the app cache).

**Restart semantics (uniform rule)**: nothing persists until Save/Add/✓. Killing the app mid-typing loses only that draft — and the JSON on disk is never half-written, because writes are crash-safe (temp-file + rename), not raw truncating writes. Pinned by 257 unit tests.

**Failure semantics** (what happens when things go wrong):

| Failure | Behavior | Guarantee |
|---|---|---|
| **Crash / power loss mid-write** | Content is written to `<name>.tmp` (fsync'd), then renamed over the target. A crash before the rename leaves the *old* file intact; a crash between deleting the old file and renaming leaves the `.tmp`, which the next load promotes. | The previous version is never lost to a half-write (P0-1). |
| **Unparseable file on load** | The bytes are moved aside to `<name>.corrupt-<timestamp>` and the section starts empty; a dismissible banner tells the user. The corrupt file is **never** silently overwritten by the next save. | A one-off corruption is recoverable by hand, not cemented (P0-2). |
| **Interrupted legacy migration** | Files are copied to a `.migrating-*` temp and renamed to the final name only on success, then the source is deleted. An interrupted copy leaves only a temp (cleaned next run), never a partial file blocking re-migration. | Migration is all-or-nothing per file (P0-4). |
| **Concurrent writers** (quick-capture vs. open screen, receiver vs. UI) | Every file path has its own `Mutex`; a backup holds a global write gate for its duration. | No interleaved read-modify-write loses a mutation; a backup zip is a single point in time (P0-3, P0-6). |
| **Backup / restore** | Backups stream with writes paused and skip the `.tmp`/`.corrupt` sidecars. Restore extracts a zip **into an empty vault only** (blocked otherwise), then re-runs bootstrap + reloads all repos. | The zip parses and matches one instant; restore can't silently merge onto existing data (P0-6, P1-1). |

**Theming**: hand-tuned emerald-teal Material 3 (light + dark), rounded 10–32 dp shapes. The theme is a tri-state (system / light / dark) chosen in Settings → Appearance (`theme_mode`), read synchronously at cold start; there is no drawer dark switch.

**What Petika deliberately is NOT**: no cloud/sync, no account, no in-app camera (imports only, for now), no cross-module activity feed yet, no data collection of any kind.

---

# 5b. Channels — chunked chat storage (storage layer)

Channels (per-topic self-chat streams) use an **append-friendly chunked** store so a channel can grow to millions of messages without ever rewriting its history. Each channel is a folder `Channels/<id>/`:

- **`meta.json`** — channel metadata + the **ordered chunk list** (`chunks[{file,firstTs,lastTs,count}]`) + `nextChunkNumber`. The list order **is** the sequence — never derived from filename sorting. Chunk numbers are monotonic and **never reused**, even after deletion (no renumbering, no compaction).
- **`NNNN.json`** chunk files hold the messages. A new message appends to the **newest** chunk unless that would push its serialized size over **1 MB** (`CHUNK_LIMIT_BYTES`, measured in UTF-8 bytes), in which case a fresh chunk starts. A single message larger than 1 MB gets a chunk to itself (the one allowed over-limit case). **Only the newest chunk is ever rewritten on send**, so cost per message is bounded forever.
- **Write ordering**: chunk file FIRST, `meta.json` SECOND (both atomic). A crash between them can only orphan a chunk file — deleted by the **startup reconcile** — never leave meta pointing at a missing file.
- **Edit/delete**: binary-search the owning chunk by `ts` over `chunks[].firstTs/lastTs`, rewrite only that chunk. Emptying a chunk deletes its file then drops its meta entry (numbering untouched; middle-chunk deletion supported).
- **Lazy read**: open loads only the newest chunk; scrolling up loads the previous chunk and prepends it (state held by the pure `ChannelPagerState`). Search scans chunks newest→oldest, releasing each after scanning.
- **Read more**: a message whose text exceeds 1 MB (`RENDER_INCREMENT_BYTES`) renders one increment at a time with a "Read more" link; cut points snap to grapheme boundaries (`BreakIterator`) so a surrogate pair or combining sequence is never split. Storage keeps the message whole. Per-message hard cap **10 MB**.

Placement logic (chunk boundary, chunk lookup, reconcile, split-for-migration) lives in the pure `ChannelCodec` and is unit-tested; SAF I/O + per-channel serialization live in `ChannelsRepo`. (The channel UI wiring ships separately per the Channels PRD; this is the storage foundation.)

# 6. One-page storage cheat sheet

| Section | Folder | File(s) | Format |
|---|---|---|---|
| Calendar | `Data/` | `calendar.json` | `"MM-dd"` → list of {title, summary, reminder?} |
| Reminders | `Data/` | `reminders.json` | suites + activeSuiteIds + interval{enabled,minutes,nextAt} |
| TODO | `Data/` | `todo.json` | items[{id,text,done}] |
| Links | `Data/` | `links.json` | links[{id,title,url,tags[]}] |
| Health | `Data/` | `health.json` | `"yyyy-MM-dd"` → {weightKg?,steps?,exercise?} |
| Diary | `Data/` | `diary.json` | `"yyyy-MM-dd"` → text |
| Expenses | `Expenses/` | `expenses-YYYY-MM.json` | {month, expenses[{id,day,amount,note}]} |
| Notes | `Notes/` | `<slug>-<shortId>.md` (one per note) | JSON frontmatter {version,id,title,color,updated,voiceFile?,voiceName?} + verbatim body; 10 MB cap |
| Channels | `Channels/<id>/` | `meta.json` + `NNNN.json` chunks | append-friendly chunked chat; ≤1 MB chunks, monotonic never-reused numbers |
| Voice audio | `Voice/` | `*.m4a` | AAC audio |
| Memories | `Memories/` | `memories.json` + media | memories[{id,title,description,date,tags[],attachments[]}] |
| Vault files | `Documents/ Photos/ Videos/` + user folders | originals | as imported (PDF/JPG/MP4/…) |
| Vault catalog | root | `vault-index.json` | folders[{name,description,files[]}] + rootFiles[] |
| Secure | root | `secure.txt` | self-contained JSON: {version, salt, wrappedKey, hint, data(AES-256-GCM)} — **included in backups, still encrypted** |
| Backups | `Backups/` | `petika-backup-v<code>-<date>.zip` | zip of everything above + a `backup-manifest.json` (secure.txt included, encrypted); in-app restore is version-gated |

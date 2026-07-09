# Petika — Code Walkthrough

*A detailed tour of the codebase: what each layer does, how data flows, and why it is built this way. (For the test catalogue, see [TestCaseOverview.md](TestCaseOverview.md).)*

Package: `com.petika.app` · Kotlin + Jetpack Compose (Material 3) · minSdk 26 · targetSdk 35 · **no INTERNET permission** — the OS physically prevents any network call.

---

## 1. Architecture at a glance

```
┌─────────────────────  UI (Compose)  ─────────────────────┐
│ MainActivity (vault gate → reorderable drawer → 15 scr.) │
│ HomeScreen · MemoriesScreen · CalendarScreen ·           │
│ RemindersScreen · TodoScreen · ExpensesScreen ·          │
│ LinksScreen · NotesScreen · HealthScreen · DiaryScreen · │
│ VaultScreen · SecureScreen · ZipScreen · SettingsScreen ·│
│ AboutScreen                                              │
└──────────────┬───────────────────────────────────────────┘
               │ StateFlow (observe) / suspend calls (mutate)
┌──────────────▼───────────  data/  ───────────────────────┐
│ Repos: Calendar, Reminders, Todo, Expenses, Links,       │
│   Notes (.md), Health, Diary, Memories, Channels         │
│ VaultJson (SAF I/O) · VaultBootstrap · VaultMigrations + │
│   VaultSchema (registry) · VaultIndex · SettingsStore ·  │
│ Section · Currencies · SecureCrypto · BackupManager ·    │
│ ReminderControl · VaultGate · ShareInbox                 │
└──────────────┬───────────────────────────────────────────┘
               │ DocumentFile / ContentResolver (SAF)
┌──────────────▼──────────  the Vault  ────────────────────┐
│ Documents/ Photos/ Videos/ Memories/ Voice/ Notes/(.md)  │
│ Channels/ Expenses/ Data/ Backups/ · vault-index.json ·  │
│ vault-schema.json · secure.txt                           │
└──────────────────────────────────────────────────────────┘
```

Design rules that shape everything:
- **Files are the database.** Every module persists to plain JSON in a user-chosen, user-visible folder (the Vault). There is no SQL database.
- **Repos are singletons with a `StateFlow`.** UI collects the flow; mutations go through `suspend` functions that update the flow *and* rewrite the JSON file in one step.
- **Save is the only persistence point.** Editors keep drafts in Compose state; a process kill mid-edit loses only the draft, never corrupts a file.
- **Everything is offline.** No network permission, no analytics, no accounts.

---

## 2. Entry points

### `PetikaApp.kt`
The `Application` subclass. Two jobs at process start: (1) install a global uncaught-exception handler that writes the last crash to `CrashLog` (viewable in About, P3-2), then defers to the platform handler; (2) create the `"reminders"` notification channel (`IMPORTANCE_HIGH`), so notifications posted by broadcast receivers always have a valid channel — even when the app process is cold-started by an alarm.

### `MainActivity.kt`
`AppCompatActivity` (which is itself a `FragmentActivity`, so `BiometricPrompt` works) — required so per-app locales via `AppCompatDelegate.setApplicationLocales` work on every API level (the five-language picker).

`onCreate`:
1. Handles a share intent (`handleShareIntent`): if launched via `ACTION_SEND text/plain` (e.g. Instagram → Share → Petika), extracts the first URL with a regex and parks it in `ShareInbox.pendingUrl`; text with no URL is saved as a note instead of being dropped. (Notification permission is requested **contextually** — on first reminder/suite creation — not at cold start.)
2. Reads the **theme mode** (`system`/`light`/`dark`) **synchronously** (`runBlocking`) before `setContent` so the first frame is already themed (no wrong-mode flash).
3. `setContent { PetikaTheme(darkOverride = themeToOverride(mode)) { MainScreen() } }`.

`onNewIntent` re-handles shares because the activity is `launchMode="singleTask"`.

`MainScreen()` runs the **vault gate** before anything else:
- Collects `SettingsStore.vaultUri` (with a `"__loading__"` sentinel so nothing flashes while DataStore loads).
- Verifies the stored tree URI is still writable (`DocumentFile.canWrite`) on `Dispatchers.IO`.
- `VaultGate.needsSetup(uri, accessible)` decides: fresh install or unreachable folder → the full-screen `VaultGateScreen` blocks the app; otherwise `VaultBootstrap.ensure()` runs (creates/migrates the folder structure) and the drawer UI appears.

The drawer (`ModalNavigationDrawer`) lists **15 sections** in the user's chosen order (`Section.resolveOrder` over the persisted `section_order`; Home pinned first, Settings + About last); `selected` is a `rememberSaveable` **section id** switching the content composable. The drawer footer holds the **"Current size"** vault readout (total + per-folder + top-20 files). Theme lives in Settings → Appearance (`SettingsStore.setThemeMode`), not the drawer. A pending shared URL auto-navigates to the Links section. On vault change the bootstrap effect re-runs `VaultBootstrap.ensure`, `Repos.reloadAll`, orphan GC, and `ReminderControl.reArmAll`.

---

## 3. Storage foundation (`data/`)

### `AtomicJson.kt`
The crash-safe storage core (pure, unit-tested via an in-memory `FileArea`; the SAF-backed `FileArea` lives in `VaultJson`):
- `writeAtomic(area, name, content)` — writes to `name.tmp` (durably), then renames over `name`. A crash leaves the old file or the temp, never a half-write (P0-1).
- `readRecovering(area, name)` — promotes a leftover `name.tmp` when `name` is missing (a crash between delete-old and rename-temp); drops a stale temp when both exist.
- `loadOrQuarantine(area, name, empty, stamp, parse)` — parses; on failure moves the bytes to `name.corrupt-<stamp>` and returns `empty` (never overwrites an unparseable file, P0-2). Returns a `LoadResult` carrying whether it quarantined.
- `isSidecar(name)` — flags `.tmp`/`.corrupt-*` so listings and backups skip them.

### `QuarantineLog.kt`
A StateFlow of `QuarantineEvent`s. When `loadOrQuarantine` sets a file aside, `VaultJson.loadIn` records an event; `MainActivity`'s `QuarantineBanner` shows a dismissible notice so recovery is never silent.

### `VaultJson.kt`
The only place that touches the Storage Access Framework for JSON, and the single choke point that makes all access crash-safe and serialized:
- `vaultRoot()` resolves the persisted tree URI to a `DocumentFile`.
- `read`/`write(fileName)` — root-level files (now only `vault-index.json`).
- `subFolder(name)` — find-or-create a top-level folder.
- `readIn`/`writeIn(folder, fileName)` — folder-scoped files; all module JSON goes through these.
- `loadIn(folder, file, section, empty, parse)` — the quarantine-aware load repos call; falls back to the legacy vault-root location for pre-migration vaults.
- Writes go through `AtomicJson.writeAtomic` (temp-file + rename with fsync) — **not** a raw `"wt"` truncate, which is not crash-atomic.
- Per-file `Mutex` serializes each path's read-modify-write (P0-3); a `backupGate` `Mutex` lets a backup pause all writes for a point-in-time snapshot (P0-6).

### `Repos.kt`
`reloadAll(context)` reloads every StateFlow repo from the current vault — used after a vault switch (so the old vault's data never lingers, P2-14) and after an in-app restore (P1-1).

### `VaultBootstrap.kt`
Owns the philosophy folder layout. `INTERNAL_FOLDERS` maps the nine system folders (Documents, Photos, Videos, Memories, Voice, Notes, Expenses, Data, Backups) to their vault-index descriptions. `ensure(context)`:
1. Creates any missing internal folder (never asks the user).
2. Runs `VaultMigrations.runPending()` — an ordered, idempotent, resumable migration registry driven by a persisted `vault-schema.json` marker (`VaultSchema`). **Step 0→1** is `migrateLegacyLayout` (moves loose root JSONs into `Notes/`/`Expenses/`/`Data/`, merges legacy `VoiceNotes/` into `Voice/`, via copy-to-temp → fsync → rename-on-success → delete-source, so an interrupted copy never blocks re-migration, P0-4). **Step 1→2** splits the single `Notes/notes.json` into one `.md` per note (skip-if-exists, resumable), then renames `notes.json` → `notes.json.migrated` as a rollback artifact. Restore, normal update, and fresh install all flow through the same registry.
3. Seeds missing folder descriptions into the vault index.

`isInternal(name)` backs the Vault UI's rename/delete protection.

### `VaultIndex.kt`
Maintains `vault-index.json` — a machine-readable catalog of every folder (with its mandatory description) and file in the vault. `sync()` rescans and rewrites it after any vault mutation; `setDescription`/`renameFolder`/`seedMissingDescriptions` manage the description map that survives rescans.

### `SettingsStore.kt`
Jetpack DataStore wrapper for device preferences (never in backups): the vault URI, theme mode (system/light/dark), the sidebar order, the notifications master switch, Secure auto-lock, regional prefs (first day of week, time format, currency code), the backup-nudge prefs, and the Documents-onboarding flag. These live in the **`settings`** file; the Secure section's key material (Keystore-wrapped DEK for the fingerprint path) is isolated in a **separate `secure_keys`** DataStore file (B-8). The file names and the `vault_uri` + `section_order` keys are **frozen constants** — the persistence contract that lets an updated APK find the vault and layout without re-prompting (pinned by `SettingsStoreContractTest`).

### `VaultGate.kt`
One pure function: `needsSetup(storedUri, treeAccessible)`. Kept pure so the launch-blocking decision is unit-testable.

---

## 4. Module repositories

All nine follow one pattern (using `CalendarRepo` as the example):

```kotlin
object CalendarRepo {
    private val _notes = MutableStateFlow<Map<String, List<DayEntry>>>(emptyMap())
    val notes: StateFlow<…> = _notes.asStateFlow()      // UI collects this

    suspend fun load(context)                            // readIn(Data/, file) ?: legacy root → parse
    suspend fun setDay(context, key, list)               // mutate flow + writeIn(Data/, file)
    internal fun parse(text): Model                      // org.json → model (internal = testable)
    internal fun serialize(model): String                // model → pretty JSON
}
```

Key points per repo:

| Repo | File | Model highlights |
|---|---|---|
| `CalendarRepo` | `Data/calendar.json` | Year-agnostic `"MM-dd"` keys → `List<DayEntry(title, summary, reminder?)>`; parse migrates two legacy formats (full-date keys, single-object values). |
| `RemindersRepo` | `Data/reminders.json` | `Suite(id, name, [Reminder(time,label)])`, `activeSuiteIds`, and `IntervalState(enabled, minutes, nextAt)` — `nextAt` powers the Home countdown and reboot recovery. |
| `TodoRepo` | `Data/todo.json` | `TodoItem(id, text, done)`; ids make checkbox toggles addressable. |
| `ExpensesRepo` | `Expenses/expenses-YYYY-MM.json` | **One self-describing file per month** (embedded `"month"` field, entries serialized day-ordered) so a single month can be handed to any spreadsheet or script. A `StateFlow` keyed by month keeps the Home total and an open Expenses screen in sync; supports add/edit/delete. |
| `LinksRepo` | `Data/links.json` | `SavedLink(id, title, url, tags)`; tags feed search. |
| `NotesRepo` | `Notes/<slug>-<shortId>.md` | One Markdown file per note (JSON frontmatter + verbatim body, `NotesMarkdown.kt`); `save`/`delete` touch only that file (per-repo `Mutex`, 10 MB cap); `addVoiceCapture()` implements Home's one-tap voice → note. Keeps the legacy array codec only for the schema 1→2 migration. |
| `HealthRepo` | `Data/health.json` | ISO-date keys → `HealthEntry(weightKg?, steps?, exercise)`; absent fields omitted from JSON. |
| `DiaryRepo` | `Data/diary.json` | ISO-date keys → free text; blank text deletes the key. |
| `MemoriesRepo` | `Memories/memories.json` | `Memory(id, title, description, date, tags, [Attachment])`; `Attachment(type∈{photo,video,voice,file,note}, name, file?, text?)` — file-backed kinds live beside the JSON, notes inline. Also owns `importUri`/`importLocalFile` (copy media into the folder) and `deleteMemory` (removes owned files). |

Every `load()` reads the new folder location **and falls back to the legacy root path**, so restoring an old backup zip works before migration runs.

---

## 5. Reminders engine (`reminders/`)

### `ReminderScheduler.kt`
All alarms are **chained exact alarms**: each firing schedules the next one via `setExactAndAllowWhileIdle` (falling back to inexact when the user hasn't granted "Alarms & reminders"). Three chains, one `PendingIntent` each:
- **Suites** (`ACTION_SUITE`, request code derived from suite id): `nextOccurrence(suite, now)` picks the next `HH:mm` strictly after *now* today, else the earliest time tomorrow. Invalid time strings are skipped; a time equal to *now* is excluded (prevents an instant-refire loop).
- **Interval** (`ACTION_INTERVAL`): `scheduleInterval` returns the trigger millis so callers persist it as `IntervalState.nextAt`.
- **Calendar** (`ACTION_CALENDAR`): `nextCalendarReminder(notes, now)` scans up to 366 days ahead over the `"MM-dd"` keys — this is what makes a birthday reminder ring *every year* (leap-day notes ring on real leap days once within the scan window).

Both `next*` functions take an injectable `now` for deterministic tests.

### `ReminderReceiver.kt`
Fires on each alarm: reloads state from JSON (source of truth, works after process death), checks the reminder is still enabled/active, posts the notification, then schedules the next link in the chain (persisting the new `nextAt` for intervals).

### `BootReceiver.kt`
On `BOOT_COMPLETED`: reloads `reminders.json` + `calendar.json` and re-arms every active chain — alarms don't survive reboots on Android; the JSON does.

### `DashboardLogic.kt`
Pure aggregation for Home's "Next reminder" card: merges the three sources, drops stale/disabled ones, returns the soonest `(epochMillis, label)`. `formatCountdown` renders "in 2d 3h" / "in 3h 15m" / "in 42m".

---

## 6. Security (`data/SecureCrypto.kt` + `ui/SecureScreen.kt`)

Envelope encryption for `secure.txt`:
- A random 256-bit **DEK** encrypts the notes with AES-GCM (fresh IV per write; output = `iv‖ciphertext`, stored Base64).
- The DEK is stored **wrapped** by a key derived from the user's password via PBKDF2-HMAC-SHA256 (**600k iterations**, random salt).
- Optional fingerprint unlock wraps the DEK a second time with an Android Keystore key, used only after a successful `BiometricPrompt`.
- A wrong password surfaces as a GCM auth failure (`GeneralSecurityException`) — never garbage plaintext.

`SecureScreen` is a small state machine: *setup* (any-length password, enter twice, optional 3000-char hint) → *locked* (password field + optional fingerprint that auto-prompts, with the password required every 3rd unlock) → *editor* (decrypted text, hint edit, change-password, fingerprint toggle). The DEK lives only in Compose state; leaving the tab or backgrounding re-locks per the auto-lock policy, and `FLAG_SECURE` blocks screenshots. `secure.txt` is **self-contained** (salt + wrapped key travel inside it) and since v2 is **included in backups** — it stays encrypted and restores on a new phone with the same password.

---

## 7. Backup (`data/BackupManager.kt` + `ui/ZipScreen.kt`)

`createBackup()` streams every vault file into `Backups/petika-backup-v<versionCode>-<uuuu-MM-dd_HH-mm>.zip`, plus a `backup-manifest.json` at the zip root carrying `app_versionCode`, `app_versionName`, `created`, and the vault `schema`. It excludes `Backups/` itself (no recursion) and the crash-safety sidecars; `secure.txt` **is included** (self-contained, still encrypted); photos/videos can optionally be excluded for a small backup. Guards, in order: vault present → not already running (`compareAndSet` lock) → no zip with this minute's name → free disk ≥ estimated size + 10 MB (`StatFs`). The stamp uses `uuuu` + `ResolverStyle.STRICT` so impossible dates are rejected. `parseBackupInfo` reads the version + date back; the list sorts by **parsed date** (the `v<code>` prefix breaks pure name sorting). **In-app restore** (Zip screen and the welcome gate) validates the zip, blocks a backup from a *newer* app version (`versionGateBlocks` → "Update on Play Store"), guards against zip-slip, and extracts into an empty vault.

---

## 8. UI layer (`ui/`)

### Theme (`ui/theme/`)
`Theme.kt`: hand-tuned emerald-teal light/dark `ColorScheme`s (no wallpaper-dependent dynamic color), tightened `Typography`, generous `Shapes` (10–32 dp radii) — the shapes/typography restyle every Material component globally. `Components.kt`: `IconBadge` (the tinted rounded-square leading icon used across list rows) and `brandGradient()` (hero surfaces).

### Screens worth detail
- **HomeScreen** — the life dashboard: gradient hero (greeting + date), Today's calendar events, stat cards (`DashboardLogic` countdown + current-month expense total), a Tasks card with tap-to-complete checkboxes, Recent memories, and a two-row Quick-capture grid (Expense/TODO/Diary dialogs + Voice recorder/Memory/Docs navigation). A 30-second ticker keeps the countdown fresh.
- **MemoriesScreen** — timeline of `ElevatedCard`s with a date badge and per-type attachment counts; horizontal calendar («year ‹month› year» + day chips with memory dots); Recent/Today/Month/Year/All + type filters; search; 3-way sort; FAB → `ModalBottomSheet` (Write Note / Add Photos / Add Video / Record Voice / Import Files); `MemoryEditor` with pickers, M3 `DatePicker`, per-attachment rename/delete, inline voice playback, and discard-cleanup of copied files.
- **VaultScreen** — folder cards (icon by name, description, live file count; `Memories` hidden), first-open **Documents onboarding** (one-time flag), internal-folder protection dialog, file lists with SAF copy-in, open-with-intent, rename/delete + `VaultIndex.sync` after every mutation.
- **AudioComponents.kt** — `VoiceRecorderDialog` (permission → Record → Pause/Resume → Stop → preview → Save/Discard; `MediaRecorder` to cache as AAC/m4a) and `VoicePlayerRow` (MediaPlayer play/stop for a file path or content URI, released on dispose). Used by Memories, Notes, and Home.
- **VaultGateScreen** — the mandatory first-run folder picker (persistable URI permission taken on selection).
- The remaining screens (Calendar grid, Reminders suites editor, Todo, Expenses with month chips, Links, Notes with color palette + voice, Health, Diary grouped by month, Zip, About with the Core Philosophy) each follow the same shape: collect repo flow → `LaunchedEffect(vaultUri)` load → local Compose state for drafts → repo mutation on save.

---

## 9. Data-flow examples

**Adding an expense from Home**: QuickTile → `AddExpenseDialog` (draft in Compose state) → *Add* → `ExpensesRepo.add()` reads the month file, appends, writes `Expenses/expenses-2026-07.json` → Home's `monthTotal` recomputed from the returned list.

**A suite reminder firing**: AlarmManager → `ReminderReceiver(ACTION_SUITE)` → `RemindersRepo.load()` from JSON → still active? → notification → `scheduleSuite()` arms the next occurrence. Phone reboots? → `BootReceiver` replays the same arming from JSON.

**Process death mid-note**: draft lives only in `NoteEditor`'s `remember` state → kill loses the draft → next launch `NotesRepo.load()` parses the untouched per-note `.md` files in `Notes/` → every saved note intact. (This is the restart contract the test suite pins for every module.)

---

## 10. File index

| Area | Files |
|---|---|
| Entry | `PetikaApp.kt`, `MainActivity.kt` |
| Storage core | `data/VaultJson.kt`, `data/VaultBootstrap.kt`, `data/VaultIndex.kt`, `data/SettingsStore.kt`, `data/VaultGate.kt`, `data/ShareInbox.kt` |
| Module repos | `data/{Calendar,Reminders,Todo,Expenses,Links,Notes,Health,Diary,Memories}Repo.kt` |
| Reminders engine | `reminders/ReminderScheduler.kt`, `reminders/ReminderReceiver.kt`, `reminders/BootReceiver.kt`, `reminders/DashboardLogic.kt` |
| Security & backup | `data/SecureCrypto.kt`, `data/BackupManager.kt` |
| Theme | `ui/theme/Theme.kt`, `ui/theme/Components.kt` |
| Screens | `ui/{Home,Memories,Calendar,Reminders,Todo,Expenses,Links,Notes,Health,Diary,Vault,Secure,Zip,About,VaultGate}Screen.kt`, `ui/AudioComponents.kt` |
| Tests (257 in 28 suites) | `app/src/test/java/com/petika/app/**` — see [TestCaseOverview.md](TestCaseOverview.md) |
| Notes (md) | `data/NotesMarkdown.kt` (frontmatter/slug codec), `data/NotesRepo.kt` (one `.md` per note, per-repo `Mutex`, 10 MB cap) |
| Channels | `data/ChannelStorage.kt` (models + `ChannelCodec`: chunk boundary/lookup/reconcile/split), `data/ChannelPaging.kt` (`ChannelPagerState`, `ReadMore`), `data/ChannelsRepo.kt` (SAF chunk I/O) |
| Migrations | `data/VaultMigrations.kt` (ordered registry) + `data/VaultSchema.kt` (persisted marker); `VaultJson` nested-folder helpers (`folder`/`writeAtomicAt`/`renameAt`/…) |
| Settings & i18n | `data/Section.kt` (stable IDs + `resolveOrder`), `data/SettingsStore.kt` (two DataStore files), `ui/SettingsScreen.kt` (+ reorder screen + currency dropdown), `ui/LocaleManager.kt`, `data/Currencies.kt` (top-20 display currencies), `reminders/ReminderControl.kt` (shared re-arm/cancel), `data/BackupNudgeLogic.kt`, `res/values-{te,hi,kn,sa}/strings.xml`, `res/xml/locales_config.xml` |
| Migration | `data/BackupManager.kt` — versioned filenames (`v<code>`), `backup-manifest.json`, `BackupInfo`, `versionGateBlocks`, restore-at-gate (`VaultGateScreen`) |

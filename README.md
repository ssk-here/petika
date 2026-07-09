# Petika — Own Your Digital Life

**Petika is your private digital home.** Your whole life — calendar, reminders, expenses,
notes, memories, documents, secure notes — kept as plain, human‑readable files in **one
folder on your phone that you own**. No account. No cloud. No analytics. No internet
permission at all.

> *Petika* (పెటిక / पेटिका) means "a small box / casket" — a keepsake box for your digital life.

---

## Core philosophy

Petika is not a cloud service, not a social network, not a company collecting your data.
It is your digital home — the file explorer for your personal life. Ten principles drive
every decision:

1. **You own your data.** It belongs to you — not a cloud provider, not an ad company. Your phone is your database.
2. **Everything lives in one place.** One Vault. If you know the Vault, you know where your life is stored.
3. **Human‑readable storage.** Plain folders and standard files (JSON, Markdown, JPG, PDF, M4A). Browse it with any file manager and understand it instantly.
4. **Easy backup.** Zip the Vault and copy it anywhere — USB, another phone, your own drive. No account, no forced destination.
5. **Zero vendor lock‑in.** Uninstall Petika tomorrow and your data still exists, readable and recoverable.
6. **Offline first.** Every feature works with no internet, no account, no subscription, no ads. The app ships **without the INTERNET permission** — the OS itself guarantees nothing leaves your device.
7. **Privacy by default.** No login, no analytics, no tracking, no background uploads.
8. **Capture first, organize later.** Snap it, record it, jot it — organizing can wait.
9. **One timeline of your life.** Expenses, memories, notes, and tasks all contribute to your day — your life, not separate apps.
10. **Beautiful, yet calm.** Clean, minimal, fast, distraction‑free.

**The Petika promise:** your memories, documents, notes and finances are yours. One Vault.
One backup. Complete ownership.

---

## How it's designed

**Files are the database.** There is no hidden app database for your content. On first
launch you pick a **Vault folder** through the Android Storage Access Framework (SAF); every
section reads and writes plain files there, organized so a human — or any tool you point at
the folder — can read it directly:

```
Vault/
├── Documents/  Photos/  Videos/     your own files (imported copies)
├── Notes/                           one Markdown file per note (<slug>-<id>.md, JSON frontmatter + body)
├── Memories/                        memories.json + attachment media
├── Channels/                        <id>/meta.json + numbered chunk files  (chunked chat storage)
├── Voice/                           voice recordings (.m4a)
├── Expenses/                        expenses-YYYY-MM.json  (one file per month)
├── Data/                            calendar / reminders / todo / links / health / diary JSON
├── Backups/                         zip backups
├── secure.txt                       AES-256-GCM encrypted, self-contained
├── vault-index.json                 machine-readable catalog of the vault
└── vault-schema.json                layout-generation marker (drives migrations)
```

The design choices that make "files are the database" actually safe and fast:

- **Crash‑safe writes.** Every save is written to a temp file and atomically renamed into
  place — a crash, kill, or power loss can never leave a half‑written file. An unreadable
  file is set aside as `*.corrupt-*` and never silently overwritten. (See the *Failure
  semantics* table in [DesignDocument.md](DesignDocument.md).)
- **Scales with size.** The two things that grow are sharded so a save never rewrites
  history: **Notes** are one Markdown file each, and **Channels** are stored as ≤1 MB
  append‑friendly chunks with lazy, scroll‑as‑you‑go loading.
- **Portable & recoverable.** A single "Zip data" backup captures everything (Secure notes
  travel encrypted). Restore it into a fresh vault on a new phone from the welcome screen —
  a versioned manifest inside the zip drives a schema‑migration registry so an old backup
  upgrades cleanly to the current layout.
- **Device preferences stay on the device.** Theme, language, sidebar order and other UI
  preferences live in DataStore (two files; crypto key material is isolated in its own file)
  — deliberately *not* in your backup, so a restore starts with sensible defaults.

**Stack:** 100% Kotlin + Jetpack Compose (Material 3), minSdk 26 / targetSdk 35. SAF
`DocumentFile` for the vault, Jetpack DataStore for preferences, `AlarmManager` chained exact
alarms for reminders, `BiometricPrompt` + Android Keystore + AES‑256‑GCM / PBKDF2 for the
Secure section, per‑app locales via AppCompat for languages. No third‑party storage,
networking, or analytics libraries.

---

## Sections

Home dashboard · Memories (life‑event timeline with photo/video/voice/note attachments) ·
Calendar (year‑agnostic notes with yearly reminders) · Reminders (named suites + an
every‑X‑minutes timer) · TODO · Expenses (one JSON per month, easy to analyze) ·
Links (tagged, share‑into‑app) · Notes (colored, voice, searchable) · Health · Diary ·
Vault (documents with descriptions + auto index) · Secure (encrypted notes) · Zip data
(backup + in‑app restore) · **Settings** · About.

The sidebar is **reorderable** (Home pinned first; Settings and About pinned last). A
built‑in **Channels** storage layer (chunked, append‑friendly chat streams) is included; its
UI ships separately.

**Languages:** English (default) · Telugu · Kannada · Sanskrit · Hindi — switchable in
Settings → Language. Settings also covers theme (system / light / dark), a notifications
master switch, Secure auto‑lock, vault path & change‑folder, backup reminders, and regional
options (first day of week, time format, and a top‑20 display‑currency picker — ₹/INR default).

---

## Security

Secure notes are encrypted with AES‑256‑GCM under a data key wrapped by a password‑derived
key (PBKDF2‑HMAC‑SHA256, 600k iterations) — plus an optional Android Keystore‑backed
fingerprint path. `secure.txt` is **self‑contained** (salt + wrapped key travel inside it),
so it restores on any phone with your password. It protects against casual browsing and,
with a strong password, against offline attack. Honest by design: a short password remains
guessable, so the app lets you choose any length and nudges you to pick a strong one.

---

## Build & run

```bash
./gradlew assembleDebug        # APK → app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # run the unit-test suite
```

Requires the Android SDK (compileSdk 35) and JDK 17. On first launch, pick a vault folder,
then allow notifications and "Alarms & reminders" when asked.

## Tests

**257 JVM unit tests across 28 suites** — every JSON/Markdown codec (round‑trip + legacy
migration), the crash‑safe storage core (atomic write, corrupt‑file quarantine, temp
recovery), the chunked‑channel placement/lookup/reconcile logic, alarm scheduling, the
Secure section's real AES/PBKDF2, backup versioning, schema migrations, and the
persistence‑across‑updates contract. All run on the JVM — no emulator needed. See
[TestCaseOverview.md](TestCaseOverview.md).

## Moving to a new phone

Zip data → **Create backup** → copy the zip to the new phone any way you like → install
Petika → on the welcome screen choose **Restore from a backup**, pick the zip and an empty
folder. Everything returns — including Secure notes, unlocked with your password. Petika
itself never sends your data anywhere; moving the file is up to you.

---

## Documentation

- [DesignDocument.md](DesignDocument.md) — per‑section design, the storage cheat‑sheet, and failure semantics.
- [CodeCoverage.md](CodeCoverage.md) — where each feature lives in the code.
- [TestCaseOverview.md](TestCaseOverview.md) — the full test catalogue.

## Author

**Srikanth Srimalla** · Version 1.0 · Package `com.petika.app`

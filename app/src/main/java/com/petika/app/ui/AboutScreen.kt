package com.petika.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.petika.app.R
import com.petika.app.data.BackupManager
import com.petika.app.data.CrashLog

private data class SectionInfo(val icon: ImageVector, val name: String, val description: String)

/** The ten core principles, summarized — Petika's constitution. */
private val PRINCIPLES = listOf(
    "You own your data" to
        "It belongs to you — not to a cloud provider, not to an ad company. Your phone is your database.",
    "Everything lives in one place" to
        "Notes, photos, voice, documents, expenses — one Vault. If you know the Vault, you know where your life is stored.",
    "Human-readable storage" to
        "Plain folders and standard files (JSON, JPG, PDF, M4A). Browse the Vault with any file manager and understand it instantly.",
    "Easy backup" to
        "Zip the Vault and copy it anywhere — USB, another phone, your own drive. No account, no forced destination.",
    "Zero vendor lock-in" to
        "Uninstall Petika tomorrow and your data still exists, readable and recoverable.",
    "Offline first" to
        "Every feature works with no internet, no account, no subscription, no ads.",
    "Privacy by default" to
        "No login, no analytics, no tracking, no background uploads. Privacy is the default — not a premium feature.",
    "Capture first, organize later" to
        "Snap it, record it, jot it — organizing can wait. The app never slows you down.",
    "One timeline of your life" to
        "Expenses, memories, notes, and tasks all contribute to your day — your life, not separate apps.",
    "Beautiful, yet calm" to
        "Clean, minimal, fast, distraction-free. Never cluttered, never overwhelming."
)

private val SECTION_INFO = listOf(
    SectionInfo(
        Icons.Filled.Home, "Home",
        "Your dashboard: today's events, time till the next reminder, this month's " +
            "spend, and one-tap shortcuts to add an expense, TODO, or diary note."
    ),
    SectionInfo(
        Icons.Filled.Favorite, "Memories",
        "Your life events on a timeline — vacations, birthdays, milestones. Each " +
            "memory holds photos, videos, voice recordings, and notes, navigable by " +
            "calendar, searchable by tags, all stored offline in Vault/Memories."
    ),
    SectionInfo(
        Icons.Filled.CalendarMonth, "Calendar",
        "Notes attached to a day of the year (birthdays, anniversaries, events). They " +
            "repeat every year, a day can hold many notes, and each note can ring a " +
            "reminder at a chosen time."
    ),
    SectionInfo(
        Icons.Filled.Alarm, "Reminders",
        "Reminder suites: named sets of daily alarm times you switch on and off with " +
            "one tap (e.g. a Sunday routine). Plus a simple every-X-minutes repeating " +
            "reminder."
    ),
    SectionInfo(
        Icons.Filled.Checklist, "TODO",
        "A quick task list — add, tick off, edit, delete."
    ),
    SectionInfo(
        Icons.Filled.Payments, "Expenses",
        "Personal expense tracker. Each month is its own JSON file, so a month can be " +
            "analyzed by any tool for spending insights. Tap a month chip to revisit any " +
            "month of the year."
    ),
    SectionInfo(
        Icons.Filled.Link, "Links",
        "Save Instagram reels and web links with a title and tags, then find them with " +
            "the search bar. Share a link from any app straight into Petika."
    ),
    SectionInfo(
        Icons.Filled.Description, "Notes",
        "Simple colored notes with a title and body, plus an optional voice note — " +
            "everything searchable. Each note is its own Markdown file in Notes/ " +
            "(<slug>.md with a small JSON header), so a note is easy to read or export " +
            "and editing one never rewrites the others."
    ),
    SectionInfo(
        Icons.Filled.FitnessCenter, "Health",
        "Daily weight, step count, and exercise log with history."
    ),
    SectionInfo(
        Icons.AutoMirrored.Filled.MenuBook, "Diary",
        "Short daily notes, browsable month by month and fully searchable."
    ),
    SectionInfo(
        Icons.Filled.Folder, "Vault",
        "Your document store: folders (each with a description) holding copies of " +
            "important files — licence, certificates, photos. A vault-index.json " +
            "catalog is kept up to date automatically."
    ),
    SectionInfo(
        Icons.Filled.Lock, "Secure",
        "Password-protected notes (any-length password, fingerprint optional with a " +
            "password check every 3rd unlock, and a password hint). Stored AES-256 " +
            "encrypted as secure.txt with 600k-iteration PBKDF2 — self-contained, so it " +
            "restores on any phone with your password, but is unrecoverable without it. " +
            "This protects against casual browsing and, with a strong password, against " +
            "offline attack; enable fingerprint for hardware-backed protection. A short " +
            "password remains guessable, so choose a strong one."
    ),
    SectionInfo(
        Icons.Filled.Archive, "Zip data",
        "One-tap backup: zips all JSON data and Vault files (secure.txt included, still " +
            "encrypted) into a version-stamped file you can email or copy anywhere — or " +
            "restore back into a fresh vault from the same screen (or the welcome screen " +
            "on a new phone). Optionally exclude photos & videos for a small backup."
    ),
    SectionInfo(
        Icons.Filled.Settings, "Settings",
        "Appearance (theme: follow system / light / dark), Language (English, Telugu, " +
            "Kannada, Sanskrit, Hindi), a Notifications master switch, Security (auto-lock), " +
            "Vault path & change-folder, backup reminders, Regional (first day of week, " +
            "time format, currency), and Reorder sections. Preferences live on this device " +
            "only — they are not part of your backup."
    )
)

@Composable
fun AboutScreen() {
    val context = LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var vaultPath by remember { mutableStateOf("(vault not set up)") }
    var zipPath by remember { mutableStateOf("(vault not set up)") }
    var crashLog by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vaultPath = BackupManager.prettyVaultPath(context)
        zipPath = BackupManager.prettyVaultPath(context, BackupManager.BACKUP_DIR)
        crashLog = CrashLog.read(context)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.ic_nest),
                contentDescription = null,
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Petika", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Own Your Digital Life",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "Version 1.0",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Developer: Srikanth Srimalla",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Text(
            "Your private digital home. Never wonder where you saved something again — " +
                "everything important lives in one private place on your device.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // ---- core philosophy ----
        Text("Core philosophy", style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Petika is not a cloud service, not a social network, not a company " +
                        "collecting your data. It is your digital home — the file explorer " +
                        "for your personal life.",
                    style = MaterialTheme.typography.bodyMedium
                )
                HorizontalDivider()
                PRINCIPLES.forEachIndexed { i, (title, desc) ->
                    Row {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(22.dp)
                        )
                        Column {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(
                                desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider()
                Text(
                    "The Petika promise: your memories, documents, notes and finances are " +
                        "yours. One Vault. One backup. Complete ownership.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // ---- data locations ----
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Where your data lives", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Everything lives in one Vault, organized so you can browse it with any " +
                        "file manager: Documents / Photos / Videos for your files, " +
                        "Memories and Voice for captures, Notes as one Markdown file per note, " +
                        "Expenses as one JSON per month, Data for calendar, diary, health, " +
                        "todo, links and reminders JSON, and Backups for zips. Point any " +
                        "analysis tool at the Data and Expenses folders to read reports about your life " +
                        "(read-only — let it read, not rewrite). You can read and copy any " +
                        "Vault file with any app, but don't edit, rename, or delete Petika's " +
                        "files outside the app. Your device preferences (theme, language, " +
                        "sidebar order) live on the phone, not in the Vault — a restored backup " +
                        "starts with default preferences. Vault location:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    vaultPath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                HorizontalDivider()
                Text(
                    "Backup zips are saved to:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    zipPath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // ---- sections ----
        Text("Sections", style = MaterialTheme.typography.titleMedium)
        SECTION_INFO.forEach { info ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp)) {
                    Icon(
                        info.icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(info.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            info.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ---- diagnostics ----
        crashLog?.let { log ->
            Text("Diagnostics", style = MaterialTheme.typography.titleMedium)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Petika recorded a crash. Nothing left your device — this log is " +
                            "stored privately. Copy it to share when reporting the issue.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        log.take(1200),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.OutlinedButton(onClick = {
                            clipboard.setText(androidx.compose.ui.text.AnnotatedString(log))
                        }) { Text("Copy") }
                        androidx.compose.material3.OutlinedButton(onClick = {
                            CrashLog.clear(context); crashLog = null
                        }) { Text("Clear") }
                    }
                }
            }
        }

        // ---- updates ----
        Text("Updates", style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Version 1.0", style = MaterialTheme.typography.titleSmall)
                Text(
                    "• All sections, JSON-based storage, share-to-app links, and voice notes.\n" +
                        "• Settings: theme (system / light / dark), five languages (English, " +
                        "Telugu, Kannada, Sanskrit, Hindi), a notifications master switch, " +
                        "auto-lock, regional options, and a reorderable sidebar.\n" +
                        "• Crash-safe storage: every save is written atomically (temp file + " +
                        "rename), and an unreadable file is set aside as *.corrupt-* instead of " +
                        "being overwritten — your history is never silently lost.\n" +
                        "• Notes are now one Markdown file each, and large sections are stored " +
                        "in chunks, so your data stays fast no matter how much you keep.\n" +
                        "• Zip data backups + in-app restore — move your nest to a new phone: " +
                        "install Petika there and Restore the backup zip from the welcome " +
                        "screen. All your data appears — including Secure notes, which travel " +
                        "encrypted and unlock with the same password.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

package com.petika.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import com.petika.app.data.BackupManager
import com.petika.app.data.BackupNudge
import com.petika.app.data.BackupNudgeLogic
import com.petika.app.data.NotesRepo
import com.petika.app.data.QuarantineLog
import com.petika.app.data.Repos
import com.petika.app.data.Section
import com.petika.app.data.SettingsStore
import com.petika.app.data.ShareInbox
import com.petika.app.data.ThemeMode
import com.petika.app.data.VaultBootstrap
import com.petika.app.data.VaultGate
import com.petika.app.data.VaultStats
import com.petika.app.ui.AboutScreen
import com.petika.app.ui.CalendarScreen
import com.petika.app.ui.DiaryScreen
import com.petika.app.ui.ExpensesScreen
import com.petika.app.ui.HealthScreen
import com.petika.app.ui.HomeScreen
import com.petika.app.ui.LinksScreen
import com.petika.app.ui.MemoriesScreen
import com.petika.app.ui.NotesScreen
import com.petika.app.ui.RemindersScreen
import com.petika.app.ui.SecureScreen
import com.petika.app.ui.SettingsScreen
import com.petika.app.ui.TodoScreen
import com.petika.app.ui.VaultGateScreen
import com.petika.app.ui.VaultScreen
import com.petika.app.ui.ZipScreen
import com.petika.app.ui.cleanupVoiceCache
import com.petika.app.ui.theme.PetikaTheme
import com.petika.app.ui.theme.brandGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

// AppCompatActivity (a FragmentActivity, so BiometricPrompt still works) is required
// for per-app locales via setApplicationLocales on all API levels.
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleShareIntent(intent)
        val store = SettingsStore(this)
        // Read the theme synchronously so the first frame already has the right mode.
        val initialMode = runBlocking { store.themeMode.first() }
        setContent {
            val mode by store.themeMode.collectAsState(initial = initialMode)
            PetikaTheme(darkOverride = themeToOverride(mode)) {
                MainScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (text.isBlank()) return
        val url = Regex("https?://\\S+").find(text)?.value
        if (url != null) {
            ShareInbox.pendingUrl.value = url
        } else {
            lifecycleScope.launch {
                NotesRepo.load(this@MainActivity)
                NotesRepo.save(this@MainActivity, com.petika.app.data.Note(title = "Shared text", body = text))
            }
            Toast.makeText(this, "No link found — saved the text to Notes", Toast.LENGTH_LONG).show()
        }
    }
}

private fun themeToOverride(mode: String): Boolean? = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    else -> null // system
}

private fun sectionIcon(id: String): ImageVector = when (id) {
    "home" -> Icons.Filled.Home
    "memories" -> Icons.Filled.Favorite
    "calendar" -> Icons.Filled.CalendarMonth
    "reminders" -> Icons.Filled.Alarm
    "todo" -> Icons.Filled.Checklist
    "expenses" -> Icons.Filled.Payments
    "links" -> Icons.Filled.Link
    "notes" -> Icons.Filled.Description
    "health" -> Icons.Filled.FitnessCenter
    "diary" -> Icons.AutoMirrored.Filled.MenuBook
    "vault" -> Icons.Filled.Folder
    "secure" -> Icons.Filled.Lock
    "zip" -> Icons.Filled.Archive
    "settings" -> Icons.Filled.Settings
    else -> Icons.Filled.Info
}

@Composable
private fun sectionLabel(id: String): String = stringResource(
    when (id) {
        "home" -> R.string.nav_home
        "memories" -> R.string.nav_memories
        "calendar" -> R.string.nav_calendar
        "reminders" -> R.string.nav_reminders
        "todo" -> R.string.nav_todo
        "expenses" -> R.string.nav_expenses
        "links" -> R.string.nav_links
        "notes" -> R.string.nav_notes
        "health" -> R.string.nav_health
        "diary" -> R.string.nav_diary
        "vault" -> R.string.nav_vault
        "secure" -> R.string.nav_secure
        "zip" -> R.string.nav_zip
        "settings" -> R.string.nav_settings
        else -> R.string.nav_about
    }
)

private const val VAULT_LOADING = "__loading__"

/**
 * A dismissible banner shown when a JSON file failed to parse and was set aside
 * as `*.corrupt-*` instead of being overwritten (P0-2).
 */
@Composable
private fun QuarantineBanner(modifier: Modifier = Modifier) {
    val events by QuarantineLog.events.collectAsState()
    val event = events.firstOrNull() ?: return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(12.dp)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${event.section}: a file couldn't be read",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    "It was kept safely as \"${event.corruptFile ?: event.fileName}\" and this " +
                        "section started fresh. Your other data is untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            IconButton(onClick = { QuarantineLog.clear(event) }) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen() {
    val gateContext = LocalContext.current
    val gateStore = remember { SettingsStore(gateContext) }
    val vaultUriStr by gateStore.vaultUri.collectAsState(initial = VAULT_LOADING)
    var vaultReady by remember { mutableStateOf<Boolean?>(null) }
    var reconnecting by remember { mutableStateOf(false) }
    LaunchedEffect(vaultUriStr) {
        vaultReady = when (vaultUriStr) {
            VAULT_LOADING -> null
            else -> {
                val accessible = vaultUriStr != null && withContext(Dispatchers.IO) {
                    runCatching {
                        DocumentFile.fromTreeUri(gateContext, Uri.parse(vaultUriStr))
                            ?.canWrite() == true
                    }.getOrDefault(false)
                }
                reconnecting = vaultUriStr != null && !accessible
                !VaultGate.needsSetup(vaultUriStr, accessible)
            }
        }
    }
    when (vaultReady) {
        null -> {
            Box(Modifier.fillMaxSize())
            return
        }
        false -> {
            VaultGateScreen(reconnecting = reconnecting)
            return
        }
        else -> { /* vault ok */ }
    }

    // Bootstrap + reload repos on vault change (P2-14), GC orphans, and maybe nudge a backup (B-6).
    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != VAULT_LOADING && vaultUriStr != null) {
            VaultBootstrap.ensure(gateContext)
            Repos.reloadAll(gateContext)
            com.petika.app.data.MemoriesRepo.reconcileOrphans(gateContext)
            com.petika.app.data.ChannelsRepo.reconcile(gateContext)         // orphan-chunk GC (no-op pre-feature)
            cleanupVoiceCache(gateContext)
            // Re-arm reminders from the current vault (covers a vault switch, B-5b),
            // respecting the master switch.
            if (gateStore.notificationsEnabled.first()) {
                com.petika.app.reminders.ReminderControl.reArmAll(gateContext)
            }
            maybeNudgeBackup(gateContext, gateStore)
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable { mutableStateOf(Section.PINNED_FIRST) }

    val storedOrder by gateStore.sectionOrder.collectAsState(initial = emptyList())
    val order = Section.resolveOrder(storedOrder)

    val sharedUrl by ShareInbox.pendingUrl.collectAsState()
    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) selected = Section.LINKS.id
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                            .background(brandGradient())
                    ) {
                        Row(
                            Modifier
                                .align(Alignment.BottomStart)
                                .padding(20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(52.dp).background(Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painterResource(R.drawable.ic_nest),
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White
                                )
                                Text(
                                    stringResource(R.string.app_tagline),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.75f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    order.forEach { id ->
                        NavigationDrawerItem(
                            label = { Text(sectionLabel(id)) },
                            icon = { Icon(sectionIcon(id), contentDescription = null) },
                            selected = selected == id,
                            onClick = {
                                selected = id
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                        )
                    }

                    HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 10.dp))

                    // Current size: vault total, per-folder, top-20 files.
                    val context = LocalContext.current
                    var stats by remember { mutableStateOf<VaultStats.Stats?>(null) }
                    var computing by remember { mutableStateOf(false) }
                    LaunchedEffect(drawerState.isOpen) {
                        if (drawerState.isOpen) {
                            computing = true
                            stats = VaultStats.compute(context)
                            computing = false
                        }
                    }
                    Column(Modifier.padding(horizontal = 28.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(14.dp))
                            Text(
                                "Current size",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                when {
                                    computing -> "…"
                                    stats != null -> VaultStats.format(stats!!.totalBytes)
                                    else -> "—"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        stats?.let { s ->
                            Spacer(Modifier.height(6.dp))
                            s.folders.forEach { f ->
                                Row(Modifier.padding(vertical = 1.dp)) {
                                    Text(
                                        f.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        VaultStats.format(f.bytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (s.topFiles.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "Largest files (top ${s.topFiles.size})",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Spacer(Modifier.height(4.dp))
                                s.topFiles.forEach { f ->
                                    Row(Modifier.padding(vertical = 1.dp)) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                f.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                f.folder,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            VaultStats.format(f.bytes),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            if (selected == Section.HOME.id) "" else sectionLabel(selected),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = stringResource(R.string.menu))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (selected) {
                    Section.HOME.id -> HomeScreen(onNavigate = { selected = it })
                    Section.MEMORIES.id -> MemoriesScreen()
                    Section.CALENDAR.id -> CalendarScreen()
                    Section.REMINDERS.id -> RemindersScreen()
                    Section.TODO.id -> TodoScreen()
                    Section.EXPENSES.id -> ExpensesScreen()
                    Section.LINKS.id -> LinksScreen()
                    Section.NOTES.id -> NotesScreen()
                    Section.HEALTH.id -> HealthScreen()
                    Section.DIARY.id -> DiaryScreen()
                    Section.VAULT.id -> VaultScreen()
                    Section.SECURE.id -> SecureScreen()
                    Section.ZIP.id -> ZipScreen()
                    Section.SETTINGS.id -> SettingsScreen()
                    else -> AboutScreen()
                }
                QuarantineBanner(Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

/** Post a single backup nudge if due (B-6), respecting the master switch. */
private suspend fun maybeNudgeBackup(context: android.content.Context, store: SettingsStore) {
    if (!store.notificationsEnabled.first()) return
    val enabled = store.backupNudge.first() == BackupNudge.MONTHLY
    val now = System.currentTimeMillis()
    val due = BackupNudgeLogic.shouldNudge(
        enabled,
        BackupManager.newestBackupMillis(context),
        store.lastNudgeAt.first(),
        now
    )
    if (!due) return
    runCatching {
        val n = androidx.core.app.NotificationCompat.Builder(context, PetikaApp.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.backup_nudge_notice))
            .setAutoCancel(true)
            .build()
        androidx.core.app.NotificationManagerCompat.from(context).notify(9001, n)
    }
    store.setLastNudgeAt(now)
}

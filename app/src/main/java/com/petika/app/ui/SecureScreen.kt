package com.petika.app.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.view.WindowManager
import com.petika.app.data.SecureCrypto
import com.petika.app.data.SecureFile
import com.petika.app.data.SettingsStore
import com.petika.app.data.VaultJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import javax.crypto.SecretKey

private const val SECURE_FILE_NAME = "secure.txt"
private const val LOADING = "__loading__"

/** After this many consecutive fingerprint unlocks, the password is required once. */
private const val BIO_STREAK_LIMIT = 2

@Composable
fun SecureScreen() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    val scope = rememberCoroutineScope()

    val vaultUriStr by store.vaultUri.collectAsState(initial = LOADING)
    val wrapBio by store.secureWrapBio.collectAsState(initial = null)
    val bioStreak by store.secureBioStreak.collectAsState(initial = 0)

    var fileLoaded by remember { mutableStateOf(false) }
    var rawFile by remember { mutableStateOf<String?>(null) }
    var header by remember { mutableStateOf<SecureFile.Content?>(null) }
    var legacyConfigured by remember { mutableStateOf(false) }

    var dek by remember { mutableStateOf<SecretKey?>(null) }
    var notes by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var bioAutoPrompted by remember { mutableStateOf(false) }

    // Auto-lock on leaving the tab AND on backgrounding, per the policy (B-4c):
    // Immediately, or after 1 minute away. FLAG_SECURE blocks screenshots / recents
    // thumbnail while notes may be on screen (P1-3f).
    val autoLock by store.autoLock.collectAsState(initial = com.petika.app.data.AutoLock.IMMEDIATE)
    var backgroundedAt by remember { mutableStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, autoLock) {
        val activity = context as? android.app.Activity
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (autoLock == com.petika.app.data.AutoLock.IMMEDIATE) {
                        dek = null; bioAutoPrompted = false
                    } else {
                        backgroundedAt = System.currentTimeMillis()
                    }
                }
                Lifecycle.Event.ON_START -> {
                    if (autoLock == com.petika.app.data.AutoLock.AFTER_1_MIN &&
                        backgroundedAt > 0 &&
                        System.currentTimeMillis() - backgroundedAt > 60_000
                    ) {
                        dek = null; bioAutoPrompted = false
                    }
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dek = null
        }
    }

    LaunchedEffect(vaultUriStr) {
        if (vaultUriStr != LOADING && vaultUriStr != null) {
            rawFile = VaultJson.read(context, SECURE_FILE_NAME)
            header = SecureFile.parse(rawFile)
            legacyConfigured = header == null && store.secureSalt.first() != null
            fileLoaded = true
        } else if (vaultUriStr != LOADING) {
            fileLoaded = true
        }
    }

    val configured = header != null || legacyConfigured || !rawFile.isNullOrBlank()
    val passwordRequiredNow = wrapBio != null && bioStreak >= BIO_STREAK_LIMIT
    val bioAvailable = wrapBio != null && !passwordRequiredNow && canUseBiometrics(context)

    suspend fun decryptNotes(key: SecretKey): String {
        val payload = header?.data ?: rawFile?.trim() ?: return ""
        if (payload.isBlank()) return ""
        return withContext(Dispatchers.Default) {
            String(SecureCrypto.decrypt(key, SecureCrypto.fromBase64(payload)), Charsets.UTF_8)
        }
    }

    /** Re-encrypts and writes the whole self-contained file; updates state. */
    suspend fun persist(key: SecretKey, text: String, hint: String, salt: String, wrappedKey: String) {
        val dataB64 = withContext(Dispatchers.Default) {
            SecureCrypto.toBase64(SecureCrypto.encrypt(key, text.toByteArray(Charsets.UTF_8)))
        }
        val content = SecureFile.Content(salt, wrappedKey, hint.take(SecureFile.HINT_MAX_CHARS), dataB64)
        header = content
        rawFile = SecureFile.serialize(content)
        VaultJson.write(context, SECURE_FILE_NAME, rawFile!!)
    }

    fun startBioUnlock() {
        val activity = context as? FragmentActivity ?: return
        showBiometricPrompt(
            activity,
            onSuccess = {
                scope.launch {
                    busy = true
                    try {
                        val wrapped = store.secureWrapBio.first()
                            ?: throw Exception("Fingerprint not set up")
                        val key = SecureCrypto.unwrapDek(SecureCrypto.keystoreKey(), wrapped)
                        notes = decryptNotes(key)
                        dek = key
                        error = null
                        // Migrate a legacy file to the self-contained format now that we hold the key.
                        if (header == null) {
                            val salt = store.secureSalt.first()
                            val wrapPw = store.secureWrapPw.first()
                            if (salt != null && wrapPw != null) persist(key, notes, "", salt, wrapPw)
                        }
                        store.setSecureBioStreak(bioStreak + 1)
                    } catch (e: Exception) {
                        error = "Fingerprint unlock failed: ${e.message}"
                    }
                    busy = false
                }
            },
            onError = { msg -> error = msg }
        )
    }

    // Fingerprint-first: auto-open the prompt when arriving at the locked screen
    // (skipped on every 3rd unlock, when the password is deliberately required).
    LaunchedEffect(fileLoaded, configured, bioAvailable) {
        if (fileLoaded && configured && dek == null && bioAvailable && !bioAutoPrompted) {
            bioAutoPrompted = true
            startBioUnlock()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (dek != null) Icons.Filled.LockOpen else Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(8.dp))
            Text("Secure", style = MaterialTheme.typography.headlineMedium)
        }

        when {
            vaultUriStr == LOADING || !fileLoaded -> { /* still loading */ }

            vaultUriStr == null -> Card {
                Text(
                    "Your secure notes are stored encrypted as secure.txt in your vault " +
                        "folder. Set up the Vault tab first.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }

            !configured -> SetupPane(
                busy = busy,
                onCreate = { password, hint ->
                    busy = true
                    error = null
                    scope.launch {
                        val salt = SecureCrypto.randomSalt()
                        val newDek = SecureCrypto.randomKey()
                        val wrapped = withContext(Dispatchers.Default) {
                            val pwKey = SecureCrypto.deriveKey(password.toCharArray(), salt)
                            SecureCrypto.wrapDek(pwKey, newDek)
                        }
                        persist(newDek, "", hint, SecureCrypto.toBase64(salt), wrapped)
                        dek = newDek
                        notes = ""
                        busy = false
                    }
                }
            )

            dek == null -> UnlockPane(
                hint = header?.hint.orEmpty(),
                error = error,
                busy = busy,
                bioAvailable = bioAvailable,
                passwordRequiredNow = passwordRequiredNow,
                onUnlock = { password ->
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val h = header
                            val key: SecretKey
                            if (h != null) {
                                val pwKey = withContext(Dispatchers.Default) {
                                    SecureCrypto.deriveKey(
                                        password.toCharArray(), SecureCrypto.fromBase64(h.salt)
                                    )
                                }
                                key = SecureCrypto.unwrapDek(pwKey, h.wrappedKey)
                                notes = decryptNotes(key)
                            } else {
                                // Legacy v1: salt + wrapped key still in app storage.
                                val salt = store.secureSalt.first() ?: throw Exception("Not set up")
                                val wrapPw = store.secureWrapPw.first() ?: throw Exception("Not set up")
                                val pwKey = withContext(Dispatchers.Default) {
                                    SecureCrypto.deriveKey(
                                        password.toCharArray(), SecureCrypto.fromBase64(salt)
                                    )
                                }
                                key = SecureCrypto.unwrapDek(pwKey, wrapPw)
                                notes = decryptNotes(key)
                                persist(key, notes, "", salt, wrapPw) // migrate to v2
                            }
                            dek = key
                            store.setSecureBioStreak(0)
                        } catch (_: GeneralSecurityException) {
                            error = "Wrong password"
                        } catch (e: Exception) {
                            error = "Could not unlock: ${e.message}"
                        }
                        busy = false
                    }
                },
                onBiometric = { startBioUnlock() }
            )

            else -> EditorPane(
                content = notes,
                onContentChange = { notes = it },
                hint = header?.hint.orEmpty(),
                onHintChange = { newHint ->
                    val key = dek ?: return@EditorPane
                    val h = header ?: return@EditorPane
                    scope.launch { persist(key, notes, newHint, h.salt, h.wrappedKey) }
                },
                bioSupported = canUseBiometrics(context),
                bioEnabled = wrapBio != null,
                onToggleBio = { enable ->
                    scope.launch {
                        if (enable) {
                            val currentDek = dek ?: return@launch
                            store.setSecureWrapBio(
                                SecureCrypto.wrapDek(SecureCrypto.keystoreKey(), currentDek)
                            )
                        } else {
                            store.setSecureWrapBio(null)
                        }
                        store.setSecureBioStreak(0)
                    }
                },
                onSave = {
                    val key = dek ?: return@EditorPane
                    val h = header ?: return@EditorPane
                    busy = true
                    scope.launch {
                        persist(key, notes, h.hint, h.salt, h.wrappedKey)
                        busy = false
                    }
                },
                onChangePassword = { newPassword ->
                    val key = dek ?: return@EditorPane
                    val h = header ?: return@EditorPane
                    busy = true
                    scope.launch {
                        // Re-wrap the SAME data key under a new password + fresh salt, so the
                        // notes never need re-encrypting (P1-3d).
                        val newSalt = SecureCrypto.randomSalt()
                        val newWrapped = withContext(Dispatchers.Default) {
                            SecureCrypto.wrapDek(SecureCrypto.deriveKey(newPassword.toCharArray(), newSalt), key)
                        }
                        persist(key, notes, h.hint, SecureCrypto.toBase64(newSalt), newWrapped)
                        busy = false
                    }
                },
                onLock = { dek = null; bioAutoPrompted = false },
                busy = busy
            )
        }
    }
}

@Composable
private fun SetupPane(busy: Boolean, onCreate: (password: String, hint: String) -> Unit) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }

    Text(
        "First-time setup: choose a password of any length. Your notes are " +
            "encrypted with it and travel safely inside backups — but without the " +
            "password they cannot be recovered, so add a hint below.",
        style = MaterialTheme.typography.bodyMedium
    )

    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password (any length)") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = confirm,
        onValueChange = { confirm = it },
        label = { Text("Re-enter password") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        isError = confirm.isNotEmpty() && confirm != password,
        supportingText = {
            if (confirm.isNotEmpty() && confirm != password) Text("Does not match")
        },
        modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = hint,
        onValueChange = { if (it.length <= SecureFile.HINT_MAX_CHARS) hint = it },
        label = { Text("Password hint (optional)") },
        supportingText = {
            Text("${hint.length}/${SecureFile.HINT_MAX_CHARS} — shown on the lock screen; never write the password itself")
        },
        minLines = 2,
        modifier = Modifier.fillMaxWidth()
    )

    Button(
        onClick = { onCreate(password, hint.trim()) },
        enabled = password.isNotEmpty() && password == confirm && !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (busy) "Setting up…" else "Create")
    }
}

@Composable
private fun UnlockPane(
    hint: String,
    error: String?,
    busy: Boolean,
    bioAvailable: Boolean,
    passwordRequiredNow: Boolean,
    onUnlock: (String) -> Unit,
    onBiometric: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    var showHint by remember { mutableStateOf(false) }

    if (passwordRequiredNow) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer
            )
        ) {
            Text(
                "Fingerprint is paused for this unlock — enter your password so you " +
                    "don't forget it. (This happens every 3rd unlock.)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        visualTransformation = PasswordVisualTransformation(),
        singleLine = true,
        isError = error != null,
        supportingText = { error?.let { Text(it) } },
        modifier = Modifier.fillMaxWidth()
    )

    Button(
        onClick = { onUnlock(password); password = "" },
        enabled = password.isNotEmpty() && !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (busy) "Unlocking…" else "Unlock")
    }

    if (bioAvailable) {
        OutlinedButton(onClick = onBiometric, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Fingerprint, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Unlock with fingerprint")
        }
    }

    if (hint.isNotBlank()) {
        if (showHint) {
            Card {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Hint",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(hint, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            TextButton(onClick = { showHint = true }) { Text("Show password hint") }
        }
    }
}

@Composable
private fun EditorPane(
    content: String,
    onContentChange: (String) -> Unit,
    hint: String,
    onHintChange: (String) -> Unit,
    bioSupported: Boolean,
    bioEnabled: Boolean,
    onToggleBio: (Boolean) -> Unit,
    onSave: () -> Unit,
    onChangePassword: (String) -> Unit,
    onLock: () -> Unit,
    busy: Boolean
) {
    var showHintEditor by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }

    Text(
        "Stored encrypted as secure.txt in your vault. The file is self-contained: " +
            "restore it on any phone with your password.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    OutlinedTextField(
        value = content,
        onValueChange = onContentChange,
        label = { Text("Secure notes") },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp)
    )

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSave, enabled = !busy, modifier = Modifier.weight(1f)) {
            Text(if (busy) "Saving…" else "Save")
        }
        OutlinedButton(onClick = onLock, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Lock, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Lock")
        }
    }

    OutlinedButton(onClick = { showHintEditor = true }, modifier = Modifier.fillMaxWidth()) {
        Text(if (hint.isBlank()) "Add password hint" else "Edit password hint")
    }

    OutlinedButton(onClick = { showChangePassword = true }, modifier = Modifier.fillMaxWidth()) {
        Text("Change password")
    }

    if (bioSupported) {
        Card {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Fingerprint unlock")
                    Text(
                        "Password still required every 3rd unlock",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = bioEnabled, onCheckedChange = onToggleBio)
            }
        }
    }
    Spacer(Modifier.height(8.dp))

    if (showHintEditor) {
        var text by remember { mutableStateOf(hint) }
        AlertDialog(
            onDismissRequest = { showHintEditor = false },
            title = { Text("Password hint") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= SecureFile.HINT_MAX_CHARS) text = it },
                    label = { Text("Hint") },
                    supportingText = {
                        Text("${text.length}/${SecureFile.HINT_MAX_CHARS} — visible on the lock screen without unlocking, so never write the password itself")
                    },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onHintChange(text.trim())
                    showHintEditor = false
                }) { Text("Save hint") }
            },
            dismissButton = {
                TextButton(onClick = { showHintEditor = false }) { Text("Cancel") }
            }
        )
    }

    if (showChangePassword) {
        var newPw by remember { mutableStateOf("") }
        var confirmPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePassword = false },
            title = { Text("Change password") },
            text = {
                Column {
                    Text(
                        "Your notes stay the same — only the password that unlocks them changes.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it },
                        label = { Text("New password (any length)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPw,
                        onValueChange = { confirmPw = it },
                        label = { Text("Re-enter new password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = confirmPw.isNotEmpty() && confirmPw != newPw,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onChangePassword(newPw); showChangePassword = false },
                    enabled = newPw.isNotEmpty() && newPw == confirmPw && !busy
                ) { Text("Change") }
            },
            dismissButton = {
                TextButton(onClick = { showChangePassword = false }) { Text("Cancel") }
            }
        )
    }
}

private fun canUseBiometrics(context: android.content.Context): Boolean =
    BiometricManager.from(context).canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_WEAK
    ) == BiometricManager.BIOMETRIC_SUCCESS

private fun showBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onError(errString.toString())
                }
            }
        }
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Secure")
            .setNegativeButtonText("Use password")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
    )
}

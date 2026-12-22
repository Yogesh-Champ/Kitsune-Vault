/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.HiddenSpaceStorage
import mozilla.components.support.utils.PrivateVaultStorage
import org.mozilla.fenix.components.DevicePrivacyShield
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.home.AnimeNewsRepository
import org.mozilla.fenix.home.pocket.ui.AddNewsSourceDialog
import org.mozilla.fenix.home.pocket.ui.ManageNewsSourcesDialog
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.vault.OmniVaultActivity
import org.mozilla.fenix.vault.VaultLockManager

/**
 * Central, clean settings hub for all custom Kitsune Vault features:
 * Vault Lock (PIN/Biometric), Privacy Shield, Toolbar Auto-Hide, News Hub + Custom RSS Sources,
 * Hidden Space controls, and Storage shortcuts.
 */
class KitsuneVaultLabsFragment : Fragment(), SystemInsetsPaddedFragment {

    override fun onResume() {
        super.onResume()
        showToolbar("Kitsune Vault Labs")
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FirefoxTheme {
                    KitsuneVaultLabsScreen()
                }
            }
        }
    }
}

@Composable
private fun KitsuneVaultLabsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = context.components.settings
    val engine = context.components.core.engine
    val customSources by AnimeNewsRepository.customSourcesFlow.collectAsState()

    var vaultLockEnabled by remember { mutableStateOf(false) }
    var hasPin by remember { mutableStateOf(false) }
    var biometricEnabled by remember { mutableStateOf(false) }
    var canBiometric by remember { mutableStateOf(false) }

    var maskDevice by remember { mutableStateOf(false) }
    var dynamicToolbar by remember { mutableStateOf(true) }
    var animeNewsEnabled by remember { mutableStateOf(true) }
    var hasCustomWallpaper by remember { mutableStateOf(false) }

    var vaultBytes by remember { mutableLongStateOf(0L) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showPinDialog by remember { mutableStateOf(false) }
    var showClearHiddenDialog by remember { mutableStateOf(false) }
    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showManageSourcesDialog by remember { mutableStateOf(false) }

    fun refreshSnapshot() {
        scope.launch {
            val snap = withContext(Dispatchers.IO) {
                AnimeNewsRepository.getCustomSources(context)
                LabsSnapshot(
                    vaultLockEnabled = VaultLockManager.isLockEnabled(context),
                    hasPin = VaultLockManager.hasPin(context),
                    biometricEnabled = VaultLockManager.isBiometricEnabled(context),
                    canBiometric = VaultLockManager.canUseBiometric(context),
                    maskDevice = settings.maskDeviceIdentity,
                    dynamicToolbar = settings.isDynamicToolbarEnabled,
                    animeNewsEnabled = AnimeNewsRepository.isEnabled(context),
                    hasCustomWallpaper = HiddenSpaceStorage.hasCustomWallpaper(context, isHidden = false),
                    vaultBytes = dirSize(PrivateVaultStorage.getVaultDir(context)),
                    cacheBytes = dirSize(context.cacheDir),
                )
            }
            vaultLockEnabled = snap.vaultLockEnabled
            hasPin = snap.hasPin
            biometricEnabled = snap.biometricEnabled
            canBiometric = snap.canBiometric
            maskDevice = snap.maskDevice
            dynamicToolbar = snap.dynamicToolbar
            animeNewsEnabled = snap.animeNewsEnabled
            hasCustomWallpaper = snap.hasCustomWallpaper
            vaultBytes = snap.vaultBytes
            cacheBytes = snap.cacheBytes
        }
    }

    LaunchedEffect(Unit) {
        refreshSnapshot()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            statusBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            // 1. Private Vault Lock
            LabsCard(title = "Private Vault Lock") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lock Vault with PIN",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Require PIN (or Fingerprint) to open Private Vault. Auto-locks when you leave.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = vaultLockEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !hasPin) {
                                showPinDialog = true
                            } else {
                                scope.launch(Dispatchers.IO) {
                                    VaultLockManager.setLockEnabled(context, enable)
                                    val nowEnabled = VaultLockManager.isLockEnabled(context)
                                    withContext(Dispatchers.Main) {
                                        vaultLockEnabled = nowEnabled
                                        statusBanner = if (nowEnabled) "Vault Lock enabled" else "Vault Lock disabled"
                                    }
                                }
                            }
                        },
                    )
                }

                if (canBiometric && hasPin) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Unlock with Fingerprint",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(
                            checked = biometricEnabled,
                            onCheckedChange = {
                                biometricEnabled = it
                                scope.launch(Dispatchers.IO) {
                                    VaultLockManager.setBiometricEnabled(context, it)
                                }
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showPinDialog = true }) {
                        Text(if (hasPin) "Change PIN" else "Set PIN")
                    }
                    if (vaultLockEnabled) {
                        TextButton(onClick = {
                            VaultLockManager.lockNow()
                            statusBanner = "Vault locked"
                        }) {
                            Text("Lock Now")
                        }
                    }
                }
            }

            // 2. Privacy & Browsing
            LabsCard(title = "Privacy & Browsing") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hide phone model & fingerprint",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "WebRTC local-IP, battery, sensor, and baseline fingerprint shield (chat-compatible).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = maskDevice,
                        onCheckedChange = { enabled ->
                            maskDevice = enabled
                            scope.launch(Dispatchers.IO) {
                                settings.maskDeviceIdentity = enabled
                            }
                            DevicePrivacyShield.apply(engine, enabled)
                            context.components.useCases.sessionUseCases.reload()
                        },
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-hide address bar on scroll",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Gives more screen space while reading and scrolling.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = dynamicToolbar,
                        onCheckedChange = { enabled ->
                            dynamicToolbar = enabled
                            scope.launch(Dispatchers.IO) {
                                settings.isDynamicToolbarEnabled = enabled
                            }
                            statusBanner = "Address bar auto-hide ${if (enabled) "enabled" else "disabled"}"
                        },
                    )
                }
            }

            // 3. News Hub & Custom Sources
            LabsCard(title = "News Hub") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Show News button on Home",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Anime, Manga, Upcoming dates & your custom RSS / Atom sources.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = animeNewsEnabled,
                        onCheckedChange = { enabled ->
                            animeNewsEnabled = enabled
                            scope.launch(Dispatchers.IO) {
                                settings.showPocketRecommendationsFeature = false
                                AnimeNewsRepository.setEnabled(context, enabled)
                            }
                            statusBanner = "News button ${if (enabled) "shown" else "hidden"} on Home"
                        },
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showAddSourceDialog = true }) {
                        Text("+ Add Source")
                    }
                    TextButton(onClick = { showManageSourcesDialog = true }) {
                        Text("Manage (${customSources.size})")
                    }
                }
            }

            // 4. Hidden Space
            LabsCard(title = "Hidden Space") {
                Text(
                    text = "Open the Tabs Menu and swipe to Hidden to use your separate hidden browser.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { showClearHiddenDialog = true }) {
                    Text("Clear Hidden Space History")
                }
            }

            // 5. Storage & Quick Access
            LabsCard(title = "Storage & Shortcuts") {
                Text(
                    text = "Private Vault: ${PrivateVaultStorage.formatSize(vaultBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Browser Cache: ${PrivateVaultStorage.formatSize(cacheBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        context.startActivity(Intent(context, OmniVaultActivity::class.java))
                    }) {
                        Text("Open Vault")
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                context.cacheDir.listFiles()?.forEach { child ->
                                    runCatching { child.deleteRecursively() }
                                }
                            }
                            refreshSnapshot()
                            statusBanner = "Browser cache cleared"
                        }
                    }) {
                        Text("Clear Cache")
                    }
                }
                if (hasCustomWallpaper) {
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                HiddenSpaceStorage.clearCustomWallpaper(context, isHidden = false)
                            }
                            hasCustomWallpaper = false
                            statusBanner = "Home custom wallpaper reset"
                        }
                    }) {
                        Text("Reset Home Wallpaper", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showAddSourceDialog) {
        AddNewsSourceDialog(
            onDismiss = { showAddSourceDialog = false },
            onAdded = { added ->
                showAddSourceDialog = false
                statusBanner = "Added news source: ${added.name}"
            },
        )
    }

    if (showManageSourcesDialog) {
        ManageNewsSourcesDialog(
            sources = customSources,
            onDismiss = { showManageSourcesDialog = false },
            onAddNew = {
                showManageSourcesDialog = false
                showAddSourceDialog = true
            },
            onRemove = { id ->
                scope.launch {
                    AnimeNewsRepository.removeCustomSource(context, id)
                    statusBanner = "Removed news source"
                }
            },
        )
    }

    if (showClearHiddenDialog) {
        AlertDialog(
            onDismissRequest = { showClearHiddenDialog = false },
            title = { Text("Clear Hidden Space History?") },
            text = { Text("This clears only your Hidden Space history. Normal history and Private Vault files stay untouched.") },
            confirmButton = {
                Button(onClick = {
                    showClearHiddenDialog = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            HiddenSpaceStorage.clearHistory(context)
                        }
                        statusBanner = "Hidden Space history cleared"
                    }
                }) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHiddenDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showPinDialog) {
        var pinInput by remember { mutableStateOf("") }
        var pinConfirm by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(if (hasPin) "Change Vault PIN" else "Set Vault PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                        label = { Text("PIN (4–8 digits)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                    OutlinedTextField(
                        value = pinConfirm,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinConfirm = it },
                        label = { Text("Confirm PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    )
                    pinError?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        pinInput.length < 4 -> pinError = "Enter at least 4 digits"
                        pinInput != pinConfirm -> pinError = "PINs do not match"
                        else -> {
                            scope.launch(Dispatchers.IO) {
                                VaultLockManager.setPinAndEnable(context, pinInput)
                                withContext(Dispatchers.Main) {
                                    hasPin = true
                                    vaultLockEnabled = true
                                    showPinDialog = false
                                    statusBanner = "Vault PIN saved & lock enabled"
                                }
                            }
                        }
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun LabsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

private data class LabsSnapshot(
    val vaultLockEnabled: Boolean,
    val hasPin: Boolean,
    val biometricEnabled: Boolean,
    val canBiometric: Boolean,
    val maskDevice: Boolean,
    val dynamicToolbar: Boolean,
    val animeNewsEnabled: Boolean,
    val hasCustomWallpaper: Boolean,
    val vaultBytes: Long,
    val cacheBytes: Long,
)

private fun dirSize(dir: File): Long {
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

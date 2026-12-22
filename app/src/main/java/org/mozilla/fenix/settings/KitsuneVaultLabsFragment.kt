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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import mozilla.components.support.utils.PrivateVaultStorage
import org.mozilla.fenix.components.DevicePrivacyShield
import org.mozilla.fenix.components.TorProxyController
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.showToolbar
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.vault.OmniVaultActivity
import org.mozilla.fenix.vault.VaultLockManager

/**
 * Central control screen for all custom Kitsune Vault features:
 * Tor Mode (Orbot SOCKS5), Vault Lock (PIN/Biometric), Privacy Shield, Toolbar Auto-Hide,
 * and quick storage stats.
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

    var torEnabled by remember { mutableStateOf(TorProxyController.isEnabled(context)) }
    var torReachable by remember { mutableStateOf(false) }
    var orbotInstalled by remember { mutableStateOf(TorProxyController.isOrbotInstalled(context)) }

    var vaultLockEnabled by remember { mutableStateOf(VaultLockManager.isLockEnabled(context)) }
    var hasPin by remember { mutableStateOf(VaultLockManager.hasPin(context)) }
    var biometricEnabled by remember { mutableStateOf(VaultLockManager.isBiometricEnabled(context)) }
    val canBiometric = remember { VaultLockManager.canUseBiometric(context) }

    var maskDevice by remember { mutableStateOf(settings.maskDeviceIdentity) }
    var dynamicToolbar by remember { mutableStateOf(settings.isDynamicToolbarEnabled) }

    var vaultBytes by remember { mutableLongStateOf(0L) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var statusBanner by remember { mutableStateOf<String?>(null) }

    var showPinDialog by remember { mutableStateOf(false) }

    fun refreshStorageAndTor() {
        scope.launch {
            val (vBytes, cBytes, reachable, installed) = withContext(Dispatchers.IO) {
                val vault = dirSize(PrivateVaultStorage.getVaultDir(context))
                val cache = dirSize(context.cacheDir)
                val torOk = TorProxyController.isLocalTorReachable()
                val orb = TorProxyController.isOrbotInstalled(context)
                LabsSnapshot(vault, cache, torOk, orb)
            }
            vaultBytes = vBytes
            cacheBytes = cBytes
            torReachable = reachable
            orbotInstalled = installed
        }
    }

    LaunchedEffect(Unit) {
        refreshStorageAndTor()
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

            // 1. Tor Mode Card
            LabsCard(title = "Tor Mode (Orbot SOCKS5)") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Route traffic via Tor",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Uses local Orbot proxy (127.0.0.1:9050) with remote DNS and WebRTC blocked. Keeps APK lightweight (0 MB added).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = torEnabled,
                        onCheckedChange = { enabled ->
                            torEnabled = enabled
                            TorProxyController.setEnabled(context, engine, enabled)
                            refreshStorageAndTor()
                            statusBanner = if (enabled) {
                                if (torReachable) "Tor Mode ON — connected to 127.0.0.1:9050"
                                else "Tor Mode ON — start Orbot so pages can connect"
                            } else {
                                "Tor Mode OFF — direct connection restored"
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                val statusLabel = when {
                    !torEnabled -> "Status: Off"
                    torReachable -> "Status: Tor proxy active (127.0.0.1:9050)"
                    else -> "Status: Waiting for Orbot on port 9050"
                }
                val statusColor = when {
                    !torEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                    torReachable -> Color(0xFF10B981)
                    else -> Color(0xFFF59E0B)
                }
                Text(
                    text = statusLabel,
                    color = statusColor,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { TorProxyController.openOrInstallOrbot(context) }) {
                        Text(if (orbotInstalled) "Open Orbot" else "Get Orbot")
                    }
                    TextButton(onClick = { refreshStorageAndTor() }) {
                        Text("Check Status")
                    }
                }
            }

            // 2. Private Vault Lock Card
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
                            text = "Require PIN (or Fingerprint) to open Private Vault. Auto-locks when you leave the Vault.",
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
                                VaultLockManager.setLockEnabled(context, enable)
                                vaultLockEnabled = VaultLockManager.isLockEnabled(context)
                                statusBanner = if (vaultLockEnabled) "Vault Lock enabled" else "Vault Lock disabled"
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
                                VaultLockManager.setBiometricEnabled(context, it)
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

            // 3. Privacy & Feel Card
            LabsCard(title = "Privacy & Experience") {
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
                            settings.maskDeviceIdentity = enabled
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
                            text = "Hides the URL bar while scrolling web pages for more screen space.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = dynamicToolbar,
                        onCheckedChange = { enabled ->
                            dynamicToolbar = enabled
                            settings.isDynamicToolbarEnabled = enabled
                        },
                    )
                }
            }

            // 4. Storage Card
            LabsCard(title = "Storage & Quick Actions") {
                Text(
                    text = "Private Vault: ${PrivateVaultStorage.formatSize(vaultBytes)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "Browser Cache: ${PrivateVaultStorage.formatSize(cacheBytes)}",
                    style = MaterialTheme.typography.bodySmall,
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
                            refreshStorageAndTor()
                            statusBanner = "Browser cache cleared"
                        }
                    }) {
                        Text("Clear Cache")
                    }
                }
            }

            Text(
                text = "Tip: Open the Tabs Menu and swipe to Hidden to access the locked Hidden Space browser.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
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
                            VaultLockManager.setPinAndEnable(context, pinInput)
                            hasPin = true
                            vaultLockEnabled = true
                            showPinDialog = false
                            statusBanner = "Vault PIN saved & lock enabled"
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
    val vaultBytes: Long,
    val cacheBytes: Long,
    val torReachable: Boolean,
    val orbotInstalled: Boolean,
)

private fun dirSize(dir: File): Long {
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

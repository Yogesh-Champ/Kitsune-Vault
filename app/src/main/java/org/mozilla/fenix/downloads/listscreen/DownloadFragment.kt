/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.downloads.listscreen

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import androidx.lifecycle.viewModelScope
import androidx.navigation.fragment.findNavController
import java.io.File
import mozilla.components.lib.state.helpers.StoreProvider.Companion.fragmentStore
import mozilla.components.lib.state.helpers.StoreProvider.Companion.storeProvider
import mozilla.components.support.utils.DefaultDownloadFileUtils
import mozilla.components.support.utils.PrivateVaultStorage
import org.mozilla.fenix.BrowserDirection
import org.mozilla.fenix.HomeActivity
import org.mozilla.fenix.components.appstate.AppAction
import org.mozilla.fenix.components.appstate.SupportedMenuNotifications
import org.mozilla.fenix.compose.snackbar.Snackbar
import org.mozilla.fenix.compose.snackbar.SnackbarState
import org.mozilla.fenix.downloads.getCannotOpenFileErrorMessage
import org.mozilla.fenix.downloads.listscreen.di.DownloadUIMiddlewareProvider
import org.mozilla.fenix.downloads.listscreen.store.DownloadUIState
import org.mozilla.fenix.downloads.listscreen.store.DownloadUIStore
import org.mozilla.fenix.downloads.listscreen.store.FileItem
import org.mozilla.fenix.e2e.SystemInsetsPaddedFragment
import org.mozilla.fenix.ext.components
import org.mozilla.fenix.ext.hideToolbar
import org.mozilla.fenix.ext.requireComponents
import org.mozilla.fenix.settings.downloads.DownloadLocationManager
import org.mozilla.fenix.theme.FirefoxTheme
import org.mozilla.fenix.vault.OmniVaultActivity

/** Fragment for displaying and managing the downloads list and Private Vault. */
class DownloadFragment : Fragment(), SystemInsetsPaddedFragment {

    private var vaultRefreshTick by mutableIntStateOf(0)

    private val omniVaultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            vaultRefreshTick++
            if (result.resultCode == Activity.RESULT_OK) {
                val openUri = result.data?.getStringExtra(OmniVaultActivity.RESULT_OPEN_IN_TAB_URI)
                if (!openUri.isNullOrBlank()) {
                    openUrlInBrowserTab(openUri)
                }
            }
        }

    private val addVaultFilesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNullOrEmpty()) return@registerForActivityResult
            var imported = 0
            val ctx = context ?: return@registerForActivityResult
            uris.forEach { uri ->
                PrivateVaultStorage.importUriToVault(ctx, uri).onSuccess { imported++ }
            }
            vaultRefreshTick++
            view?.let { rootView ->
                val msg = if (imported > 0) {
                    "Added $imported file(s) to Private Vault"
                } else {
                    "Unable to import selected file(s)"
                }
                Snackbar.make(
                    snackBarParentView = rootView,
                    snackbarState = SnackbarState(message = msg),
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireContext()
            .applicationContext
            .components
            .appStore
            .dispatch(AppAction.MenuNotification.RemoveMenuNotification(SupportedMenuNotifications.Downloads))
    }

    private val downloadStore by
        fragmentStore(DownloadUIState.INITIAL) {
            DownloadUIStore(
                initialState = it,
                middleware =
                    DownloadUIMiddlewareProvider.provideMiddleware(
                        coroutineScope = storeProvider.viewModelScope,
                        applicationContext = requireContext().applicationContext,
                        navController = findNavController(),
                    ),
            )
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? = content {
        val ctx = requireContext()
        val vaultFiles = remember(vaultRefreshTick) { PrivateVaultStorage.listVaultFiles(ctx) }
        val totalSize = remember(vaultFiles) {
            PrivateVaultStorage.formatSize(vaultFiles.sumOf { it.length() })
        }
        val summary = "Hidden from Gallery • ${vaultFiles.size} file(s) • $totalSize"

        FirefoxTheme {
            DownloadsScreen(
                downloadsStore = downloadStore,
                onItemClick = { openItem(it) },
                vaultSummaryText = summary,
                onOpenOmniVault = {
                    omniVaultLauncher.launch(Intent(ctx, OmniVaultActivity::class.java))
                },
                onAddFilesToVault = {
                    addVaultFilesLauncher.launch(arrayOf("*/*"))
                },
                onSaveToGalleryClick = { saveItemToGallery(it) },
                onOpenInBrowserTabClick = { openFileInBrowserTab(it) },
            )
        }
    }

    private fun saveItemToGallery(item: FileItem) {
        val ctx = context ?: return
        val file = File(item.filePath)
        val rootView = view ?: return
        PrivateVaultStorage.exportToGalleryOrDownloads(ctx, file)
            .onSuccess {
                val mime = item.contentType.orEmpty()
                val msg = if (mime.startsWith("image/") || mime.startsWith("video/")) {
                    "Saved ${item.fileName} to Gallery"
                } else {
                    "Exported ${item.fileName} to public Downloads"
                }
                Snackbar.make(rootView, SnackbarState(message = msg)).show()
            }
            .onFailure {
                Snackbar.make(rootView, SnackbarState(message = "Failed to export ${item.fileName}")).show()
            }
    }

    private fun openFileInBrowserTab(item: FileItem) {
        val file = File(item.filePath)
        if (!file.exists()) {
            view?.let {
                Snackbar.make(it, SnackbarState(message = "File not found on disk")).show()
            }
            return
        }
        openUrlInBrowserTab(Uri.fromFile(file).toString())
    }

    @Suppress("DEPRECATION")
    private fun openUrlInBrowserTab(url: String) {
        (activity as? HomeActivity)?.openToBrowserAndLoad(
            searchTermOrURL = url,
            newTab = true,
            from = BrowserDirection.FromGlobal,
        )
    }

    private fun openItem(item: FileItem) {
        context?.let { ctx ->
            if (PrivateVaultStorage.isVaultDirectory(ctx, item.directoryPath)) {
                val targetFile = File(item.filePath)
                if (targetFile.isFile) {
                    val mime = PrivateVaultStorage.guessMimeType(targetFile)
                    if (mime.startsWith("image/") || mime.startsWith("video/")) {
                        val intent = Intent(ctx, OmniVaultActivity::class.java).apply {
                            putExtra(OmniVaultActivity.EXTRA_OPEN_PATH, targetFile.absolutePath)
                        }
                        omniVaultLauncher.launch(intent)
                        return
                    }
                }
            }
            val fileUtils =
                DefaultDownloadFileUtils(
                    context = requireContext(),
                    downloadLocation = {
                        DownloadLocationManager(
                                requireComponents.settings,
                                requireContext().contentResolver,
                            )
                            .defaultLocation
                    },
                )
            val canOpenFile =
                fileUtils.openFile(
                    fileName = item.fileName,
                    directoryPath = item.directoryPath,
                    contentType = item.contentType,
                )

            val rootView = view
            if (!canOpenFile && rootView != null) {
                val mime = item.contentType.orEmpty()
                if (mime.startsWith("image/") || mime.startsWith("video/") || mime == "application/pdf" || mime.startsWith("text/")) {
                    openFileInBrowserTab(item)
                    return
                }
                Snackbar.make(
                        snackBarParentView = rootView,
                        snackbarState =
                            SnackbarState(
                                message =
                                    getCannotOpenFileErrorMessage(
                                        context = ctx,
                                        filePath = item.filePath,
                                    )
                            ),
                    )
                    .show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        vaultRefreshTick++
        hideToolbar()
    }
}

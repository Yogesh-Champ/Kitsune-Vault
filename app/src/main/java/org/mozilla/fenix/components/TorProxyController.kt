/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.InetSocketAddress
import java.net.Socket
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.preferences.SetBrowserPreference
import mozilla.components.support.base.log.logger.Logger

/**
 * Routes GeckoView traffic and DNS through a local Tor/Orbot SOCKS5 proxy (127.0.0.1:9050)
 * without bundling a heavy libtor.so binary inside the APK.
 */
object TorProxyController {
    private val logger = Logger("TorProxyController")
    private const val PREFS_NAME = "kitsune_vault_labs_prefs"
    private const val KEY_TOR_ENABLED = "tor_mode_enabled"
    const val ORBOT_PACKAGE = "org.torproject.android"
    const val TOR_SOCKS_HOST = "127.0.0.1"
    const val TOR_SOCKS_PORT = 9050

    private val PROXY_PREF_KEYS = listOf(
        "network.proxy.type",
        "network.proxy.socks",
        "network.proxy.socks_port",
        "network.proxy.socks_version",
        "network.proxy.socks_remote_dns",
        "network.proxy.no_proxies_on",
        "media.peerconnection.enabled",
    )

    fun isEnabled(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_TOR_ENABLED, false)

    fun setEnabled(context: Context, engine: Engine, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TOR_ENABLED, enabled)
            .apply()
        apply(engine, enabled)
    }

    fun applyAsync(context: Context, engine: Engine) {
        val enabled = isEnabled(context)
        if (!enabled) return
        Handler(Looper.getMainLooper()).post {
            apply(engine, true)
        }
    }

    @OptIn(ExperimentalAndroidComponentsApi::class)
    fun apply(engine: Engine, enabled: Boolean) {
        if (enabled) {
            val prefs = listOf(
                SetBrowserPreference.setIntPref("network.proxy.type", 1, Branch.USER),
                SetBrowserPreference.setStringPref("network.proxy.socks", TOR_SOCKS_HOST, Branch.USER),
                SetBrowserPreference.setIntPref("network.proxy.socks_port", TOR_SOCKS_PORT, Branch.USER),
                SetBrowserPreference.setIntPref("network.proxy.socks_version", 5, Branch.USER),
                SetBrowserPreference.setBoolPref("network.proxy.socks_remote_dns", true, Branch.USER),
                SetBrowserPreference.setStringPref("network.proxy.no_proxies_on", "", Branch.USER),
                SetBrowserPreference.setBoolPref("media.peerconnection.enabled", false, Branch.USER),
            )
            engine.setBrowserPrefs(
                prefs = prefs,
                onSuccess = { logger.info("Tor SOCKS5 proxy enabled ($TOR_SOCKS_HOST:$TOR_SOCKS_PORT)") },
                onError = { logger.warn("Failed to enable Tor proxy prefs", it) },
            )
        } else {
            PROXY_PREF_KEYS.forEach { key ->
                engine.clearBrowserUserPref(
                    pref = key,
                    onSuccess = {},
                    onError = { logger.warn("Failed to clear proxy pref $key", it) },
                )
            }
        }
    }

    /** Must be called off the main thread. Checks whether Orbot/local Tor is listening on port 9050. */
    fun isLocalTorReachable(timeoutMs: Int = 500): Boolean {
        return runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(TOR_SOCKS_HOST, TOR_SOCKS_PORT), timeoutMs)
                true
            }
        }.getOrDefault(false)
    }

    fun isOrbotInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(ORBOT_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun openOrInstallOrbot(context: Context): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(ORBOT_PACKAGE)
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching {
                context.startActivity(launchIntent)
                true
            }.getOrDefault(false)
        }
        val websiteIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://orbot.app/")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(websiteIntent)
            true
        }.getOrDefault(false)
    }
}

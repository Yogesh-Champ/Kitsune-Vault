/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.components

import android.os.Handler
import android.os.Looper
import mozilla.components.ExperimentalAndroidComponentsApi
import mozilla.components.concept.engine.Engine
import mozilla.components.concept.engine.preferences.Branch
import mozilla.components.concept.engine.preferences.SetBrowserPreference
import mozilla.components.support.base.log.logger.Logger

/**
 * Masks hardware, sensor, battery, WebRTC local-IP, and baseline browser fingerprints in GeckoView
 * without enabling strict resistFingerprinting timezone/timer clamping that breaks real-time web
 * chats (e.g. Instagram Direct, WhatsApp Web, Telegram Web).
 */
object DevicePrivacyShield {
    private val logger = Logger("DevicePrivacyShield")

    private val COMPAT_CLEAR_PREF_KEYS = listOf(
        "privacy.resistFingerprinting",
        "privacy.resistFingerprinting.letterboxing",
        "beacon.enabled",
    )

    private val ALL_PREF_KEYS = COMPAT_CLEAR_PREF_KEYS + listOf(
        "media.peerconnection.ice.default_address_only",
        "dom.battery.enabled",
        "device.sensors.enabled",
    )

    fun applyAsync(engine: Engine, enabled: Boolean) {
        Handler(Looper.getMainLooper()).post {
            apply(engine, enabled)
        }
    }

    @OptIn(ExperimentalAndroidComponentsApi::class)
    fun apply(engine: Engine, enabled: Boolean) {
        runCatching {
            engine.settings.fingerprintingProtection = false
            engine.settings.fingerprintingProtectionPrivateBrowsing = false
            engine.settings.baselineFingerprintingProtection = enabled
            engine.settings.fdlibmMathEnabled = false
            engine.settings.globalPrivacyControlEnabled = enabled
        }

        // Always clear legacy resistFingerprinting / beacon overrides from v1.0.5-v1.0.7
        // so messaging/chat sites keep valid timestamps, WebSockets, and sendBeacon.
        val keysToClear = if (enabled) COMPAT_CLEAR_PREF_KEYS else ALL_PREF_KEYS
        keysToClear.forEach { key ->
            engine.clearBrowserUserPref(
                pref = key,
                onSuccess = {},
                onError = { logger.warn("Failed to clear pref $key", it) },
            )
        }

        if (enabled) {
            val prefs = listOf(
                SetBrowserPreference.setBoolPref("media.peerconnection.ice.default_address_only", true, Branch.USER),
                SetBrowserPreference.setBoolPref("dom.battery.enabled", false, Branch.USER),
                SetBrowserPreference.setBoolPref("device.sensors.enabled", false, Branch.USER),
            )
            engine.setBrowserPrefs(
                prefs = prefs,
                onSuccess = { logger.debug("Device privacy shield enabled (chat-compatible)") },
                onError = { logger.warn("Failed to apply device shield prefs", it) },
            )
        }
    }
}

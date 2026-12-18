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
 * Masks hardware, OS, GPU, battery, sensor, timezone, and browser fingerprints in GeckoView
 * so websites cannot identify which phone model you are using.
 */
object DevicePrivacyShield {
    private val logger = Logger("DevicePrivacyShield")

    private val PREF_KEYS = listOf(
        "privacy.resistFingerprinting",
        "privacy.resistFingerprinting.letterboxing",
        "media.peerconnection.ice.default_address_only",
        "dom.battery.enabled",
        "device.sensors.enabled",
        "beacon.enabled",
    )

    fun applyAsync(engine: Engine, enabled: Boolean) {
        Handler(Looper.getMainLooper()).post {
            apply(engine, enabled)
        }
    }

    @OptIn(ExperimentalAndroidComponentsApi::class)
    fun apply(engine: Engine, enabled: Boolean) {
        runCatching {
            engine.settings.fingerprintingProtection = enabled
            engine.settings.fingerprintingProtectionPrivateBrowsing = enabled
            engine.settings.baselineFingerprintingProtection = enabled
            engine.settings.fdlibmMathEnabled = enabled
            engine.settings.globalPrivacyControlEnabled = enabled
        }

        if (enabled) {
            val prefs = listOf(
                SetBrowserPreference.setBoolPref("privacy.resistFingerprinting", true, Branch.USER),
                SetBrowserPreference.setBoolPref("privacy.resistFingerprinting.letterboxing", false, Branch.USER),
                SetBrowserPreference.setBoolPref("media.peerconnection.ice.default_address_only", true, Branch.USER),
                SetBrowserPreference.setBoolPref("dom.battery.enabled", false, Branch.USER),
                SetBrowserPreference.setBoolPref("device.sensors.enabled", false, Branch.USER),
                SetBrowserPreference.setBoolPref("beacon.enabled", false, Branch.USER),
            )
            engine.setBrowserPrefs(
                prefs = prefs,
                onSuccess = { logger.debug("Device privacy shield enabled") },
                onError = { logger.warn("Failed to apply device shield prefs", it) },
            )
        } else {
            PREF_KEYS.forEach { key ->
                engine.clearBrowserUserPref(
                    pref = key,
                    onSuccess = {},
                    onError = { logger.warn("Failed to clear pref $key", it) },
                )
            }
        }
    }
}

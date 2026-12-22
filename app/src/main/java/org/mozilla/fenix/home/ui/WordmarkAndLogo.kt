/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.mozilla.fenix.R
import org.mozilla.fenix.home.ui.HomepageTestTag.HOMEPAGE_WORDMARK_LOGO
import org.mozilla.fenix.home.ui.HomepageTestTag.HOMEPAGE_WORDMARK_TEXT

/** Semantic property for accessing a Composable item's current resource property. */
internal val ResourceId = SemanticsPropertyKey<Int>("ResourceId")
internal var SemanticsPropertyReceiver.resourceId by ResourceId

private val LOGO_HEIGHT = 42.dp
private val LOGO_PADDING = 10.dp

/**
 * The Kitsune Vault logo followed by the Kitsune Vault wordmark on the Home tab.
 */
@Composable
internal fun WordmarkAndLogo(
    wordmarkTextColor: Color?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Logo()
        Wordmark(wordmarkTextColor)
    }
}

@Composable
internal fun Logo() {
    val hasCustomWp = LocalHasCustomWallpaper.current
    val logoImage: @Composable () -> Unit = {
        Image(
            modifier =
                Modifier.height(LOGO_HEIGHT)
                    .semantics {
                        testTagsAsResourceId = true
                        testTag = HOMEPAGE_WORDMARK_LOGO
                        resourceId = R.attr.fenixWordmarkLogo
                    },
            painter = painterResource(getAttr(R.attr.fenixWordmarkLogo)),
            contentDescription = null,
        )
    }
    if (hasCustomWp) {
        Box(
            modifier = Modifier
                .padding(end = LOGO_PADDING)
                .shadow(elevation = 10.dp, shape = CircleShape)
                .background(color = Color(0x6612111E), shape = CircleShape)
                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)), shape = CircleShape)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            logoImage()
        }
    } else {
        Box(modifier = Modifier.padding(end = LOGO_PADDING)) {
            logoImage()
        }
    }
}

@Composable
internal fun Wordmark(color: Color?) {
    val hasCustomWp = LocalHasCustomWallpaper.current
    Text(
        text = stringResource(R.string.app_name),
        color = if (hasCustomWp) Color.White else (color ?: MaterialTheme.colorScheme.onBackground),
        style = TextStyle(
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.3).sp,
            shadow = if (hasCustomWp) {
                Shadow(
                    color = Color.Black.copy(alpha = 0.85f),
                    offset = Offset(0f, 3f),
                    blurRadius = 10f,
                )
            } else {
                null
            },
        ),
        modifier =
            Modifier.semantics {
                testTagsAsResourceId = true
                testTag = HOMEPAGE_WORDMARK_TEXT
            },
    )
}

/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.topsites.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import mozilla.components.ui.icons.R as iconsR
import org.mozilla.fenix.R
import org.mozilla.fenix.home.topsites.TopSiteColors
import org.mozilla.fenix.home.topsites.TopSiteItemLayout
import org.mozilla.fenix.home.topsites.TopSitesTestTag
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import org.mozilla.fenix.home.ui.LocalHasCustomWallpaper
import org.mozilla.fenix.theme.FirefoxTheme

@Composable
internal fun AddShortcutItem(
    topSiteColors: TopSiteColors,
    onClick: () -> Unit,
    itemLayout: TopSiteItemLayout = TopSiteItemLayout.sizes(),
) {
    Box(
        modifier =
            Modifier.semantics {
                    testTagsAsResourceId = true
                }
                .testTag(TopSitesTestTag.ADD_SHORTCUT_ROOT)
    ) {
        Column(
            modifier =
                Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null, // Prevents onClick press/ripple animation
                        role = Role.Button,
                        onClick = onClick,
                    )
                    .width(itemLayout.itemWidth),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(4.dp))

            Card(
                modifier = Modifier.size(itemLayout.faviconCardSize),
                shape = CircleShape,
                border = if (LocalHasCustomWallpaper.current) BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)) else null,
                colors = CardDefaults.cardColors(containerColor = topSiteColors.faviconCardBackgroundColor),
                elevation = CardDefaults.cardElevation(
                    defaultElevation = if (LocalHasCustomWallpaper.current) 12.dp else 6.dp,
                ),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconsR.drawable.mozac_ic_plus_24),
                        contentDescription = null,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.width(itemLayout.itemWidth),
                horizontalArrangement = Arrangement.Absolute.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier =
                        Modifier.semantics {
                                testTagsAsResourceId = true
                            }
                            .testTag(TopSitesTestTag.ADD_SHORTCUT_TITLE),
                    text = stringResource(R.string.homepage_shortcuts_add_shortcut),
                    color = if (LocalHasCustomWallpaper.current) Color.White else topSiteColors.titleTextColor,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    style = FirefoxTheme.typography.caption.copy(
                        fontWeight = FontWeight.W700,
                        shadow = if (LocalHasCustomWallpaper.current) {
                            Shadow(
                                color = Color.Black.copy(alpha = 0.92f),
                                offset = Offset(0f, 2f),
                                blurRadius = 8f,
                            )
                        } else {
                            null
                        },
                    ),
                )
            }
        }
    }
}

@Composable
@PreviewLightDark
private fun AddShortcutItemPreview() {
    FirefoxTheme {
        Surface {
            AddShortcutItem(
                topSiteColors = TopSiteColors.colors(),
                onClick = {},
            )
        }
    }
}

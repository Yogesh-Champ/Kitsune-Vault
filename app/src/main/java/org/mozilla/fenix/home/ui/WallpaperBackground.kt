/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix.home.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mozilla.components.support.utils.HiddenSpaceStorage
import org.mozilla.fenix.R
import org.mozilla.fenix.wallpapers.Wallpaper

/**
 * Renders the user's custom gallery wallpaper if set, or the active built-in [Wallpaper] / gradient.
 */
@Composable
fun WallpaperBackground(
    wallpaper: Wallpaper,
    loadBitmap: suspend (Wallpaper, Int) -> Bitmap?,
    onLoadFailed: () -> Unit = {},
) {
    val context = LocalContext.current
    val customVersion by HiddenSpaceStorage.normalWallpaperVersionFlow.collectAsState()
    var customBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(customVersion) {
        customBitmap = withContext(Dispatchers.IO) {
            val file = HiddenSpaceStorage.getCustomWallpaperFile(context, isHidden = false)
            if (file.exists() && file.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            } else {
                null
            }
        }
    }

    customBitmap?.let { custom ->
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                bitmap = custom.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.40f),
                                Color.Black.copy(alpha = 0.22f),
                                Color.Black.copy(alpha = 0.56f),
                            ),
                        ),
                    ),
            )
        }
        return
    }

    if (wallpaper.name == Wallpaper.EDGE_TO_EDGE) {
        EdgeToEdgeGradient()
        return
    }

    val orientation = LocalConfiguration.current.orientation
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(wallpaper.name, orientation) {
        bitmap =
            if (Wallpaper.isLocalWallpaper(wallpaper.name)) {
                null
            } else {
                loadBitmap(wallpaper, orientation).also { result ->
                    if (result == null) onLoadFailed()
                }
            }
    }

    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            alignment = Alignment.BottomStart,
        )
    }
}

@Composable
private fun EdgeToEdgeGradient() {
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(
                    brush =
                        Brush.verticalGradient(
                            colors =
                                listOf(
                                    colorResource(R.color.homepage_edge_to_edge_gradient_start),
                                    colorResource(R.color.homepage_edge_to_edge_gradient_end),
                                )
                        )
                )
                .testTag(HomepageTestTag.HOMEPAGE_EDGE_TO_EDGE_GRADIENT)
    )
}

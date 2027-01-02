/*
 * Copyright (c) 2027 Vsevolod Hulchuk.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.model3d

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.model3d.Model3dParser
import io.element.android.libraries.model3d.Model3dScene
import io.element.android.libraries.model3d.Model3dViewer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A point cloud or 3D model, to turn around. */
@Composable
internal fun Model3dFileView(uri: Uri?, kind: String, isDisplayed: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scene by produceState<Result<Model3dScene>?>(null, uri) {
        value = uri?.let {
            withContext(Dispatchers.Default) {
                runCatchingExceptions {
                    val bytes = context.contentResolver.openInputStream(uri).use { requireNotNull(it) { "The file is gone" }.readBytes() }
                    Model3dScene(Model3dParser.parse(bytes, kind))
                }
            }
        }
    }
    Box(modifier = modifier.fillMaxSize().background(Color(Model3dScene.BACKGROUND)), contentAlignment = Alignment.Center) {
        val result = scene
        when {
            result == null -> CircularProgressIndicator(color = Color.White)
            result.isFailure -> Text("This file can't be shown: ${result.exceptionOrNull()?.message}", color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
            else -> {
                val shown = result.getOrThrow()
                // Only the page in view, as each takes its own part of the graphics chip.
                if (isDisplayed) Model3dViewer(scene = shown, modifier = Modifier.fillMaxSize())
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(shown.model.description, color = Color.White, style = ElementTheme.typography.fontBodyMdRegular)
                    Text("Drag to turn, pinch to zoom, two fingers to move", color = Color.White.copy(alpha = 0.7f), style = ElementTheme.typography.fontBodySmRegular)
                }
            }
        }
    }
}

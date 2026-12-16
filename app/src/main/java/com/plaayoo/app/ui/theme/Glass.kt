package com.plaayoo.app.ui.theme

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.plaayoo.app.data.Prefs

/** True when the "Glass theme" switch in Settings is on. */
@Composable
fun glassEnabled(): Boolean {
    val s by Prefs.settings.collectAsStateWithLifecycle()
    return s.glassTheme
}

/**
 * Every popup in the app. Glass mode: a translucent panel with a frosted top edge and, on
 * Android 12+, a blur of everything behind it. Insets are fixed (not tied to the transient
 * system bars), so dragging the sheet to the top no longer makes it jitter.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    /** Off in the player, so the video stays visible while adjusting subtitles, EQ, etc. */
    blurBehind: Boolean = true,
    maxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = glassEnabled()
    val cs = MaterialTheme.colorScheme
    val shape = BottomSheetDefaults.ExpandedShape
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = maxWidth,
        shape = shape,
        containerColor = if (glass) cs.surfaceContainerLow.copy(alpha = if (blurBehind) 0.55f else 0.82f) else cs.surfaceContainerLow,
        // Explicit: a translucent container matches no theme colour, so text would default to black.
        contentColor = cs.onSurface,
        tonalElevation = 0.dp,
        scrimColor = if (glass) Color.Black.copy(alpha = 0.20f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        modifier = if (glass) Modifier.border(1.dp, glassEdge(), shape) else Modifier,
    ) {
        if (glass && blurBehind) BlurBehindWindow()
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (glass) Modifier.background(glassSheen()) else Modifier)
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom))
                .padding(bottom = 12.dp)
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

@Composable
private fun glassEdge() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)

@Composable
private fun glassSheen() = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.02f), Color.Transparent)
)

/** Real backdrop blur for the sheet's own window (Android 12+, when the device allows it). */
@Composable
private fun BlurBehindWindow() {
    if (Build.VERSION.SDK_INT < 31) return
    val view = LocalView.current
    DisposableEffect(view) {
        val window = generateSequence(view.parent) { it.parent }
            .filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        val wm = view.context.getSystemService(WindowManager::class.java)
        if (window != null && wm?.isCrossWindowBlurEnabled == true) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.apply { blurBehindRadius = 48 }
        }
        onDispose {}
    }
}

/** Player overlays (seek/volume HUDs, notices, lock button): frosted in glass mode, solid otherwise. */
fun Modifier.overlaySurface(shape: Shape, glass: Boolean): Modifier =
    if (glass) {
        this.background(Color.Black.copy(alpha = 0.30f), shape)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))), shape)
            .border(1.dp, Color.White.copy(alpha = 0.22f), shape)
    } else {
        this.background(Color.Black.copy(alpha = 0.66f), shape)
    }


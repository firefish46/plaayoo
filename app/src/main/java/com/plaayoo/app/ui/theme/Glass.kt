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
import androidx.compose.ui.draw.blur
import kotlinx.coroutines.flow.MutableStateFlow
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

/** How many sheets are open; the library screen blurs itself behind them (glass mode). */
object SheetBlur {
    val open = MutableStateFlow(0)
}

/** In-app blur works on Android 12+ on every phone (cross-window blur is often disabled by OEMs). */
val canBlur: Boolean get() = Build.VERSION.SDK_INT >= 31

/**
 * Every popup in the app. Glass mode: a translucent panel over a blurred app (Android 12+);
 * without blur it stays nearly opaque so text is always readable. Insets are fixed (not
 * tied to the transient system bars), so dragging the sheet to the top doesn't jitter.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppSheet(
    onDismiss: () -> Unit,
    /** False in the player: the video (a SurfaceView) can't be blurred, so the sheet stays denser. */
    blurBehind: Boolean = true,
    maxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = glassEnabled()
    val cs = MaterialTheme.colorScheme
    if (glass && blurBehind) {
        DisposableEffect(Unit) {
            SheetBlur.open.value++
            onDispose { SheetBlur.open.value-- }
        }
    }
    val alpha = when {
        !glass -> 1f
        !blurBehind -> 0.84f
        canBlur -> 0.70f
        else -> 0.95f
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = maxWidth,
        containerColor = cs.surfaceContainerLow.copy(alpha = alpha),
        // Explicit: a translucent container matches no theme colour, so text would default to black.
        contentColor = cs.onSurface,
        tonalElevation = 0.dp,
        scrimColor = if (glass) Color.Black.copy(alpha = if (blurBehind) 0.12f else 0.25f) else BottomSheetDefaults.ScrimColor,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.only(WindowInsetsSides.Bottom))
                .padding(bottom = 12.dp)
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

/** Blur applied to the app's own screen while a glass sheet is open. */
@Composable
fun Modifier.blurBehindSheets(): Modifier {
    val open by SheetBlur.open.collectAsStateWithLifecycle()
    val radius by androidx.compose.animation.core.animateDpAsState(
        if (open > 0 && canBlur) 22.dp else 0.dp, label = "sheetBlur",
    )
    return if (radius > 0.dp) this.blur(radius) else this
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


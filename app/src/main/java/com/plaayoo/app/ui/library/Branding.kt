package com.plaayoo.app.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.plaayoo.app.BuildConfig
import com.plaayoo.app.R
import com.plaayoo.app.data.FolderIconStyle
import com.plaayoo.app.ui.theme.Accent
import com.plaayoo.app.ui.theme.PlayfulIcon
import com.plaayoo.app.ui.theme.PlayfulIconCanvas

/** The plaayoo wordmark; ink follows light/dark mode, the "oo" eyes stay lime. */
@Composable
fun PlaayooLogo(height: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(R.drawable.plaayoo_logo), "plaayoo",
        modifier.height(height).width(height * (108.63f / 19.66f)),
    )
}

/** Folder icon in the style chosen in Settings → Appearance. */
@Composable
fun FolderIcon(style: FolderIconStyle, size: Dp = 52.dp) {
    when (style) {
        FolderIconStyle.PLAAYOO -> Image(painterResource(R.drawable.folder_plaayoo), null, Modifier.size(size).padding(size * 0.04f))
        FolderIconStyle.OUTLINE -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            PlayfulIconCanvas(PlayfulIcon.FOLDER, MaterialTheme.colorScheme.onSurface, MaterialTheme.colorScheme.primary, 1f, size * 0.74f)
        }
        FolderIconStyle.CLASSIC -> Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.27f)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size * 0.58f))
        }
    }
}

/** Tiny white folder mark for the badge on grid thumbnails. */
@Composable
fun FolderBadgeIcon(style: FolderIconStyle) {
    if (style == FolderIconStyle.CLASSIC) Icon(Icons.Rounded.Folder, null, Modifier.size(12.dp), tint = Color.White)
    else PlayfulIconCanvas(PlayfulIcon.FOLDER, Color.White, Accent, 1f, 12.dp)
}

/** "plaayoo by Firefish softwares." — shown at the bottom of Help. */
@Composable
fun DeveloperCredit(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.app_icon_full), null, Modifier.size(72.dp))
        Spacer(Modifier.height(12.dp))
        PlaayooLogo(22.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            "version ${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Text("by", style = MaterialTheme.typography.titleMedium, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Image(painterResource(R.drawable.firefish_logo), "Firefish softwares", Modifier.width(150.dp))
    }
}

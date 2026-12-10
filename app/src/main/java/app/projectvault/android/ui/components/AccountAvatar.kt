package app.projectvault.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import app.projectvault.android.ui.theme.AvatarPalette
import app.projectvault.android.vault.Account

/**
 * Letter icon (spec §2.1 "service icon"). Logos would need downloading, and the app has no internet
 * access, so it's the first letter on a colour the user picks. Decorative for screen readers: the name is read instead.
 */
@Composable
fun AccountAvatar(title: String, colour: Int, modifier: Modifier = Modifier) {
    val letter = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    Box(
        modifier.size(40.dp).background(AvatarPalette[colour.coerceIn(0, Account.COLOUR_COUNT - 1)], CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

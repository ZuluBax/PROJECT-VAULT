package app.projectvault.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.projectvault.android.vault.PasswordStrength

/** Live strength feedback as the user types a new master/backup password. Nudges toward passphrases. */
@Composable
fun PasswordStrengthMeter(password: CharSequence, modifier: Modifier = Modifier) {
    if (password.isEmpty()) return
    val a = PasswordStrength.evaluate(password)
    val (label, fraction, color) = when (a.strength) {
        PasswordStrength.Strength.VERY_WEAK -> Triple("Very weak", 0.1f, Color(0xFFB3261E))
        PasswordStrength.Strength.WEAK -> Triple("Weak", 0.3f, Color(0xFFB3261E))
        PasswordStrength.Strength.FAIR -> Triple("Fair", 0.55f, Color(0xFF8D4E00))
        PasswordStrength.Strength.GOOD -> Triple("Good", 0.8f, Color(0xFF2E7D32))
        PasswordStrength.Strength.STRONG -> Triple("Strong", 1f, Color(0xFF2E7D32))
    }
    Column(modifier.fillMaxWidth().semantics { contentDescription = "Password strength: $label" }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        LinearProgressIndicator(progress = { fraction }, color = color, modifier = Modifier.fillMaxWidth().testTag("strength-bar"))
        Text("Strength: $label", style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.Medium)
        a.reasons.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (a.reasons.isEmpty() && a.strength <= PasswordStrength.Strength.FAIR) {
            Text("Tip: a few random, unrelated words make a strong, memorable password.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

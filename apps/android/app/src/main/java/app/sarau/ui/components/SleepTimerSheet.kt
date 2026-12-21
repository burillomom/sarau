package app.sarau.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.sarau.model.SleepTimer
import app.sarau.model.SleepTimerMode

fun formatSleepTimerBadge(timer: SleepTimer?, nowMs: Long): String? {
    if (timer == null) return null
    return when (timer.mode) {
        SleepTimerMode.END_OF_ALBUM -> "Álbum"
        SleepTimerMode.AFTER_MS -> {
            val end = timer.endsAtMs ?: return null
            val sec = ((end - nowMs).coerceAtLeast(0L) + 999L) / 1000L
            "${sec / 60}:${"%02d".format(sec % 60)}"
        }
    }
}

@Composable
fun SleepTimerDialog(
    current: SleepTimer?,
    onSelect: (SleepTimer?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Sleep Timer",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                listOf(15, 30, 45, 60).forEach { mins ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(
                                    SleepTimer(
                                        mode = SleepTimerMode.AFTER_MS,
                                        endsAtMs = System.currentTimeMillis() + mins * 60_000L,
                                    ),
                                )
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("$mins minutos", style = MaterialTheme.typography.bodyLarge)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSelect(SleepTimer(mode = SleepTimerMode.END_OF_ALBUM))
                            onDismiss()
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Fim do álbum atual", style = MaterialTheme.typography.bodyLarge)
                }
                if (current != null) {
                    TextButton(
                        onClick = {
                            onSelect(null)
                            onDismiss()
                        },
                        modifier = Modifier.align(Alignment.End),
                    ) {
                        Text("Desativar timer", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

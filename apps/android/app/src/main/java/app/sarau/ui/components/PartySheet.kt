package app.sarau.ui.components

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.sarau.model.PartyStatus
import app.sarau.model.QrMatrix
import app.sarau.playback.SarauAppContainer
import app.sarau.ui.theme.LocalSarauColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PartyDialog(
    container: SarauAppContainer,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalSarauColors.current
    val cfg = container.config.value

    var status by remember { mutableStateOf<PartyStatus?>(null) }
    var baseUrl by remember { mutableStateOf(cfg.hubUrl) }
    var matrix by remember { mutableStateOf<QrMatrix?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cfg.hubUrl) {
        while (true) {
            runCatching { container.api.getPartyStatus(cfg) }
                .onSuccess {
                    status = it
                    container.setPartyStatus(it)
                }
                .onFailure { error = it.message }
            delay(3500)
        }
    }

    val guestUrl = remember(baseUrl, status?.active, status?.guestPath) {
        val path = status?.guestPath
        if (status?.active == true && !path.isNullOrBlank()) {
            baseUrl.trim().trimEnd('/') + path
        } else {
            ""
        }
    }

    LaunchedEffect(guestUrl) {
        if (guestUrl.isBlank()) {
            matrix = null
        } else {
            runCatching { container.api.getPartyQrMatrix(cfg, guestUrl) }
                .onSuccess { matrix = it }
                .onFailure { matrix = null }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Modo Festa",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Convidados escaneiam o QR para pedir músicas",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar")
                    }
                }

                error?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val curr = status
                if (curr?.active == true && !curr.code.isNullOrBlank()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (matrix != null) {
                            QrCodeCanvas(matrix = matrix!!, size = 196.dp)
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(196.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Gerando QR...", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Ativo",
                                color = colors.ok,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = curr.code,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                letterSpacing = 2.sp,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("URL acessível pelos convidados") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, guestUrl)
                                }
                                context.startActivity(Intent.createChooser(send, "Compartilhar Modo Festa"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Link")
                        }
                        Button(
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                            onClick = {
                                scope.launch {
                                    busy = true
                                    runCatching { container.api.stopParty(cfg) }
                                        .onSuccess {
                                            status = it
                                            container.setPartyStatus(it)
                                        }
                                        .onFailure { error = it.message }
                                    busy = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Encerrar")
                        }
                    }

                    if (curr.recentAdditions.isNotEmpty()) {
                        Text(
                            text = "Pedidos recentes (${curr.addedCount})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        curr.recentAdditions.take(5).forEach { add ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = add.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${add.artist} · por ${add.guestName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Ative uma fila colaborativa onde amigos adicionam músicas direto pelo navegador, sem acesso às suas credenciais.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        enabled = !busy,
                        onClick = {
                            scope.launch {
                                busy = true
                                error = null
                                runCatching { container.api.startParty(cfg) }
                                    .onSuccess {
                                        status = it
                                        container.setPartyStatus(it)
                                    }
                                    .onFailure { error = it.message }
                                busy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (busy) "Iniciando..." else "Iniciar Modo Festa")
                    }
                }
            }
        }
    }
}

@Composable
fun TvPartyQrCornerOverlay(
    container: SarauAppContainer,
    partyStatus: PartyStatus,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val cfg = container.config.value
    val path = partyStatus.guestPath ?: return
    val guestUrl = "${cfg.hubUrl.trimEnd('/')}$path"
    var matrix by remember(guestUrl) { mutableStateOf<QrMatrix?>(null) }

    LaunchedEffect(guestUrl) {
        runCatching { container.api.getPartyQrMatrix(cfg, guestUrl) }
            .onSuccess { matrix = it }
    }

    val qr = matrix ?: return
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.bg.copy(alpha = 0.88f))
            .border(1.dp, colors.border.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        QrCodeCanvas(matrix = qr, size = 86.dp)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Modo Festa",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Peça sua música",
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            partyStatus.code?.let {
                Text(
                    text = it,
                    color = colors.inkMuted,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                )
            }
        }
    }
}

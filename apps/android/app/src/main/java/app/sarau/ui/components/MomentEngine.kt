package app.sarau.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbCloudy
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.sarau.R
import app.sarau.model.WeatherCurrentResponse
import app.sarau.ui.theme.LocalSarauColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class LiveClockState(
    val timeText: String,
    val dateLabel: String,
    val hour: Int,
    val weekday: Int, // 0 = Sunday .. 6 = Saturday
    val dayOfMonth: Int,
)

private fun readCurrentClock(): LiveClockState {
    val cal = Calendar.getInstance()
    val hour = cal.get(Calendar.HOUR_OF_DAY)
    val minute = cal.get(Calendar.MINUTE)
    val weekday = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val text = String.format(Locale.US, "%02d:%02d", hour, minute)
    val locale = Locale.getDefault()
    val rawDate = SimpleDateFormat("EEE, d MMM", locale).format(cal.time)
    val dateLabel = rawDate.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
    }
    return LiveClockState(
        timeText = text,
        dateLabel = dateLabel,
        hour = hour,
        weekday = weekday,
        dayOfMonth = day,
    )
}

fun weatherConditionIcon(condition: String?, hour: Int): ImageVector = when (condition) {
    "clear" -> if (hour in 6..18) Icons.Default.WbSunny else Icons.Default.NightsStay
    "partly_cloudy" -> Icons.Default.WbCloudy
    "cloudy" -> Icons.Default.Cloud
    "fog" -> Icons.Default.CloudQueue
    "drizzle" -> Icons.Default.Grain
    "rain" -> Icons.Default.WaterDrop
    "snow" -> Icons.Default.AcUnit
    "storm" -> Icons.Default.Thunderstorm
    else -> if (hour in 6..18) Icons.Default.WbSunny else Icons.Default.NightsStay
}

@Composable
fun rememberLiveClock(): LiveClockState {
    var state by remember { mutableStateOf(readCurrentClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            state = readCurrentClock()
        }
    }
    return state
}

private fun currentLangKey(): String {
    return when (Locale.getDefault().language.lowercase(Locale.US)) {
        "pt" -> "pt"
        "es" -> "es"
        else -> "en"
    }
}

fun localizedConditionLabel(condition: String?): String {
    if (condition.isNullOrBlank()) return ""
    return when (currentLangKey()) {
        "pt" -> when (condition) {
            "clear" -> "céu limpo"
            "partly_cloudy" -> "parcialmente nublado"
            "cloudy" -> "nublado"
            "fog" -> "neblina"
            "drizzle" -> "garoa"
            "rain" -> "chuva"
            "snow" -> "neve"
            "storm" -> "tempestade"
            else -> condition
        }
        "es" -> when (condition) {
            "clear" -> "despejado"
            "partly_cloudy" -> "parcialmente nublado"
            "cloudy" -> "nublado"
            "fog" -> "niebla"
            "drizzle" -> "llovizna"
            "rain" -> "lluvia"
            "snow" -> "nieve"
            "storm" -> "tormenta"
            else -> condition
        }
        else -> when (condition) {
            "clear" -> "clear"
            "partly_cloudy" -> "partly cloudy"
            "cloudy" -> "cloudy"
            "fog" -> "foggy"
            "drizzle" -> "drizzle"
            "rain" -> "rain"
            "snow" -> "snow"
            "storm" -> "storm"
            else -> condition
        }
    }
}

private fun pickMomentBucket(
    hour: Int,
    weekday: Int,
    condition: String?,
    tempC: Double?,
): String {
    val isRain = condition == "rain" || condition == "drizzle" || condition == "storm"
    val isClear = condition == "clear" || condition == "partly_cloudy"
    val isCloudy = condition == "cloudy" || condition == "fog"
    val isHot = tempC != null && tempC >= 29.0
    val isCold = tempC != null && tempC <= 15.0
    val isWeekend = weekday == 0 || weekday == 6

    return when {
        hour <= 5 -> if (isRain) "late_night_rain" else "late_night"
        hour <= 11 -> when {
            isRain -> "morning_rain"
            isWeekend && isCloudy -> "weekend_cloudy"
            isClear -> "morning_clear"
            else -> "morning"
        }
        hour <= 16 -> when {
            isRain -> "afternoon_rain"
            isHot -> "afternoon_hot"
            isWeekend && isCloudy -> "weekend_cloudy"
            else -> "afternoon"
        }
        hour <= 18 -> "golden_hour"
        (weekday == 5 || weekday == 6) && hour >= 19 -> "friday_night"
        isRain -> "evening_rain"
        isCold -> "evening_cold"
        else -> "evening"
    }
}

private val PT_PHRASES = mapOf(
    "late_night_rain" to listOf(
        "Chuva lá fora nessa hora. Protocolo oficial: álbum inteiro no escuro.",
        "Madrugada molhada. O algoritmo dormiu, sobrou o bom gosto.",
    ),
    "late_night" to listOf(
        "Se você ainda está acordado, pelo menos a trilha precisa prestar.",
        "Madrugada silenciosa — volume baixo, disco bom.",
    ),
    "morning_clear" to listOf(
        "Sol na janela. Começando devagar antes do café fazer efeito.",
        "Manhã limpa. Boa hora pra fingir que o dia vai render.",
    ),
    "morning_rain" to listOf(
        "Chuva de manhã. Motivo válido pra adiar qualquer pressa.",
        "Tempo fechado e café quente pedem coisa sem gritaria.",
    ),
    "morning" to listOf(
        "Bom dia — ou pelo menos um começo decente de dia.",
        "Manhã sem drama. Aperta play e resolve o resto depois.",
    ),
    "afternoon_hot" to listOf(
        "Calor sério lá fora. Algo leve antes do ventilador virar instrumento.",
        "Temperatura de forno. Música que não piora a situação.",
    ),
    "afternoon_rain" to listOf(
        "Tarde chuvosa. A desculpa perfeita pra não sair da cadeira.",
        "Chuva batendo na janela. Som de fundo aprovado pela preguiça.",
    ),
    "afternoon" to listOf(
        "Meio da tarde. Trilha pra segurar o ritmo sem virar som de elevador.",
        "Tarde comum, seleção acima da média.",
    ),
    "golden_hour" to listOf(
        "Final de tarde. Trilha pra fingir que o expediente acabou.",
        "Quase noite. Hora de trocar a pressa por um disco de verdade.",
    ),
    "friday_night" to listOf(
        "Fim de semana oficialmente liberado — dá pra subir o peso sem culpa.",
        "Noite boa pra tocar alto o suficiente pros vizinhos notarem o gosto.",
    ),
    "evening_cold" to listOf(
        "Friozinho lá fora. Álbum quente e zero vontade de sair de casa.",
        "Temperatura baixa pede guitarra cheia ou voz perto do microfone.",
    ),
    "evening_rain" to listOf(
        "Noite de chuva. Casa fechada, som aberto.",
        "Garoa lá fora. Trilha pra desacelerar a cabeça.",
    ),
    "evening" to listOf(
        "Noite tranquila. Hora de ouvir sem olhar pro relógio.",
        "O dia acabou. Deixa a fila trabalhar por você.",
    ),
    "weekend_cloudy" to listOf(
        "Fim de semana nublado pede álbum inteiro sem pressa.",
        "Sem sol, sem pressa, sem alarme. Só som bom.",
    ),
)

private val EN_PHRASES = mapOf(
    "late_night_rain" to listOf(
        "Rain outside at this hour. Official protocol: full album in the dark.",
        "Wet late night. Everyone else is asleep; the good records are up.",
    ),
    "late_night" to listOf(
        "If you are still awake, the soundtrack at least should hold up.",
        "Quiet hours. Low volume, solid record.",
    ),
    "morning_clear" to listOf(
        "Sun on the window. Starting slow before the coffee kicks in.",
        "Clear morning. Good time to pretend today is organized.",
    ),
    "morning_rain" to listOf(
        "Rainy morning. Valid reason to postpone every hurry.",
        "Grey skies and hot coffee call for something unhurried.",
    ),
    "morning" to listOf(
        "Good morning — or at least a decent start to one.",
        "No-drama morning. Press play, sort the rest later.",
    ),
    "afternoon_hot" to listOf(
        "Serious heat outside. Something light before the fan joins the band.",
        "Oven weather. Music that refuses to make it worse.",
    ),
    "afternoon_rain" to listOf(
        "Rainy afternoon. Decent excuse not to leave the chair.",
        "Rain on the glass. Background noise approved by inertia.",
    ),
    "afternoon" to listOf(
        "Mid-afternoon. Enough pulse to keep moving without elevator music.",
        "Ordinary afternoon, slightly above-average queue.",
    ),
    "golden_hour" to listOf(
        "Late afternoon. Soundtrack for pretending the workday ended.",
        "Almost evening. Time to trade urgency for a proper record.",
    ),
    "friday_night" to listOf(
        "Weekend clearance granted — turn it up without guilt.",
        "Good night to play something loud enough to prove a point.",
    ),
    "evening_cold" to listOf(
        "Chilly outside. Warm record, zero plans to leave the couch.",
        "Cold air calls for thick guitars or close-mic vocals.",
    ),
    "evening_rain" to listOf(
        "Rainy night. Windows shut, speakers open.",
        "Drizzle outside. Slowing the brain down properly.",
    ),
    "evening" to listOf(
        "Easy night. Listen without checking the clock.",
        "Day is done. Let the queue handle the rest.",
    ),
    "weekend_cloudy" to listOf(
        "Overcast weekend calls for a whole album with zero rush.",
        "No sun, no alarm, no rush. Just a decent queue.",
    ),
)

private val ES_PHRASES = mapOf(
    "late_night_rain" to listOf(
        "Lluvia afuera a esta hora. Protocolo oficial: disco entero a oscuras.",
        "Madrugada mojada. Todos duermen, quedan los buenos discos.",
    ),
    "late_night" to listOf(
        "Si sigues despierto, al menos que la música esté a la altura.",
        "Horas tranquilas. Volumen bajo, buen disco.",
    ),
    "morning_clear" to listOf(
        "Sol en la ventana. Arrancando despacio antes de que el café haga efecto.",
        "Mañana despejada. Buen momento para fingir que hoy todo sale bien.",
    ),
    "morning_rain" to listOf(
        "Mañana de lluvia. Excusa válida para posponer las prisas.",
        "Cielo gris y café caliente piden algo sin gritos.",
    ),
    "morning" to listOf(
        "Buen día — o al menos un inicio decente.",
        "Mañana sin drama. Dale play y resuelve el resto después.",
    ),
    "afternoon_hot" to listOf(
        "Calor serio afuera. Algo ligero antes de que el ventilador toque en la banda.",
        "Clima de horno. Música que no empeora la tarde.",
    ),
    "afternoon_rain" to listOf(
        "Tarde lluviosa. La excusa perfecta para no moverse de la silla.",
        "Lluvia en el cristal. Fondo musical aprobado por la pereza.",
    ),
    "afternoon" to listOf(
        "Media tarde. Ritmo suficiente sin caer en música de ascensor.",
        "Tarde común, selección por encima del promedio.",
    ),
    "golden_hour" to listOf(
        "Caída de la tarde. Banda sonora para fingir que terminó el día.",
        "Casi de noche. Hora de cambiar la prisa por un disco de verdad.",
    ),
    "friday_night" to listOf(
        "Fin de semana oficialmente abierto — sube el volumen sin culpa.",
        "Buena noche para mostrarle buen gusto a los vecinos.",
    ),
    "evening_cold" to listOf(
        "Fresco afuera. Disco cálido y cero ganas de salir.",
        "El frío pide guitarras llenas o voces cerca del micrófono.",
    ),
    "evening_rain" to listOf(
        "Noche de lluvia. Ventanas cerradas, altavoces abiertos.",
        "Llovizna afuera. Bajando el ritmo como se debe.",
    ),
    "evening" to listOf(
        "Noche tranquila. Hora de escuchar sin mirar el reloj.",
        "Se acabó el día. Deja que la cola haga el trabajo.",
    ),
    "weekend_cloudy" to listOf(
        "Fin de semana nublado pide disco completo sin prisa.",
        "Sin sol, sin alarma, sin prisa. Solo buen sonido.",
    ),
)

fun pickMomentPhrase(
    clock: LiveClockState,
    condition: String?,
    tempC: Double?,
    rerollSeed: Int = 0,
): String {
    val bucket = pickMomentBucket(clock.hour, clock.weekday, condition, tempC)
    val bank = when (currentLangKey()) {
        "pt" -> PT_PHRASES
        "es" -> ES_PHRASES
        else -> EN_PHRASES
    }
    val list = bank[bucket] ?: bank["evening"].orEmpty()
    if (list.isEmpty()) return ""
    val idx = abs(clock.dayOfMonth + clock.hour + rerollSeed) % list.size
    return list[idx]
}

fun buildMomentMetaLine(
    clock: LiveClockState,
    weather: WeatherCurrentResponse?,
): String = buildString {
    append(clock.timeText)
    val cur = weather?.current
    if (cur != null) {
        append(" · ")
        append("${cur.temperatureC.roundToInt()}°C")
        val label = localizedConditionLabel(cur.condition)
        if (label.isNotEmpty()) {
            append(" · ")
            append(label)
        }
    }
    val city = weather?.location?.name?.takeIf { it.isNotBlank() }
    if (city != null) {
        append(" · ")
        append(city)
    }
}

@Composable
fun MomentHeroCard(
    clock: LiveClockState,
    weather: WeatherCurrentResponse?,
    onConfigureCity: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    interactive: Boolean = true,
) {
    val colors = LocalSarauColors.current
    val cur = weather?.current
    val condition = cur?.condition
    val tempC = cur?.temperatureC
    val condLabel = remember(condition) { localizedConditionLabel(condition) }
    val city = weather?.location?.name?.takeIf { it.isNotBlank() }
    var phraseOffset by remember { mutableIntStateOf(0) }
    val phrase = remember(clock.dayOfMonth, clock.hour, clock.weekday, condition, tempC, phraseOffset) {
        pickMomentPhrase(clock, condition, tempC, phraseOffset)
    }
    val shape = RoundedCornerShape(if (wide) 22.dp else 20.dp)
    val tapModifier = if (interactive) {
        Modifier.clickable { phraseOffset += 1 }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        lerp(colors.surfaceElevated, colors.accent, 0.20f),
                        lerp(colors.surface, colors.accent, 0.05f),
                    ),
                ),
            )
            .border(1.dp, colors.accent.copy(alpha = 0.26f), shape)
            .then(tapModifier)
            .padding(horizontal = if (wide) 24.dp else 18.dp, vertical = if (wide) 20.dp else 16.dp),
    ) {
        if (wide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (city != null) "${clock.dateLabel} · $city" else clock.dateLabel,
                            color = colors.accentStrong,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (weather?.configured != true && onConfigureCity != null) {
                            Text(
                                stringResource(R.string.moment_set_city_hint),
                                color = colors.inkMuted,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surface.copy(alpha = 0.65f))
                                    .border(1.dp, colors.border.copy(alpha = 0.42f), CircleShape)
                                    .clickable(onClick = onConfigureCity)
                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                            )
                        }
                    }
                    AnimatedContent(
                        targetState = phrase,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "momentPhraseWide",
                    ) { text ->
                        Text(
                            text,
                            color = colors.ink,
                            fontSize = 19.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (cur != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface.copy(alpha = 0.58f))
                                .border(1.dp, colors.border.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                weatherConditionIcon(condition, clock.hour),
                                contentDescription = condLabel.ifEmpty { null },
                                tint = colors.accentStrong,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    "${cur.temperatureC.roundToInt()}°C",
                                    color = colors.ink,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (condLabel.isNotEmpty()) {
                                    Text(
                                        condLabel,
                                        color = colors.inkMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        clock.timeText,
                        color = colors.ink,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            clock.timeText,
                            color = colors.ink,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            clock.dateLabel,
                            color = colors.inkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    if (cur != null) {
                        val subMeta = listOfNotNull(
                            condLabel.takeIf { it.isNotEmpty() },
                            city,
                        ).joinToString(" · ")
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surface.copy(alpha = 0.58f))
                                .border(1.dp, colors.border.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                weatherConditionIcon(condition, clock.hour),
                                contentDescription = condLabel.ifEmpty { null },
                                tint = colors.accentStrong,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text(
                                    "${cur.temperatureC.roundToInt()}°C",
                                    color = colors.ink,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (subMeta.isNotEmpty()) {
                                    Text(
                                        subMeta,
                                        color = colors.inkMuted,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } else if (onConfigureCity != null) {
                        Text(
                            stringResource(R.string.moment_set_city_hint),
                            color = colors.inkMuted,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surface.copy(alpha = 0.65f))
                                .border(1.dp, colors.border.copy(alpha = 0.42f), CircleShape)
                                .clickable(onClick = onConfigureCity)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                AnimatedContent(
                    targetState = phrase,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "momentPhraseCompact",
                ) { text ->
                    Text(
                        text,
                        color = colors.ink.copy(alpha = 0.92f),
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
fun MomentCompactStrip(
    clock: LiveClockState,
    weather: WeatherCurrentResponse?,
    onConfigureCity: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val cur = weather?.current
    val condition = cur?.condition
    val condLabel = remember(condition) { localizedConditionLabel(condition) }
    val city = weather?.location?.name?.takeIf { it.isNotBlank() }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .background(colors.accent),
                )
                Text(
                    text = clock.timeText,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = clock.dateLabel.lowercase(Locale.getDefault()),
                    color = colors.inkSubtle,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (cur != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = if (onConfigureCity != null) Modifier.clickable(onClick = onConfigureCity) else Modifier,
                ) {
                    Icon(
                        weatherConditionIcon(condition, clock.hour),
                        contentDescription = condLabel.ifEmpty { null },
                        tint = colors.accentStrong,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "${cur.temperatureC.roundToInt()}°",
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (city != null) {
                        Text(
                            text = city,
                            color = colors.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else if (onConfigureCity != null) {
                Text(
                    text = stringResource(R.string.moment_set_city_hint),
                    color = colors.inkMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onConfigureCity),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border.copy(alpha = 0.45f)),
        )
    }
}

@Composable
fun MomentAmbientCorner(
    clock: LiveClockState,
    weather: WeatherCurrentResponse?,
    showPhrase: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LocalSarauColors.current
    val cur = weather?.current
    val weatherLine = remember(weather) {
        if (cur == null) "" else buildString {
            append("${cur.temperatureC.roundToInt()}°")
            weather.location?.name?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
        }
    }
    val phrase = remember(clock.dayOfMonth, clock.hour, clock.weekday, cur?.condition, cur?.temperatureC) {
        pickMomentPhrase(clock, cur?.condition, cur?.temperatureC)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (weatherLine.isNotEmpty()) {
                Text(
                    weatherLine,
                    color = colors.inkMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
            Text(
                clock.timeText,
                color = colors.ink,
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (showPhrase && phrase.isNotEmpty()) {
            Text(
                phrase,
                color = Color(0xCCFFFFFF).copy(alpha = 0.68f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

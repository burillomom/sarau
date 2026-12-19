import { useEffect, useState } from "react";
import type { ResolvedLocale } from "./i18n";

export interface LiveClock {
  timeText: string;
  hour: number;
  weekday: number;
}

function readClock(): LiveClock {
  const now = new Date();
  const hh = String(now.getHours()).padStart(2, "0");
  const mm = String(now.getMinutes()).padStart(2, "0");
  return {
    timeText: `${hh}:${mm}`,
    hour: now.getHours(),
    weekday: now.getDay(),
  };
}

export function useLiveClock(): LiveClock {
  const [clock, setClock] = useState<LiveClock>(() => readClock());

  useEffect(() => {
    const id = window.setInterval(() => setClock(readClock()), 15_000);
    return () => window.clearInterval(id);
  }, []);

  return clock;
}

const CONDITION_LABELS: Record<ResolvedLocale, Record<string, string>> = {
  en: {
    clear: "clear",
    partly_cloudy: "partly cloudy",
    cloudy: "cloudy",
    fog: "foggy",
    drizzle: "drizzle",
    rain: "rain",
    snow: "snow",
    storm: "storm",
  },
  "pt-BR": {
    clear: "céu limpo",
    partly_cloudy: "parcialmente nublado",
    cloudy: "nublado",
    fog: "neblina",
    drizzle: "garoa",
    rain: "chuva",
    snow: "neve",
    storm: "tempestade",
  },
  es: {
    clear: "despejado",
    partly_cloudy: "parcialmente nublado",
    cloudy: "nublado",
    fog: "niebla",
    drizzle: "llovizna",
    rain: "lluvia",
    snow: "nieve",
    storm: "tormenta",
  },
};

export function formatConditionLabel(
  condition: string | null | undefined,
  locale: ResolvedLocale,
): string {
  if (!condition) return "";
  return CONDITION_LABELS[locale][condition] ?? condition;
}

type MomentBucket =
  | "late_night_rain"
  | "late_night"
  | "morning_clear"
  | "morning_rain"
  | "morning"
  | "afternoon_hot"
  | "afternoon_rain"
  | "afternoon"
  | "golden_hour"
  | "friday_night"
  | "evening_cold"
  | "evening_rain"
  | "evening"
  | "weekend_cloudy";

function pickBucket(
  hour: number,
  weekday: number,
  condition?: string | null,
  tempC?: number | null,
): MomentBucket {
  const isRain = condition === "rain" || condition === "drizzle" || condition === "storm";
  const isClear = condition === "clear" || condition === "partly_cloudy";
  const isCloudy = condition === "cloudy" || condition === "fog";
  const isHot = typeof tempC === "number" && tempC >= 29;
  const isCold = typeof tempC === "number" && tempC <= 15;
  const isWeekend = weekday === 0 || weekday === 6;

  if (hour <= 5) return isRain ? "late_night_rain" : "late_night";
  if (hour <= 11) {
    if (isRain) return "morning_rain";
    if (isWeekend && isCloudy) return "weekend_cloudy";
    if (isClear) return "morning_clear";
    return "morning";
  }
  if (hour <= 16) {
    if (isRain) return "afternoon_rain";
    if (isHot) return "afternoon_hot";
    if (isWeekend && isCloudy) return "weekend_cloudy";
    return "afternoon";
  }
  if (hour <= 18) return "golden_hour";
  if ((weekday === 5 || weekday === 6) && hour >= 19) return "friday_night";
  if (isRain) return "evening_rain";
  if (isCold) return "evening_cold";
  return "evening";
}

const PHRASES: Record<ResolvedLocale, Record<MomentBucket, string[]>> = {
  "pt-BR": {
    late_night_rain: [
      "Chuva lá fora nessa hora. Protocolo oficial: álbum inteiro no escuro.",
      "Madrugada molhada. O algoritmo dormiu, sobrou o bom gosto.",
    ],
    late_night: [
      "Se você ainda está acordado, pelo menos a trilha precisa prestar.",
      "Madrugada silenciosa — volume baixo, disco bom.",
    ],
    morning_clear: [
      "Sol na janela. Começando devagar antes do café fazer efeito.",
      "Manhã limpa. Boa hora pra fingir que o dia vai render.",
    ],
    morning_rain: [
      "Chuva de manhã. Motivo válido pra adiar qualquer pressa.",
      "Tempo fechado e café quente pedem coisa sem gritaria.",
    ],
    morning: [
      "Bom dia — ou pelo menos um começo decente de dia.",
      "Manhã sem drama. Aperta play e resolve o resto depois.",
    ],
    afternoon_hot: [
      "Calor sério lá fora. Algo leve antes do ventilador virar instrumento.",
      "Temperatura de forno. Música que não piora a situação.",
    ],
    afternoon_rain: [
      "Tarde chuvosa. A desculpa perfeita pra não sair da cadeira.",
      "Chuva batendo na janela. Som de fundo aprovado pela preguiça.",
    ],
    afternoon: [
      "Meio da tarde. Trilha pra segurar o ritmo sem virar música de elevador.",
      "Tarde comum, seleção acima da média.",
    ],
    golden_hour: [
      "Final de tarde. Trilha pra fingir que o expediente acabou.",
      "Quase noite. Hora de trocar a pressa por um disco de verdade.",
    ],
    friday_night: [
      "Fim de semana oficialmente liberado — dá pra subir o peso sem culpa.",
      "Noite boa pra tocar alto o suficiente pros vizinhos notarem o gosto.",
    ],
    evening_cold: [
      "Friozinho lá fora. Álbum quente e zero vontade de sair de casa.",
      "Temperatura baixa pede guitarra cheia ou voz perto do microfone.",
    ],
    evening_rain: [
      "Noite de chuva. Casa fechada, som aberto.",
      "Garoa lá fora. Trilha pra desacelerar a cabeça.",
    ],
    evening: [
      "Noite tranquila. Hora de ouvir sem olhar pro relógio.",
      "O dia acabou. Deixa a fila trabalhar por você.",
    ],
    weekend_cloudy: [
      "Fim de semana nublado pede álbum inteiro sem pressa.",
      "Sem sol, sem pressa, sem alarme. Só som bom.",
    ],
  },
  en: {
    late_night_rain: [
      "Rain outside at this hour. Official protocol: full album in the dark.",
      "Wet late night. Everyone else is asleep; the good records are up.",
    ],
    late_night: [
      "If you are still awake, the soundtrack at least should hold up.",
      "Quiet hours. Low volume, solid record.",
    ],
    morning_clear: [
      "Sun on the window. Starting slow before the coffee kicks in.",
      "Clear morning. Good time to pretend today is organized.",
    ],
    morning_rain: [
      "Rainy morning. Valid reason to postpone every hurry.",
      "Grey skies and hot coffee call for something unhurried.",
    ],
    morning: [
      "Good morning — or at least a decent start to one.",
      "No-drama morning. Press play, sort the rest later.",
    ],
    afternoon_hot: [
      "Serious heat outside. Something light before the fan joins the band.",
      "Oven weather. Music that refuses to make it worse.",
    ],
    afternoon_rain: [
      "Rainy afternoon. Decent excuse not to leave the chair.",
      "Rain on the glass. Background noise approved by inertia.",
    ],
    afternoon: [
      "Mid-afternoon. Enough pulse to keep moving without elevator music.",
      "Ordinary afternoon, slightly above-average queue.",
    ],
    golden_hour: [
      "Late afternoon. Soundtrack for pretending the workday ended.",
      "Almost evening. Time to trade urgency for a proper record.",
    ],
    friday_night: [
      "Weekend clearance granted — turn it up without guilt.",
      "Good night to play something loud enough to prove a point.",
    ],
    evening_cold: [
      "Chilly outside. Warm record, zero plans to leave the couch.",
      "Cold air calls for thick guitars or close-mic vocals.",
    ],
    evening_rain: [
      "Rainy night. Windows shut, speakers open.",
      "Drizzle outside. Slowing the brain down properly.",
    ],
    evening: [
      "Easy night. Listen without checking the clock.",
      "Day is done. Let the queue handle the rest.",
    ],
    weekend_cloudy: [
      "Overcast weekend calls for a whole album with zero rush.",
      "No sun, no alarm, no rush. Just a decent queue.",
    ],
  },
  es: {
    late_night_rain: [
      "Lluvia afuera a esta hora. Protocolo oficial: disco entero a oscuras.",
      "Madrugada mojada. Todos duermen, quedan los buenos discos.",
    ],
    late_night: [
      "Si sigues despierto, al menos que la música esté a la altura.",
      "Horas tranquilas. Volumen bajo, buen disco.",
    ],
    morning_clear: [
      "Sol en la ventana. Arrancando despacio antes de que el café haga efecto.",
      "Mañana despejada. Buen momento para fingir que hoy todo sale bien.",
    ],
    morning_rain: [
      "Mañana de lluvia. Excusa válida para posponer las prisas.",
      "Cielo gris y café caliente piden algo sin gritos.",
    ],
    morning: [
      "Buen día — o al menos un inicio decente.",
      "Mañana sin drama. Dale play y resuelve el resto después.",
    ],
    afternoon_hot: [
      "Calor serio afuera. Algo ligero antes de que el ventilador toque en la banda.",
      "Clima de horno. Música que no empeora la tarde.",
    ],
    afternoon_rain: [
      "Tarde lluviosa. La excusa perfecta para no moverse de la silla.",
      "Lluvia en el cristal. Fondo musical aprobado por la pereza.",
    ],
    afternoon: [
      "Media tarde. Ritmo suficiente sin caer en música de ascensor.",
      "Tarde común, selección por encima del promedio.",
    ],
    golden_hour: [
      "Caída de la tarde. Banda sonora para fingir que terminó el día.",
      "Casi de noche. Hora de cambiar la prisa por un disco de verdad.",
    ],
    friday_night: [
      "Fin de semana oficialmente abierto — sube el volumen sin culpa.",
      "Buena noche para mostrarle buen gusto a los vecinos.",
    ],
    evening_cold: [
      "Fresco afuera. Disco cálido y cero ganas de salir.",
      "El frío pide guitarras llenas o voces cerca del micrófono.",
    ],
    evening_rain: [
      "Noche de lluvia. Ventanas cerradas, altavoces abiertos.",
      "Llovizna afuera. Bajando el ritmo como se debe.",
    ],
    evening: [
      "Noche tranquila. Hora de escuchar sin mirar el reloj.",
      "Se acabó el día. Deja que la cola haga el trabajo.",
    ],
    weekend_cloudy: [
      "Fin de semana nublado pide disco completo sin prisa.",
      "Sin sol, sin alarma, sin prisa. Solo buen sonido.",
    ],
  },
};

export function formatShortDate(locale: ResolvedLocale): string {
  const formatted = new Intl.DateTimeFormat(locale, {
    weekday: "short",
    day: "numeric",
    month: "short",
  }).format(new Date());
  return formatted.charAt(0).toUpperCase() + formatted.slice(1);
}

export function pickMomentPhrase(
  locale: ResolvedLocale,
  hour: number,
  weekday: number,
  condition?: string | null,
  tempC?: number | null,
  rerollSeed = 0,
): string {
  const bucket = pickBucket(hour, weekday, condition, tempC);
  const options = PHRASES[locale][bucket];
  const day = new Date().getDate();
  const idx = Math.abs(day + hour + rerollSeed) % options.length;
  return options[idx];
}

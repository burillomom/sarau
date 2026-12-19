import { useSarauStore } from "../store/useSarauStore";

export type AppLocale = "auto" | "en" | "pt-BR" | "es";
export type ResolvedLocale = "en" | "pt-BR" | "es";

export const LOCALE_OPTIONS: Array<{ id: AppLocale; label: string }> = [
  { id: "auto", label: "Auto" },
  { id: "en", label: "English" },
  { id: "pt-BR", label: "Português (BR)" },
  { id: "es", label: "Español" },
];

export function resolveLocale(pref: AppLocale | undefined): ResolvedLocale {
  if (pref === "en" || pref === "pt-BR" || pref === "es") return pref;
  if (typeof navigator !== "undefined" && navigator.language) {
    const lang = navigator.language.toLowerCase();
    if (lang.startsWith("pt")) return "pt-BR";
    if (lang.startsWith("es")) return "es";
  }
  return "en";
}

export interface Strings {
  // Nav
  navHome: string;
  navSearch: string;
  navAlbums: string;
  navArtists: string;
  navPlaylists: string;
  navFavorites: string;
  yourPlaylists: string;
  noPlaylists: string;
  mainNavLabel: string;
  // Connection
  connConnected: string;
  connReconnecting: string;
  connConnecting: string;
  connDisconnected: string;
  // Header / Actions
  connectedDevices: string;
  configureHub: string;
  play: string;
  shuffle: string;
  save: string;
  cancel: string;
  close: string;
  back: string;
  loading: string;
  // Tints
  tintBrass: string;
  tintEmerald: string;
  tintTerracotta: string;
  tintIndigo: string;
  tintBerry: string;
  tintDynamic: string;
  // Settings modal
  settingsTitle: string;
  tabHub: string;
  tabAlexa: string;
  hubUrl: string;
  deviceName: string;
  devicePlaceholder: string;
  accessToken: string;
  accessTokenPlaceholder: string;
  accentColor: string;
  language: string;
  // Player & Queue
  cover: string;
  lyrics: string;
  noLyrics: string;
  queue: string;
  clearQueue: string;
  devicesTitle: string;
  devicesSubtitle: string;
  active: string;
  nothingPlaying: string;
  pickTrackHint: string;
  // Home & Search
  recentlyPlayed: string;
  recentlyAdded: string;
  searchPlaceholder: string;
  noResults: string;
  tracks: string;
  albums: string;
  artists: string;
  // Alexa section
  alexaSignIn: string;
  alexaSync: string;
  alexaDisconnect: string;
  alexaConnected: string;
  alexaNotConnected: string;
  alexaManualCookie: string;
  // Visualizer & Moment
  visualizer: string;
  visAurora: string;
  visBars: string;
  visVinyl: string;
  visClean: string;
  momentPlay: string;
  momentReroll: string;
  momentSetCityHint: string;
  weatherSection: string;
  weatherShowCard: string;
  weatherCityPlaceholder: string;
  weatherSearch: string;
  weatherClear: string;
  weatherSaved: string;
  mixesTitle: string;
  mixDiscovery: string;
  mixDiscoverySub: string;
  mixAlbums: string;
  mixAlbumsSub: string;
  topArtistsTitle: string;
  randomAlbums: string;
  mostPlayed: string;
}

const EN: Strings = {
  navHome: "Home",
  navSearch: "Search",
  navAlbums: "Albums",
  navArtists: "Artists",
  navPlaylists: "Playlists",
  navFavorites: "Favorites",
  yourPlaylists: "Your playlists",
  noPlaylists: "No playlists loaded.",
  mainNavLabel: "Main navigation",
  connConnected: "Hub connected",
  connReconnecting: "Reconnecting",
  connConnecting: "Connecting",
  connDisconnected: "Disconnected",
  connectedDevices: "Connected devices",
  configureHub: "Configure Hub",
  play: "Play",
  shuffle: "Shuffle",
  save: "Save",
  cancel: "Cancel",
  close: "Close",
  back: "Back",
  loading: "Loading…",
  tintBrass: "Amber",
  tintEmerald: "Forest",
  tintTerracotta: "Terracotta",
  tintIndigo: "Indigo",
  tintBerry: "Berry",
  tintDynamic: "Cover",
  settingsTitle: "Settings",
  tabHub: "Hub & Theme",
  tabAlexa: "Direct Alexa",
  hubUrl: "Hub URL",
  deviceName: "Device name",
  devicePlaceholder: "My Desktop",
  accessToken: "Access token (optional)",
  accessTokenPlaceholder: "Leave blank if the Hub has no token",
  accentColor: "Accent color",
  language: "Language",
  cover: "Cover",
  lyrics: "Lyrics",
  noLyrics: "No lyrics available for this track.",
  queue: "Queue",
  clearQueue: "Clear queue",
  devicesTitle: "Connect device",
  devicesSubtitle: "Choose where audio should play right now.",
  active: "Active",
  nothingPlaying: "Nothing playing",
  pickTrackHint: "Pick a track to start your session.",
  recentlyPlayed: "Recently played",
  recentlyAdded: "Recently added",
  searchPlaceholder: "Search songs, albums or artists…",
  noResults: "No results found.",
  tracks: "Tracks",
  albums: "Albums",
  artists: "Artists",
  alexaSignIn: "Sign in with Amazon",
  alexaSync: "Sync Echos",
  alexaDisconnect: "Disconnect",
  alexaConnected: "Amazon account connected",
  alexaNotConnected: "Not connected",
  alexaManualCookie: "Use cookie manually (advanced)",
  visualizer: "Visualizer",
  visAurora: "Aurora",
  visBars: "Bars",
  visVinyl: "Vinyl",
  visClean: "Clean",
  momentPlay: "Play moment mix",
  momentReroll: "Shuffle",
  momentSetCityHint: "Set city in Settings for weather",
  weatherSection: "Clock & Weather",
  weatherShowCard: "Show clock & weather card on Home",
  weatherCityPlaceholder: "Search city…",
  weatherSearch: "Search",
  weatherClear: "Clear",
  weatherSaved: "Synced across all devices",
  mixesTitle: "Mixes for you",
  mixDiscovery: "Discovery",
  mixDiscoverySub: "Fresh picks from your library",
  mixAlbums: "Album Mix",
  mixAlbumsSub: "Full albums in order",
  topArtistsTitle: "Most played artists",
  randomAlbums: "Random albums",
  mostPlayed: "Most played",
};

const PT_BR: Strings = {
  navHome: "Início",
  navSearch: "Buscar",
  navAlbums: "Álbuns",
  navArtists: "Artistas",
  navPlaylists: "Playlists",
  navFavorites: "Favoritos",
  yourPlaylists: "Suas playlists",
  noPlaylists: "Nenhuma playlist carregada.",
  mainNavLabel: "Navegação principal",
  connConnected: "Hub conectado",
  connReconnecting: "Reconectando",
  connConnecting: "Conectando",
  connDisconnected: "Desconectado",
  connectedDevices: "Dispositivos conectados",
  configureHub: "Configurar Hub",
  play: "Tocar",
  shuffle: "Aleatório",
  save: "Salvar",
  cancel: "Cancelar",
  close: "Fechar",
  back: "Voltar",
  loading: "Carregando…",
  tintBrass: "Âmbar",
  tintEmerald: "Mata",
  tintTerracotta: "Terracota",
  tintIndigo: "Anil",
  tintBerry: "Açaí",
  tintDynamic: "Capa",
  settingsTitle: "Configurações",
  tabHub: "Hub & Tema",
  tabAlexa: "Alexa Direta",
  hubUrl: "Endereço do Hub",
  deviceName: "Nome deste dispositivo",
  devicePlaceholder: "Meu Desktop",
  accessToken: "Token de acesso (opcional)",
  accessTokenPlaceholder: "Deixe vazio se o Hub não exigir token",
  accentColor: "Cor de destaque",
  language: "Idioma",
  cover: "Capa",
  lyrics: "Letra",
  noLyrics: "Sem letra para esta faixa.",
  queue: "Fila",
  clearQueue: "Limpar fila",
  devicesTitle: "Conectar dispositivo",
  devicesSubtitle: "Escolha onde o som deve tocar agora.",
  active: "Ativo",
  nothingPlaying: "Nada tocando",
  pickTrackHint: "Escolha uma faixa para começar.",
  recentlyPlayed: "Tocados recentemente",
  recentlyAdded: "Adicionados recentemente",
  searchPlaceholder: "Buscar músicas, álbuns ou artistas…",
  noResults: "Nenhum resultado encontrado.",
  tracks: "Faixas",
  albums: "Álbuns",
  artists: "Artistas",
  alexaSignIn: "Entrar com Amazon",
  alexaSync: "Sincronizar Echos",
  alexaDisconnect: "Desconectar",
  alexaConnected: "Conta Amazon conectada",
  alexaNotConnected: "Desconectado",
  alexaManualCookie: "Usar cookie manualmente (avançado)",
  visualizer: "Visualizador",
  visAurora: "Aurora",
  visBars: "Barras",
  visVinyl: "Vinil",
  visClean: "Limpo",
  momentPlay: "Tocar mix do momento",
  momentReroll: "Sortear",
  momentSetCityHint: "Defina a cidade em Ajustes pro clima",
  weatherSection: "Relógio & Clima",
  weatherShowCard: "Mostrar card de relógio e clima na Home",
  weatherCityPlaceholder: "Buscar cidade…",
  weatherSearch: "Buscar",
  weatherClear: "Limpar",
  weatherSaved: "Sincronizado em todos os dispositivos",
  mixesTitle: "Mixes para você",
  mixDiscovery: "Descoberta",
  mixDiscoverySub: "Faixas sortidas da biblioteca",
  mixAlbums: "Mix de álbuns",
  mixAlbumsSub: "Álbuns inteiros em ordem",
  topArtistsTitle: "Artistas mais ouvidos",
  randomAlbums: "Álbuns aleatórios",
  mostPlayed: "Mais ouvidos",
};

const ES: Strings = {
  navHome: "Inicio",
  navSearch: "Buscar",
  navAlbums: "Álbumes",
  navArtists: "Artistas",
  navPlaylists: "Playlists",
  navFavorites: "Favoritos",
  yourPlaylists: "Tus playlists",
  noPlaylists: "Ninguna playlist cargada.",
  mainNavLabel: "Navegación principal",
  connConnected: "Hub conectado",
  connReconnecting: "Reconectando",
  connConnecting: "Conectando",
  connDisconnected: "Desconectado",
  connectedDevices: "Dispositivos conectados",
  configureHub: "Configurar Hub",
  play: "Reproducir",
  shuffle: "Aleatorio",
  save: "Guardar",
  cancel: "Cancelar",
  close: "Cerrar",
  back: "Volver",
  loading: "Cargando…",
  tintBrass: "Ámbar",
  tintEmerald: "Bosque",
  tintTerracotta: "Terracota",
  tintIndigo: "Añil",
  tintBerry: "Mora",
  tintDynamic: "Portada",
  settingsTitle: "Configuración",
  tabHub: "Hub y Tema",
  tabAlexa: "Alexa Directa",
  hubUrl: "URL del Hub",
  deviceName: "Nombre de este dispositivo",
  devicePlaceholder: "Mi Escritorio",
  accessToken: "Token de acceso (opcional)",
  accessTokenPlaceholder: "Déjalo vacío si el Hub no exige token",
  accentColor: "Color de acento",
  language: "Idioma",
  cover: "Portada",
  lyrics: "Letra",
  noLyrics: "Sin letra para esta canción.",
  queue: "Cola",
  clearQueue: "Limpiar cola",
  devicesTitle: "Conectar dispositivo",
  devicesSubtitle: "Elige dónde debe sonar el audio ahora.",
  active: "Activo",
  nothingPlaying: "Nada sonando",
  pickTrackHint: "Elige una canción para empezar.",
  recentlyPlayed: "Escuchados recientemente",
  recentlyAdded: "Añadidos recientemente",
  searchPlaceholder: "Buscar canciones, álbumes o artistas…",
  noResults: "No se encontraron resultados.",
  tracks: "Canciones",
  albums: "Álbumes",
  artists: "Artistas",
  alexaSignIn: "Iniciar sesión con Amazon",
  alexaSync: "Sincronizar Echos",
  alexaDisconnect: "Desconectar",
  alexaConnected: "Cuenta de Amazon conectada",
  alexaNotConnected: "Desconectado",
  alexaManualCookie: "Usar cookie manualmente (avanzado)",
  visualizer: "Visualizador",
  visAurora: "Aurora",
  visBars: "Barras",
  visVinyl: "Vinilo",
  visClean: "Limpio",
  momentPlay: "Reproducir mix del momento",
  momentReroll: "Mezclar",
  momentSetCityHint: "Configura tu ciudad en Ajustes para el clima",
  weatherSection: "Reloj y Clima",
  weatherShowCard: "Mostrar tarjeta de reloj y clima en Inicio",
  weatherCityPlaceholder: "Buscar ciudad…",
  weatherSearch: "Buscar",
  weatherClear: "Quitar",
  weatherSaved: "Sincronizado en todos tus dispositivos",
  mixesTitle: "Mixes para ti",
  mixDiscovery: "Descubrimiento",
  mixDiscoverySub: "Mezcla fresca de tu biblioteca",
  mixAlbums: "Mix de álbumes",
  mixAlbumsSub: "Álbumes completos en orden",
  topArtistsTitle: "Artistas más escuchados",
  randomAlbums: "Álbumes aleatorios",
  mostPlayed: "Más escuchados",
};

const DICTS: Record<ResolvedLocale, Strings> = {
  en: EN,
  "pt-BR": PT_BR,
  es: ES,
};

export function getStrings(pref: AppLocale | undefined): Strings {
  return DICTS[resolveLocale(pref)];
}

export function useStrings(): Strings {
  const pref = useSarauStore((s) => s.config.locale);
  return getStrings(pref);
}

export function tintLabel(id: string, t: Strings): string {
  switch (id) {
    case "brass":
      return t.tintBrass;
    case "emerald":
      return t.tintEmerald;
    case "terracotta":
      return t.tintTerracotta;
    case "indigo":
      return t.tintIndigo;
    case "berry":
      return t.tintBerry;
    case "dynamic":
      return t.tintDynamic;
    default:
      return id;
  }
}

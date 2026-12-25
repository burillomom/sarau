import { LayoutGroup, motion } from "motion/react";
import {
  BarChart3,
  Disc3,
  Download,
  HardDrive,
  Heart,
  Home,
  ListMusic,
  Mic2,
  PartyPopper,
  Search,
  Settings,
  Tags,
  Wifi,
  WifiOff,
} from "lucide-react";
import { useSarauStore, type AppView } from "../store/useSarauStore";
import { useStrings } from "../lib/i18n";
import { BrandMark, BrandWordmark } from "./BrandMark";

const NAV_ITEMS: Array<{ id: AppView["name"]; label: string; icon: typeof Home }> = [
  { id: "home", label: "Início", icon: Home },
  { id: "search", label: "Buscar", icon: Search },
  { id: "albums", label: "Álbuns", icon: Disc3 },
  { id: "artists", label: "Artistas", icon: Mic2 },
  { id: "genres", label: "Gêneros", icon: Tags },
  { id: "playlists", label: "Playlists", icon: ListMusic },
  { id: "favorites", label: "Favoritos", icon: Heart },
  { id: "stats", label: "Resumo", icon: BarChart3 },
  { id: "ipod", label: "Portáteis", icon: HardDrive },
];

export function Sidebar() {
  const t = useStrings();
  const view = useSarauStore((s) => s.view);
  const playlists = useSarauStore((s) => s.playlists);
  const connection = useSarauStore((s) => s.connection);
  const navigate = useSarauStore((s) => s.navigate);
  const setSetupOpen = useSarauStore((s) => s.setSetupOpen);
  const setPartyOpen = useSarauStore((s) => s.setPartyOpen);
  const partyStatus = useSarauStore((s) => s.partyStatus);
  const slskdEnabled = useSarauStore((s) => s.slskdEnabled);
  const ipodConnected = useSarauStore((s) => s.ipodDevices.length > 0);
  const activeDownloads = useSarauStore(
    (s) =>
      s.downloadJobs.filter(
        (j) => j.status === "searching" || j.status === "downloading" || j.status === "processing",
      ).length,
  );

  const navLabels: Record<string, string> = {
    home: t.navHome,
    search: t.navSearch,
    albums: t.navAlbums,
    artists: t.navArtists,
    genres: "Gêneros",
    playlists: t.navPlaylists,
    favorites: t.navFavorites,
    stats: "Resumo",
    ipod: "Portáteis",
  };

  const isNavActive = (id: AppView["name"]) => {
    if (view.name === id) return true;
    if (id === "albums" && view.name === "album") return true;
    if (id === "artists" && view.name === "artist") return true;
    if (id === "genres" && view.name === "genre") return true;
    if (id === "playlists" && view.name === "playlist") return true;
    return false;
  };

  const connectionLabel =
    connection === "connected"
      ? t.connConnected
      : connection === "reconnecting"
        ? t.connReconnecting
        : connection === "connecting"
          ? t.connConnecting
          : t.connDisconnected;

  return (
    <aside className="hidden w-60 shrink-0 flex-col border-r border-border-subtle bg-surface md:flex">
      <div className="flex items-center justify-between border-b border-border-subtle px-5 py-4">
        <button
          type="button"
          onClick={() => navigate({ name: "home" })}
          className="flex items-center gap-2.5 text-left"
          aria-label="Sarau início"
        >
          <BrandMark size={28} />
          <BrandWordmark height={17} />
        </button>
      </div>

      <LayoutGroup id="sidebar-nav">
        <nav className="flex flex-col gap-0.5 px-3 pt-3" aria-label={t.mainNavLabel}>
          {NAV_ITEMS.map(({ id, label, icon: Icon }) => {
            const active = isNavActive(id);
            return (
              <button
                key={id}
                type="button"
                onClick={() => navigate({ name: id } as AppView)}
                className={`btn-press relative flex items-center justify-between rounded-md px-3 py-2 text-left text-sm font-medium ${
                  active ? "text-ink" : "text-ink-muted hover:bg-surface-hover hover:text-ink"
                }`}
              >
                {active && (
                  <motion.span
                    layoutId="sidebar-active-well"
                    transition={{ type: "spring", stiffness: 520, damping: 38 }}
                    className="pointer-events-none absolute inset-0 rounded-md bg-surface-active"
                  />
                )}
                <span className="relative z-10 flex items-center gap-3">
                  <Icon className={`h-4 w-4 shrink-0 ${active ? "text-accent-strong" : ""}`} />
                  <span className="whitespace-nowrap">{navLabels[id] ?? label}</span>
                </span>
                {id === "ipod" && ipodConnected ? (
                  <span className="relative z-10 h-1.5 w-1.5 bg-ok" aria-label="Conectado" />
                ) : (
                  active && <span className="sarau-square-dot relative z-10" aria-hidden="true" />
                )}
              </button>
            );
          })}
        </nav>
      </LayoutGroup>

      <div className="mt-5 flex min-h-0 flex-1 flex-col border-t border-border-subtle px-3 pt-4">
        <div className="flex items-center justify-between px-3 pb-2 text-xs font-medium text-ink-subtle">
          <span>{t.yourPlaylists}</span>
          {playlists.length > 0 && (
            <span className="tabular-nums text-[11px]">{playlists.length}</span>
          )}
        </div>
        <div className="flex-1 overflow-y-auto pr-1">
          {playlists.length === 0 ? (
            <p className="px-3 py-2 text-xs text-ink-subtle">{t.noPlaylists}</p>
          ) : (
            <div className="flex flex-col gap-0.5">
              {playlists.slice(0, 24).map((pl, idx) => {
                const active = view.name === "playlist" && view.id === pl.id;
                return (
                  <button
                    key={pl.id}
                    type="button"
                    onClick={() => navigate({ name: "playlist", id: pl.id })}
                    className={`row-hover flex items-center gap-2.5 rounded-md px-3 py-1.5 text-left text-sm ${
                      active
                        ? "bg-surface-active font-medium text-ink"
                        : "text-ink-muted hover:bg-surface-hover hover:text-ink"
                    }`}
                  >
                    <span className="w-4 shrink-0 text-[11px] tabular-nums text-ink-subtle">
                      {String(idx + 1).padStart(2, "0")}
                    </span>
                    <span className="min-w-0 flex-1 truncate">{pl.name}</span>
                  </button>
                );
              })}
            </div>
          )}
        </div>
      </div>

      <div className="mt-auto flex flex-col gap-1 border-t border-border-subtle p-3">
        {slskdEnabled && (
          <button
            type="button"
            onClick={() => navigate({ name: "downloads" })}
            className={`btn-press flex w-full items-center justify-between rounded-md px-3 py-2 text-sm font-medium ${
              view.name === "downloads"
                ? "bg-surface-active text-ink"
                : "text-ink-muted hover:bg-surface-hover hover:text-ink"
            }`}
          >
            <span className="flex items-center gap-2.5">
              <Download className="h-4 w-4 shrink-0 text-accent" />
              <span className="truncate whitespace-nowrap">Downloads</span>
            </span>
            {activeDownloads > 0 && (
              <span className="rounded-[3px] bg-accent px-1.5 py-0.5 text-[11px] font-bold tabular-nums text-accent-ink">
                {activeDownloads}
              </span>
            )}
          </button>
        )}

        <button
          type="button"
          onClick={() => setPartyOpen(true)}
          className={`btn-press flex w-full items-center justify-between rounded-md px-3 py-2 text-sm font-medium ${
            partyStatus?.active
              ? "bg-accent-soft text-accent-strong"
              : "text-ink-muted hover:bg-surface-hover hover:text-ink"
          }`}
        >
          <span className="flex items-center gap-2.5">
            <PartyPopper className="h-4 w-4 shrink-0 text-accent" />
            <span className="truncate whitespace-nowrap">Modo Festa</span>
          </span>
          {partyStatus?.active && (
            <span className="h-1.5 w-1.5 bg-ok" aria-label="Ativo" />
          )}
        </button>

        <button
          type="button"
          onClick={() => setSetupOpen(true)}
          className="btn-press flex w-full items-center justify-between rounded-md px-3 py-2 text-sm text-ink-muted hover:bg-surface-hover hover:text-ink"
        >
          <span className="flex items-center gap-2.5">
            {connection === "connected" ? (
              <Wifi className="h-4 w-4 text-ok" />
            ) : (
              <WifiOff className="h-4 w-4 text-ink-subtle" />
            )}
            <span className="truncate">{connectionLabel}</span>
          </span>
          <Settings className="h-4 w-4 shrink-0" />
        </button>
      </div>
    </aside>
  );
}

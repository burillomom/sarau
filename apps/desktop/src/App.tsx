import { useEffect } from "react";
import { AnimatePresence, LayoutGroup, MotionConfig, motion } from "motion/react";
import { AlertCircle, BarChart3, Disc3, Download, Heart, Home, MonitorSpeaker, PartyPopper, Search, Settings, X } from "lucide-react";
import { useSarauStore } from "./store/useSarauStore";
import { useStrings } from "./lib/i18n";
import { BrandMark, BrandWordmark } from "./components/BrandMark";
import { DevicePicker } from "./components/DevicePicker";
import { NowPlayingOverlay } from "./components/NowPlayingOverlay";
import { PartyModal } from "./components/PartyModal";
import { PlayerBar } from "./components/PlayerBar";
import { QueueDrawer } from "./components/QueueDrawer";
import { SetupModal } from "./components/SetupModal";
import { Sidebar } from "./components/Sidebar";
import { AlbumDetailView } from "./views/AlbumDetailView";
import { AlbumsView } from "./views/AlbumsView";
import { ArtistDetailView } from "./views/ArtistDetailView";
import { ArtistsView } from "./views/ArtistsView";
import { DownloadsView } from "./views/DownloadsView";
import { FavoritesView } from "./views/FavoritesView";
import { GenresView } from "./views/GenresView";
import { HomeView } from "./views/HomeView";
import { PlaylistDetailView } from "./views/PlaylistDetailView";
import { PlaylistsView } from "./views/PlaylistsView";
import { SearchView } from "./views/SearchView";
import { StatsView } from "./views/StatsView";

export function App() {
  const t = useStrings();
  const init = useSarauStore((s) => s.init);
  const destroy = useSarauStore((s) => s.destroy);
  const view = useSarauStore((s) => s.view);
  const navigate = useSarauStore((s) => s.navigate);
  const togglePlayPause = useSarauStore((s) => s.togglePlayPause);
  const seekTo = useSarauStore((s) => s.seekTo);
  const positionMs = useSarauStore((s) => s.positionMs);
  const snapshot = useSarauStore((s) => s.snapshot);
  const setQueueOpen = useSarauStore((s) => s.setQueueOpen);
  const setDevicePickerOpen = useSarauStore((s) => s.setDevicePickerOpen);
  const setNowPlayingOpen = useSarauStore((s) => s.setNowPlayingOpen);
  const setSetupOpen = useSarauStore((s) => s.setSetupOpen);
  const setPartyOpen = useSarauStore((s) => s.setPartyOpen);
  const devicePickerOpen = useSarauStore((s) => s.devicePickerOpen);
  const errorToast = useSarauStore((s) => s.errorToast);
  const dismissToast = useSarauStore((s) => s.dismissToast);
  const slskdEnabled = useSarauStore((s) => s.slskdEnabled);

  useEffect(() => {
    init();
    return () => destroy();
  }, [init, destroy]);

  // Keyboard shortcuts: instant, never animated.
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement | null;
      const isTyping =
        target?.tagName === "INPUT" ||
        target?.tagName === "TEXTAREA" ||
        target?.tagName === "SELECT" ||
        target?.isContentEditable;

      if (e.key === "Escape") {
        setDevicePickerOpen(false);
        setQueueOpen(false);
        setNowPlayingOpen(false);
        setSetupOpen(false);
        return;
      }

      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        navigate({ name: "search" });
        return;
      }

      if (isTyping) return;

      if (e.key === "/") {
        e.preventDefault();
        navigate({ name: "search" });
      } else if (e.key === " ") {
        if (snapshot?.current_index !== null && snapshot?.current_index !== undefined) {
          e.preventDefault();
          togglePlayPause();
        }
      } else if (e.key === "ArrowLeft" && snapshot?.current_index !== null) {
        seekTo(Math.max(0, positionMs - 10_000));
      } else if (e.key === "ArrowRight" && snapshot?.current_index !== null) {
        seekTo(positionMs + 10_000);
      }
    };

    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [
    navigate,
    positionMs,
    seekTo,
    setDevicePickerOpen,
    setNowPlayingOpen,
    setQueueOpen,
    setSetupOpen,
    snapshot,
    togglePlayPause,
  ]);

  const renderView = () => {
    switch (view.name) {
      case "home":
        return <HomeView />;
      case "albums":
        return <AlbumsView />;
      case "album":
        return <AlbumDetailView id={view.id} />;
      case "artists":
        return <ArtistsView />;
      case "artist":
        return <ArtistDetailView id={view.id} />;
      case "genres":
        return <GenresView />;
      case "genre":
        return <GenresView initialGenre={view.genre} />;
      case "playlists":
        return <PlaylistsView />;
      case "playlist":
        return <PlaylistDetailView id={view.id} />;
      case "favorites":
        return <FavoritesView />;
      case "stats":
        return <StatsView />;
      case "downloads":
        return <DownloadsView />;
      case "search":
        return <SearchView initialQuery={view.query} />;
    }
  };

  return (
    <MotionConfig reducedMotion="user">
      <div className="flex h-dvh w-full flex-col overflow-hidden bg-bg text-ink">
        <div className="flex min-h-0 flex-1">
          <Sidebar />

          <div className="ambient-backdrop relative flex min-w-0 flex-1 flex-col">
            {/* Mobile compact top bar */}
            <header className="flex items-center justify-between border-b border-border-subtle bg-surface/80 px-4 py-3 md:hidden">
              <div className="flex items-center gap-2.5">
                <BrandMark size={26} />
                <BrandWordmark height={16} />
              </div>
              <div className="flex items-center gap-1">
                {slskdEnabled && (
                  <button
                    type="button"
                    onClick={() => navigate({ name: "downloads" })}
                    aria-label="Downloads"
                    className="btn-press rounded-lg p-2 text-ink-muted hover:bg-surface-hover hover:text-ink"
                  >
                    <Download className="h-4 w-4" />
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => navigate({ name: "stats" })}
                  aria-label="Resumo"
                  className="btn-press rounded-lg p-2 text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <BarChart3 className="h-4 w-4" />
                </button>
                <button
                  type="button"
                  onClick={() => setPartyOpen(true)}
                  aria-label="Modo Festa"
                  className="btn-press rounded-lg p-2 text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <PartyPopper className="h-4 w-4" />
                </button>
                <button
                  type="button"
                  onClick={() => setDevicePickerOpen(!devicePickerOpen)}
                  aria-label={t.connectedDevices}
                  className="btn-press rounded-lg p-2 text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <MonitorSpeaker className="h-4 w-4" />
                </button>
                <button
                  type="button"
                  onClick={() => setSetupOpen(true)}
                  aria-label={t.configureHub}
                  className="btn-press rounded-lg p-2 text-ink-muted hover:bg-surface-hover hover:text-ink"
                >
                  <Settings className="h-4 w-4" />
                </button>
              </div>
            </header>

            <main className="flex-1 overflow-y-auto px-5 py-6 md:px-10 md:py-8">
              <motion.div
                key={"id" in view ? `${view.name}-${view.id}` : view.name}
                initial={{ opacity: 0, y: 8 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ duration: 0.2, ease: [0.22, 1, 0.36, 1] }}
                className="mx-auto w-full max-w-6xl"
              >
                {renderView()}
              </motion.div>
            </main>

            {/* Mobile floating dock */}
            <LayoutGroup id="mobile-dock">
              <nav
                aria-label={t.mainNavLabel}
                className="mx-3 mb-2 grid grid-cols-4 rounded-full border border-border bg-surface-elevated/95 p-1 shadow-lg backdrop-blur md:hidden"
              >
                {[
                  { name: "home" as const, label: t.navHome, icon: Home },
                  { name: "search" as const, label: t.navSearch, icon: Search },
                  { name: "albums" as const, label: t.navAlbums, icon: Disc3 },
                  { name: "favorites" as const, label: t.navFavorites, icon: Heart },
                ].map(({ name, label, icon: Icon }) => {
                  const active =
                    view.name === name ||
                    (name === "albums" && view.name === "album");
                  return (
                    <button
                      key={name}
                      type="button"
                      onClick={() => navigate({ name })}
                      className={`btn-press relative flex flex-col items-center gap-0.5 rounded-full py-1.5 text-[11px] font-medium ${
                        active ? "text-accent-strong" : "text-ink-muted"
                      }`}
                    >
                      {active && (
                        <motion.span
                          layoutId="mobile-dock-pill"
                          transition={{ type: "spring", stiffness: 480, damping: 34 }}
                          className="pointer-events-none absolute inset-0 rounded-full border border-accent-border/40 bg-accent-soft"
                        />
                      )}
                      <span className="relative z-10 flex flex-col items-center gap-0.5">
                        <Icon className="h-4 w-4" />
                        <span>{label}</span>
                      </span>
                    </button>
                  );
                })}
              </nav>
            </LayoutGroup>
          </div>
        </div>

        <PlayerBar />
        <QueueDrawer />
        <DevicePicker />
        <NowPlayingOverlay />
        <PartyModal />
        <SetupModal />

        <AnimatePresence>
          {errorToast && (
            <motion.div
              initial={{ opacity: 0, y: 12, scale: 0.97 }}
              animate={{ opacity: 1, y: 0, scale: 1 }}
              exit={{ opacity: 0, y: 8, scale: 0.98 }}
              transition={{ duration: 0.2, ease: [0.22, 1, 0.36, 1] }}
              role="status"
              className="fixed top-4 right-4 z-50 flex max-w-sm items-center gap-2.5 rounded-xl border border-border bg-surface-elevated px-4 py-3 text-xs text-ink"
              style={{ boxShadow: "var(--shadow-popover)" }}
            >
              <AlertCircle className="h-4 w-4 shrink-0 text-danger" />
              <span className="flex-1">{errorToast}</span>
              <button
                type="button"
                onClick={dismissToast}
                aria-label="Fechar aviso"
                className="rounded p-0.5 text-ink-muted hover:text-ink"
              >
                <X className="h-3.5 w-3.5" />
              </button>
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </MotionConfig>
  );
}
export default App;

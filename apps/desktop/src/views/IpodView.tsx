import { useEffect, useMemo, useState } from "react";
import {
  Activity,
  Archive,
  Check,
  CheckCircle2,
  Disc3,
  Download,
  FolderOpen,
  Unplug,
  HardDrive,
  Image as ImageIcon,
  ListMusic,
  Loader2,
  Mic2,
  Palette,
  Plus,
  RefreshCw,
  Search,
  Sparkles,
  Tags,
  Trash2,
  Upload,
  Usb,
  Wrench,
  X,
} from "lucide-react";
import type {
  ArtworkOptimizeResult,
  ImportScrobblesResponse,
  IpodAlbumInspection,
  IpodJunkReport,
  IpodResolveResponse,
  IpodSyncPlan,
  IpodSyncProgress,
  IpodSyncReport,
  ParsedScrobbleLog,
  PortableArtworkMode,
  PortableAudioMode,
  PortableDevicePreset,
  RockboxTint,
  SearchResults,
} from "../types/protocol";
import {
  buildCoverUrl,
  importRockboxScrobbles,
  resolvePortableProfile,
  searchLibrary,
} from "../lib/api";
import { isTauriEnvironment } from "../lib/config";
import {
  scanAndReconcilePortableDevice,
  type DeviceScanResult,
} from "../lib/portableScan";
import {
  ipodArchiveScrobbles,
  ipodCancelSync,
  ipodCleanJunk,
  ipodConfigureRockbox,
  ipodEjectDevice,
  ipodExecuteSync,
  ipodExportThemeZip,
  ipodInspectAlbums,
  ipodInstallAllThemes,
  ipodInstallTheme,
  ipodOptimizeArtwork,
  ipodPlanSync,
  ipodReadScrobbles,
  ipodScanJunk,
  portableDeleteAlbumDir,
  portableInstallEchopodThemes,
  tauriListen,
} from "../lib/tauriBridge";
import { useSarauStore } from "../store/useSarauStore";
import {
  baseTintOf,
  isVfdTint,
  ROCKBOX_BASE_TINTS,
  ROCKBOX_TINT_META,
  ROCKBOX_VFD_TINT_META,
  RockboxThemePreview,
  withRockboxStyle,
} from "../components/RockboxThemePreview";

type TabId = "sync" | "theme" | "scrobbles" | "artwork";

const BUILT_IN_PROFILE_IDS = new Set(["ipod-rockbox", "echo-mini", "sony-walkman"]);

function presetBadge(preset: PortableDevicePreset): string {
  switch (preset) {
    case "ipod_rockbox":
      return "Rockbox";
    case "echo_mini":
      return "Echo Mini";
    case "sony_walkman":
      return "MP3 USB";
    default:
      return "DAP";
  }
}

function audioModeLabel(mode: PortableAudioMode): string {
  switch (mode) {
    case "mp3320":
      return "MP3 320 kbps";
    case "mp3192":
      return "MP3 192 kbps";
    default:
      return "Original (Lossless)";
  }
}

function artworkModeLabel(mode: PortableArtworkMode): string {
  switch (mode) {
    case "embed_baseline":
      return "Embutida Baseline";
    case "none":
      return "Sem capa";
    default:
      return "cover.jpg Baseline";
  }
}

function fmtBytes(bytes: number): string {
  const abs = Math.abs(bytes);
  const sign = bytes < 0 ? "-" : "";
  if (abs >= 1024 ** 3) return `${sign}${(abs / 1024 ** 3).toFixed(2)} GB`;
  if (abs >= 1024 ** 2) return `${sign}${(abs / 1024 ** 2).toFixed(1)} MB`;
  if (abs >= 1024) return `${sign}${(abs / 1024).toFixed(0)} KB`;
  return `${sign}${abs} B`;
}

export function IpodView() {
  const config = useSarauStore((s) => s.config);
  const snapshot = useSarauStore((s) => s.snapshot);
  const portableProfiles = useSarauStore((s) => s.portableProfiles);
  const ipodSelection = useSarauStore((s) => s.ipodSelection);
  const ipodDevices = useSarauStore((s) => s.ipodDevices);
  const ipodCustomPath = useSarauStore((s) => s.ipodCustomPath);
  const setIpodCustomPath = useSarauStore((s) => s.setIpodCustomPath);
  const refreshIpodDevices = useSarauStore((s) => s.refreshIpodDevices);
  const refreshPortableProfiles = useSarauStore((s) => s.refreshPortableProfiles);
  const refreshPortableAlbumDevices = useSarauStore((s) => s.refreshPortableAlbumDevices);
  const setActivePortableProfile = useSarauStore((s) => s.setActivePortableProfile);
  const updateActivePortableProfile = useSarauStore((s) => s.updateActivePortableProfile);
  const createPortableProfile = useSarauStore((s) => s.createPortableProfile);
  const deletePortableProfile = useSarauStore((s) => s.deletePortableProfile);
  const updateIpodSelection = useSarauStore((s) => s.updateIpodSelection);
  const toggleIpodAlbum = useSarauStore((s) => s.toggleIpodAlbum);
  const toggleIpodArtist = useSarauStore((s) => s.toggleIpodArtist);
  const toggleIpodGenre = useSarauStore((s) => s.toggleIpodGenre);
  const navigate = useSarauStore((s) => s.navigate);
  const toggleExcludeIpodArtist = useSarauStore((s) => s.toggleExcludeIpodArtist);

  const activeProfile = useMemo(
    () =>
      portableProfiles.profiles.find((p) => p.id === portableProfiles.active_profile_id) ??
      portableProfiles.profiles[0],
    [portableProfiles],
  );
  const isRockboxProfile = activeProfile.preset === "ipod_rockbox";
  const isBuiltInProfile = BUILT_IN_PROFILE_IDS.has(activeProfile.id);

  const isTauri = isTauriEnvironment();
  const [tab, setTab] = useState<TabId>("sync");
  const [selectedMount, setSelectedMount] = useState<string>("");
  const [manualPathInput, setManualPathInput] = useState(ipodCustomPath);
  const [notice, setNotice] = useState<{ kind: "ok" | "err"; text: string } | null>(null);
  const [creatingProfile, setCreatingProfile] = useState(false);
  const [newProfileName, setNewProfileName] = useState("");
  const [newProfilePreset, setNewProfilePreset] = useState<PortableDevicePreset>("generic_dap");

  // Sync tab state
  const [quickQuery, setQuickQuery] = useState("");
  const [quickResults, setQuickResults] = useState<SearchResults | null>(null);
  const [resolving, setResolving] = useState(false);
  const [resolved, setResolved] = useState<IpodResolveResponse | null>(null);
  const [plan, setPlan] = useState<IpodSyncPlan | null>(null);
  const [syncing, setSyncing] = useState(false);
  const [progress, setProgress] = useState<IpodSyncProgress | null>(null);
  const [syncReport, setSyncReport] = useState<IpodSyncReport | null>(null);

  // Live USB device scan state
  const [deviceScan, setDeviceScan] = useState<DeviceScanResult | null>(null);
  const [scanningDevice, setScanningDevice] = useState(false);
  const [deviceFilter, setDeviceFilter] = useState("");
  const [deviceFilterMode, setDeviceFilterMode] = useState<"all" | "matched" | "unmatched">("all");
  const [confirmDeleteDir, setConfirmDeleteDir] = useState<string | null>(null);
  const [deletingDir, setDeletingDir] = useState<string | null>(null);

  // Theme tab state
  const [activateTheme, setActivateTheme] = useState(true);
  const [themeBusy, setThemeBusy] = useState(false);

  // Scrobbles tab state
  const [scrobbleLog, setScrobbleLog] = useState<ParsedScrobbleLog | null>(null);
  const [scrobbleBusy, setScrobbleBusy] = useState(false);
  const [forwardNavidrome, setForwardNavidrome] = useState(true);
  const [archiveAfter, setArchiveAfter] = useState(true);
  const [importReport, setImportReport] = useState<ImportScrobblesResponse | null>(null);

  // Artwork inspector tab state
  const [inspection, setInspection] = useState<IpodAlbumInspection[] | null>(null);
  const [inspectBusy, setInspectBusy] = useState(false);
  const [optimizeBusy, setOptimizeBusy] = useState(false);
  const [optimizeReport, setOptimizeReport] = useState<ArtworkOptimizeResult | null>(null);
  const [junkReport, setJunkReport] = useState<IpodJunkReport | null>(null);
  const [junkBusy, setJunkBusy] = useState(false);

  const deviceMatchesProfile = (dev: (typeof ipodDevices)[number], profile: typeof activeProfile) => {
    if (dev.device_kind && dev.device_kind === profile.preset) return true;
    const hint = profile.mount_hint.trim().toUpperCase();
    if (hint && dev.label.toUpperCase().includes(hint)) return true;
    if (profile.preset === "ipod_rockbox" && dev.has_rockbox) return true;
    return false;
  };

  const activeDevice = useMemo(() => {
    if (ipodDevices.length === 0) return null;
    if (selectedMount) {
      const manual = ipodDevices.find((d) => d.mount_path === selectedMount);
      if (manual) return manual;
    }
    const matched = ipodDevices.find((d) => deviceMatchesProfile(d, activeProfile));
    return matched ?? ipodDevices[0];
  }, [ipodDevices, selectedMount, activeProfile]);

  const currentTrack =
    snapshot && snapshot.current_index !== null
      ? (snapshot.queue[snapshot.current_index] ?? null)
      : null;

  useEffect(() => {
    void refreshPortableProfiles();
    void refreshIpodDevices();
  }, [refreshPortableProfiles, refreshIpodDevices]);

  useEffect(() => {
    if (!isRockboxProfile && (tab === "theme" || tab === "scrobbles")) {
      setTab("sync");
    }
  }, [isRockboxProfile, tab]);

  useEffect(() => {
    // Clear stale dry-run plan when switching profiles so numbers always match active rules.
    setResolved(null);
    setPlan(null);
    setSyncReport(null);
    setInspection(null);
    setOptimizeReport(null);
    setJunkReport(null);
    const matched = ipodDevices.find((d) => deviceMatchesProfile(d, activeProfile));
    if (matched) setSelectedMount(matched.mount_path);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeProfile.id]);

  useEffect(() => {
    if (!isTauri) return;
    let dispose: (() => void) | null = null;
    void tauriListen<IpodSyncProgress>("ipod-sync-progress", (evt) => {
      setProgress(evt);
    }).then((fn) => {
      dispose = fn;
    });
    return () => {
      dispose?.();
    };
  }, [isTauri]);

  useEffect(() => {
    const q = quickQuery.trim();
    if (q.length < 2) {
      setQuickResults(null);
      return;
    }
    let cancelled = false;
    const id = window.setTimeout(() => {
      searchLibrary(config, q)
        .then((res) => {
          if (!cancelled) setQuickResults(res);
        })
        .catch(() => {});
    }, 220);
    return () => {
      cancelled = true;
      window.clearTimeout(id);
    };
  }, [config, quickQuery]);

  const runDeviceScan = async (mountPathOverride?: string) => {
    const mountPath = mountPathOverride ?? activeDevice?.mount_path;
    if (!mountPath || !isTauri) {
      setDeviceScan(null);
      return;
    }
    setScanningDevice(true);
    try {
      const result = await scanAndReconcilePortableDevice(config, activeProfile, mountPath);
      setDeviceScan(result);
      void refreshPortableProfiles();
      void refreshPortableAlbumDevices();
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao escanear álbuns no dispositivo.",
      });
    } finally {
      setScanningDevice(false);
    }
  };

  useEffect(() => {
    if (!isTauri || !activeDevice?.mount_path) {
      setDeviceScan(null);
      return;
    }
    let cancelled = false;
    setScanningDevice(true);
    setConfirmDeleteDir(null);
    scanAndReconcilePortableDevice(config, activeProfile, activeDevice.mount_path)
      .then((result) => {
        if (cancelled) return;
        setDeviceScan(result);
        void refreshPortableProfiles();
        void refreshPortableAlbumDevices();
      })
      .catch(() => {
        if (!cancelled) setDeviceScan(null);
      })
      .finally(() => {
        if (!cancelled) setScanningDevice(false);
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [activeDevice?.mount_path, activeProfile.id, isTauri]);

  const handleDeleteDeviceAlbum = async (relDir: string, displayName: string) => {
    if (!activeDevice) return;
    setDeletingDir(relDir);
    setNotice(null);
    try {
      const freed = await portableDeleteAlbumDir(activeDevice.mount_path, relDir);
      setConfirmDeleteDir(null);
      setNotice({
        kind: "ok",
        text: `"${displayName}" removido do dispositivo (${fmtBytes(freed)} liberados). Seu servidor permanece intacto.`,
      });
      await refreshIpodDevices();
      await runDeviceScan(activeDevice.mount_path);
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao remover álbum do dispositivo.",
      });
    } finally {
      setDeletingDir(null);
    }
  };

  const filteredDeviceItems = useMemo(() => {
    if (!deviceScan) return [];
    const q = deviceFilter.trim().toLowerCase();
    return deviceScan.items.filter((entry) => {
      if (deviceFilterMode === "matched" && !entry.album) return false;
      if (deviceFilterMode === "unmatched" && entry.album) return false;
      if (!q) return true;
      const title = (entry.album?.name ?? entry.scanned.tag_album ?? entry.scanned.folder_album).toLowerCase();
      const artist = (entry.album?.artist ?? entry.scanned.tag_album_artist ?? entry.scanned.tag_artist ?? entry.scanned.folder_artist).toLowerCase();
      return title.includes(q) || artist.includes(q);
    });
  }, [deviceScan, deviceFilter, deviceFilterMode]);

  const selectionTotalCount =
    ipodSelection.album_ids.length +
    ipodSelection.artist_ids.length +
    ipodSelection.genres.length +
    ipodSelection.playlist_ids.length;

  const handlePreviewPlan = async () => {
    setNotice(null);
    setSyncReport(null);
    setResolving(true);
    try {
      const budgetBytes = activeDevice
        ? Math.max(
            0,
            activeDevice.free_bytes - ipodSelection.reserve_free_mb * 1024 * 1024,
          )
        : undefined;
      const res = await resolvePortableProfile(config, {
        profile: activeProfile,
        budget_bytes: budgetBytes,
      });
      setResolved(res);
      if (activeDevice && isTauri) {
        const p = await ipodPlanSync(
          activeDevice.mount_path,
          res.tracks,
          res.playlists,
          ipodSelection.delete_unselected,
        );
        setPlan(p);
      } else {
        setPlan(null);
      }
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao calcular plano de sync.",
      });
    } finally {
      setResolving(false);
    }
  };

  const handleExecuteSync = async () => {
    if (!activeDevice) {
      setNotice({ kind: "err", text: "Conecte o dispositivo ou informe uma pasta manualmente." });
      return;
    }
    setNotice(null);
    setSyncReport(null);
    setSyncing(true);
    try {
      let current = resolved;
      if (!current) {
        const budgetBytes = Math.max(
          0,
          activeDevice.free_bytes - ipodSelection.reserve_free_mb * 1024 * 1024,
        );
        current = await resolvePortableProfile(config, {
          profile: activeProfile,
          budget_bytes: budgetBytes,
        });
        setResolved(current);
      }
      const report = await ipodExecuteSync({
        mountPath: activeDevice.mount_path,
        hubUrl: config.hubUrl,
        token: config.authToken,
        tracks: current.tracks,
        playlists: current.playlists,
        deleteUnselected: ipodSelection.delete_unselected,
        artworkMaxPx: ipodSelection.artwork_max_px,
        stripHeavyEmbeddedArt: ipodSelection.strip_heavy_embedded_art,
        audioMode: activeProfile.audio_mode,
        artworkMode: activeProfile.artwork_mode,
        sanitizeTags: activeProfile.sanitize_tags,
        collapseGenres: activeProfile.collapse_genres,
      });
      setSyncReport(report);
      if (!report.cancelled) {
        void runDeviceScan(activeDevice.mount_path);
      }
      setNotice({
        kind: report.cancelled ? "err" : "ok",
        text: report.cancelled
          ? "Sincronização cancelada."
          : `Concluído (${activeProfile.name}): ${report.copied_tracks} copiadas, ${report.covers_written} capas, ${report.playlists_written} playlists.`,
      });
      void refreshIpodDevices();
      void handlePreviewPlan();
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Falha durante sincronização.",
      });
    } finally {
      setSyncing(false);
    }
  };

  const handleInstallTheme = async () => {
    if (!activeDevice) {
      setNotice({ kind: "err", text: "Conecte o iPod (ou aponte uma pasta .rockbox)." });
      return;
    }
    setThemeBusy(true);
    setNotice(null);
    try {
      const res = await ipodInstallTheme(
        activeDevice.mount_path,
        ipodSelection.rockbox_tint,
        activateTheme,
      );
      setNotice({
        kind: "ok",
        text: `Tema Sarau (${(isVfdTint(res.tint as RockboxTint) ? ROCKBOX_VFD_TINT_META : ROCKBOX_TINT_META)[baseTintOf(res.tint as RockboxTint)]?.label ?? res.tint}) instalado (${res.files_written} arquivos)${res.activated ? " e ativado no config.cfg!" : "."}`,
      });
      void refreshIpodDevices();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao instalar." });
    } finally {
      setThemeBusy(false);
    }
  };

  const handleInstallEchoPodThemes = async () => {
    if (!activeDevice) {
      setNotice({ kind: "err", text: "Conecte o cartão SD do Echo Mini primeiro." });
      return;
    }
    setThemeBusy(true);
    setNotice(null);
    try {
      const res = await portableInstallEchopodThemes(activeDevice.mount_path);
      setNotice({
        kind: "ok",
        text: `Temas Sarau K7 & Sarau K7 VFD instalados em /Themes (${res.files_written} arquivos). Ative em Settings → Display → Theme no EchoPod.`,
      });
    } catch (err) {
      setNotice({
        kind: "err",
        text: err instanceof Error ? err.message : "Erro ao instalar temas EchoPod.",
      });
    } finally {
      setThemeBusy(false);
    }
  };

  const handleInstallAllThemes = async () => {
    if (!activeDevice) {
      setNotice({ kind: "err", text: "Conecte o iPod (ou aponte uma pasta .rockbox)." });
      return;
    }
    setThemeBusy(true);
    setNotice(null);
    try {
      const res = await ipodInstallAllThemes(
        activeDevice.mount_path,
        ipodSelection.rockbox_tint,
        activateTheme,
      );
      setNotice({
        kind: "ok",
        text: `Todos os 10 temas Sarau instalados (${res.files_written} arquivos)${res.activated ? ` e ${(isVfdTint(res.tint as RockboxTint) ? ROCKBOX_VFD_TINT_META : ROCKBOX_TINT_META)[baseTintOf(res.tint as RockboxTint)]?.label ?? res.tint} ativado!` : "."}`,
      });
      void refreshIpodDevices();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao instalar." });
    } finally {
      setThemeBusy(false);
    }
  };

  const handleScanJunk = async () => {
    if (!activeDevice) return;
    setJunkBusy(true);
    try {
      setJunkReport(await ipodScanJunk(activeDevice.mount_path));
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao escanear lixo." });
    } finally {
      setJunkBusy(false);
    }
  };

  const handleCleanJunk = async () => {
    if (!activeDevice) return;
    setJunkBusy(true);
    setNotice(null);
    try {
      const rep = await ipodCleanJunk(activeDevice.mount_path);
      setJunkReport({
        fsck_count: 0,
        fsck_bytes: 0,
        trash_bytes: 0,
        stray_lrc_count: 0,
        temp_files_count: 0,
        temp_files_bytes: 0,
        total_bytes: 0,
      });
      setNotice({
        kind: "ok",
        text: `Limpeza concluída: ${fmtBytes(rep.total_bytes)} liberados (${rep.fsck_count} FSCK, ${rep.stray_lrc_count} .lrc).`,
      });
      void refreshIpodDevices();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao limpar." });
    } finally {
      setJunkBusy(false);
    }
  };

  const handleExportZip = async () => {
    setThemeBusy(true);
    setNotice(null);
    try {
      const path = await ipodExportThemeZip(ipodSelection.rockbox_tint);
      setNotice({
        kind: "ok",
        text: `Pacote salvo em ${path} — extraia na raiz do iPod e ative o tema no Rockbox.`,
      });
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao exportar zip." });
    } finally {
      setThemeBusy(false);
    }
  };

  const handleReadScrobbles = async () => {
    if (!activeDevice) return;
    setScrobbleBusy(true);
    setNotice(null);
    try {
      const log = await ipodReadScrobbles(activeDevice.mount_path);
      setScrobbleLog(log);
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao ler log." });
    } finally {
      setScrobbleBusy(false);
    }
  };

  const handleImportScrobbles = async () => {
    if (!activeDevice || !scrobbleLog || scrobbleLog.entries.length === 0) return;
    setScrobbleBusy(true);
    setNotice(null);
    try {
      const rep = await importRockboxScrobbles(config, {
        entries: scrobbleLog.entries,
        device_name: activeDevice.target
          ? `iPod (${activeDevice.target})`
          : "iPod 5.5G (Rockbox)",
        forward_to_navidrome: forwardNavidrome,
      });
      setImportReport(rep);
      if (archiveAfter && rep.imported + rep.duplicates > 0) {
        await ipodArchiveScrobbles(activeDevice.mount_path);
        setScrobbleLog({ ...scrobbleLog, exists: false, listened_count: 0, entries: [] });
        void refreshIpodDevices();
      }
      setNotice({
        kind: "ok",
        text: `Importação concluída: ${rep.imported} plays adicionados ao Sarau Wrapped (${rep.duplicates} duplicados, ${rep.unmatched} não encontrados).`,
      });
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao importar." });
    } finally {
      setScrobbleBusy(false);
    }
  };

  const handleInspectArtwork = async () => {
    if (!activeDevice) return;
    setInspectBusy(true);
    setOptimizeReport(null);
    setNotice(null);
    try {
      const list = await ipodInspectAlbums(activeDevice.mount_path, ipodSelection.artwork_max_px);
      setInspection(list);
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao inspecionar." });
    } finally {
      setInspectBusy(false);
    }
  };

  const handleOptimizeArtwork = async () => {
    if (!activeDevice) return;
    setOptimizeBusy(true);
    setNotice(null);
    try {
      const rep = await ipodOptimizeArtwork(
        activeDevice.mount_path,
        ipodSelection.artwork_max_px,
        ipodSelection.strip_heavy_embedded_art,
      );
      setOptimizeReport(rep);
      setNotice({
        kind: "ok",
        text: `Capas otimizadas: ${rep.covers_optimized} | Tags pesadas limpas: ${rep.embedded_stripped_files} | Economia est.: ${fmtBytes(rep.bytes_saved_est)}.`,
      });
      void handleInspectArtwork();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao otimizar." });
    } finally {
      setOptimizeBusy(false);
    }
  };

  const handleEject = async () => {
    if (!activeDevice) return;
    setNotice(null);
    try {
      await ipodEjectDevice(activeDevice.mount_path);
      setNotice({ kind: "ok", text: `${activeDevice.label} ejetado com segurança.` });
      void refreshIpodDevices();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro ao ejetar." });
    }
  };

  const handleToggleRockboxCfg = async (scrobbler: boolean, tagcache: boolean) => {
    if (!activeDevice) return;
    try {
      await ipodConfigureRockbox(activeDevice.mount_path, scrobbler, tagcache);
      setNotice({ kind: "ok", text: "config.cfg do Rockbox atualizado com sucesso." });
      void refreshIpodDevices();
    } catch (err) {
      setNotice({ kind: "err", text: err instanceof Error ? err.message : "Erro no config.cfg." });
    }
  };

  const handleCreateProfile = async () => {
    const trimmed = newProfileName.trim();
    if (!trimmed) return;
    await createPortableProfile(trimmed, newProfilePreset);
    setNewProfileName("");
    setNewProfilePreset("generic_dap");
    setCreatingProfile(false);
    setNotice({ kind: "ok", text: `Perfil "${trimmed}" criado.` });
  };

  const usedPct =
    activeDevice && activeDevice.total_bytes > 0
      ? Math.min(100, Math.round((activeDevice.used_bytes / activeDevice.total_bytes) * 100))
      : 0;

  return (
    <div className="flex flex-col gap-6 pb-12">
      {/* Header */}
      <header className="flex flex-wrap items-end justify-between gap-4 border-b border-border-subtle pb-5">
        <div className="flex flex-col gap-1">
          <div className="flex items-center gap-2 text-xs font-medium text-ink-subtle">
            <span className="sarau-square-dot" />
            <span>
              {activeProfile.name} · {audioModeLabel(activeProfile.audio_mode)} ·{" "}
              {artworkModeLabel(activeProfile.artwork_mode)}
            </span>
          </div>
          <h1 className="text-3xl font-semibold tracking-tight text-ink">Portáteis &amp; DAPs</h1>
          <p className="text-sm text-ink-muted">
            Perfis independentes para cada player — formato, capas, pasta e tags aplicados só na
            cópia portátil (sem alterar o servidor).
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            onClick={() => void refreshIpodDevices()}
            className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface px-3.5 py-2 text-xs font-medium text-ink hover:bg-surface-hover"
          >
            <RefreshCw className="h-3.5 w-3.5 text-accent" />
            <span>Detectar USB</span>
          </button>
          {activeDevice && !activeDevice.is_custom_path && isTauri && (
            <button
              type="button"
              onClick={() => void handleEject()}
              className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface px-3.5 py-2 text-xs font-medium text-ink hover:bg-surface-hover"
            >
              <Unplug className="h-3.5 w-3.5 text-ink-muted" />
              <span>Ejetar</span>
            </button>
          )}
        </div>
      </header>

      {/* Profile Switcher Strip */}
      <section className="flex flex-col gap-2.5">
        <div className="flex flex-wrap items-center gap-2">
          {portableProfiles.profiles.map((p) => {
            const active = p.id === activeProfile.id;
            const connected = ipodDevices.some((d) => deviceMatchesProfile(d, p));
            return (
              <button
                key={p.id}
                type="button"
                onClick={() => void setActivePortableProfile(p.id)}
                className={`btn-press inline-flex items-center gap-2 rounded-[8px] border px-3 py-2 text-xs font-semibold transition-colors ${
                  active
                    ? "border-accent-border bg-accent-soft text-accent-strong"
                    : "border-border-subtle bg-surface text-ink-muted hover:border-border hover:text-ink"
                }`}
              >
                <span
                  className={`h-1.5 w-1.5 rounded-full ${
                    connected ? "bg-ok" : active ? "bg-accent" : "bg-ink-subtle/40"
                  }`}
                  aria-hidden="true"
                />
                <span>{p.name}</span>
                <span className="rounded-[3px] border border-current/20 px-1 py-0.2 text-[10px] font-medium opacity-75">
                  {presetBadge(p.preset)}
                </span>
              </button>
            );
          })}

          <button
            type="button"
            onClick={() => setCreatingProfile((v) => !v)}
            className="btn-press inline-flex items-center gap-1.5 rounded-[8px] border border-dashed border-border px-3 py-2 text-xs font-medium text-ink-muted hover:border-accent-border hover:text-ink"
          >
            <Plus className="h-3.5 w-3.5" />
            <span>Novo perfil</span>
          </button>

          {!isBuiltInProfile && (
            <button
              type="button"
              onClick={() => void deletePortableProfile(activeProfile.id)}
              title="Excluir perfil customizado"
              className="btn-press ml-auto inline-flex items-center gap-1 rounded-[6px] border border-danger/30 px-2.5 py-1.5 text-[11px] font-medium text-danger hover:bg-danger-soft"
            >
              <Trash2 className="h-3 w-3" />
              <span>Remover perfil</span>
            </button>
          )}
        </div>

        {creatingProfile && (
          <div className="flex flex-wrap items-center gap-2 rounded-[8px] border border-border-subtle bg-surface p-3">
            <input
              type="text"
              value={newProfileName}
              onChange={(e) => setNewProfileName(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") void handleCreateProfile();
              }}
              placeholder="Nome (ex: Cartão SD do carro)"
              className="min-w-[200px] flex-1 rounded-[6px] border border-border bg-bg px-3 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
            />
            <select
              value={newProfilePreset}
              onChange={(e) => setNewProfilePreset(e.target.value as PortableDevicePreset)}
              className="rounded-[6px] border border-border bg-bg px-2.5 py-1.5 text-xs text-ink"
            >
              <option value="generic_dap">Genérico (DAP)</option>
              <option value="ipod_rockbox">iPod / Rockbox</option>
              <option value="echo_mini">Echo Mini</option>
              <option value="sony_walkman">Sony Walkman / MP3 USB</option>
            </select>
            <button
              type="button"
              onClick={() => void handleCreateProfile()}
              disabled={!newProfileName.trim()}
              className="btn-press rounded-[6px] bg-accent px-3 py-1.5 text-xs font-semibold text-accent-ink disabled:opacity-50"
            >
              Criar
            </button>
            <button
              type="button"
              onClick={() => setCreatingProfile(false)}
              className="btn-press rounded-[6px] border border-border px-2.5 py-1.5 text-xs text-ink-muted hover:text-ink"
            >
              Cancelar
            </button>
          </div>
        )}
      </section>

      {/* Device Status Strip */}
      <section className="rounded-[10px] border border-border-subtle bg-surface p-4">
        {activeDevice ? (
          <div className="flex flex-col gap-3">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center gap-3">
                <div className="flex h-10 w-10 items-center justify-center rounded-[8px] border border-accent-border bg-accent-soft text-accent-strong">
                  <HardDrive className="h-5 w-5" />
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-sm font-semibold text-ink">{activeDevice.label}</span>
                    <span className="inline-flex items-center gap-1 rounded-[4px] bg-ok-soft px-1.5 py-0.5 text-[10px] font-semibold text-ok">
                      Conectado
                    </span>
                    {activeDevice.is_custom_path && (
                      <span className="rounded-[4px] border border-border px-1.5 py-0.5 text-[10px] text-ink-muted">
                        Pasta manual
                      </span>
                    )}
                  </div>
                  <div className="text-xs text-ink-muted tabular-nums">
                    {activeDevice.device_kind
                      ? presetBadge(activeDevice.device_kind as PortableDevicePreset)
                      : activeDevice.target ?? "USB"}
                    {activeDevice.version ? ` · v${activeDevice.version}` : ""}
                    {activeDevice.memory_mb ? ` · ${activeDevice.memory_mb} MB RAM` : ""}
                    {activeDevice.pending_scrobbles > 0
                      ? ` · ${activeDevice.pending_scrobbles} scrobbles pendentes`
                      : ""}
                  </div>
                </div>
              </div>
              <div className="text-right text-xs tabular-nums">
                <div className="font-semibold text-ink">
                  {fmtBytes(activeDevice.free_bytes)} livres
                </div>
                <div className="text-ink-subtle">
                  de {fmtBytes(activeDevice.total_bytes)} ({usedPct}% usado)
                </div>
              </div>
            </div>
            {ipodDevices.length > 1 && (
              <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                <Usb className="h-3.5 w-3.5 text-ink-subtle" />
                <span className="text-ink-subtle">Destino USB:</span>
                {ipodDevices.map((d) => (
                  <button
                    key={d.mount_path}
                    type="button"
                    onClick={() => setSelectedMount(d.mount_path)}
                    className={`rounded-[4px] border px-2 py-0.5 font-medium ${
                      activeDevice.mount_path === d.mount_path
                        ? "border-accent-border bg-accent-soft text-accent-strong"
                        : "border-border-subtle text-ink-muted hover:text-ink"
                    }`}
                  >
                    {d.label}
                  </button>
                ))}
              </div>
            )}
            <div className="h-1.5 w-full overflow-hidden rounded-[2px] bg-surface-elevated">
              <div
                className="h-full bg-accent transition-all duration-300"
                style={{ width: `${usedPct}%` }}
              />
            </div>
          </div>
        ) : (
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-start gap-3">
              <HardDrive className="mt-0.5 h-5 w-5 shrink-0 text-ink-subtle" />
              <div>
                <div className="text-sm font-medium text-ink">
                  {isTauri
                    ? "Nenhum dispositivo portátil detectado no momento"
                    : "Abra no Sarau Desktop para acessar o USB do dispositivo"}
                </div>
                <p className="text-xs text-ink-muted">
                  Você já pode ajustar regras, montar a seleção de cada perfil e simular o espaço
                  mesmo sem o cabo conectado.
                </p>
              </div>
            </div>
            {isTauri && (
              <div className="flex items-center gap-2">
                <input
                  type="text"
                  value={manualPathInput}
                  onChange={(e) => setManualPathInput(e.target.value)}
                  placeholder="/caminho/pasta-rockbox"
                  className="w-48 rounded-[6px] border border-border bg-bg px-2.5 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
                />
                <button
                  type="button"
                  onClick={() => setIpodCustomPath(manualPathInput)}
                  className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover"
                >
                  <FolderOpen className="h-3.5 w-3.5 text-accent" />
                  <span>Apontar</span>
                </button>
              </div>
            )}
          </div>
        )}
      </section>

      {notice && (
        <div
          className={`flex items-center justify-between gap-3 rounded-[6px] border px-3.5 py-2.5 text-xs font-medium ${
            notice.kind === "ok"
              ? "border-ok/35 bg-ok-soft text-ok"
              : "border-danger/35 bg-danger-soft text-danger"
          }`}
        >
          <span>{notice.text}</span>
          <button type="button" onClick={() => setNotice(null)} aria-label="Fechar aviso">
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      )}

      {/* Sub-tabs */}
      <div className="flex flex-wrap gap-1 border-b border-border-subtle pb-2">
        {(
          [
            { id: "sync", label: "Sincronizar", icon: Upload, show: true },
            { id: "theme", label: "Tema Sarau (Rockbox)", icon: Palette, show: isRockboxProfile },
            { id: "scrobbles", label: "Scrobbles → Wrapped", icon: Activity, show: isRockboxProfile },
            { id: "artwork", label: "Inspetor & Capas", icon: ImageIcon, show: true },
          ] as const
        )
          .filter((item) => item.show)
          .map(({ id, label, icon: Icon }) => {
          const active = tab === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => setTab(id)}
              className={`btn-press inline-flex items-center gap-2 rounded-[6px] px-3.5 py-2 text-xs font-semibold ${
                active
                  ? "bg-surface-active text-ink"
                  : "text-ink-muted hover:bg-surface-hover hover:text-ink"
              }`}
            >
              <Icon className={`h-3.5 w-3.5 ${active ? "text-accent-strong" : ""}`} />
              <span>{label}</span>
              {id === "sync" && selectionTotalCount > 0 && (
                <span className="rounded-[3px] bg-accent-soft px-1.5 py-0.2 text-[10px] text-accent-strong tabular-nums">
                  {selectionTotalCount}
                </span>
              )}
              {id === "scrobbles" && (activeDevice?.pending_scrobbles ?? 0) > 0 && (
                <span className="rounded-[3px] bg-ok-soft px-1.5 py-0.2 text-[10px] text-ok tabular-nums">
                  {activeDevice?.pending_scrobbles}
                </span>
              )}
            </button>
          );
        })}
      </div>

      {/* TAB 1: SELECTIVE SYNC */}
      {tab === "sync" && (
        <div className="grid grid-cols-1 gap-6 lg:grid-cols-[minmax(0,1fr)_340px]">
          <div className="flex flex-col gap-5">
            {/* Live albums currently stored on the connected device */}
            {activeDevice && isTauri && (
              <div className="rounded-[10px] border border-border-subtle bg-surface p-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex flex-col gap-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="text-sm font-semibold text-ink">
                        No dispositivo agora ({activeDevice.label})
                      </h2>
                      {deviceScan && (
                        <>
                          <span className="inline-flex items-center gap-1 rounded-[4px] bg-ok-soft px-2 py-0.5 text-[10px] font-semibold text-ok tabular-nums">
                            {deviceScan.matchedCount} reconhecidos no Sarau
                          </span>
                          {deviceScan.unmatchedCount > 0 && (
                            <span className="inline-flex items-center rounded-[4px] border border-border px-2 py-0.5 text-[10px] font-medium text-ink-muted tabular-nums">
                              {deviceScan.unmatchedCount} fora do catálogo
                            </span>
                          )}
                        </>
                      )}
                    </div>
                    <p className="text-xs text-ink-muted tabular-nums">
                      {scanningDevice && !deviceScan
                        ? "Lendo álbuns presentes no dispositivo..."
                        : deviceScan
                          ? `${deviceScan.items.length} álbuns · ${deviceScan.totalTracks} faixas · ${fmtBytes(deviceScan.totalBytes)}`
                          : "Aguardando varredura do dispositivo."}
                    </p>
                  </div>

                  <button
                    type="button"
                    disabled={scanningDevice}
                    onClick={() => void runDeviceScan()}
                    className="btn-press inline-flex items-center gap-1.5 rounded-[6px] border border-border bg-bg px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
                  >
                    {scanningDevice ? (
                      <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                    ) : (
                      <RefreshCw className="h-3.5 w-3.5 text-accent" />
                    )}
                    <span>Reescanear</span>
                  </button>
                </div>

                {deviceScan && deviceScan.items.length > 0 && (
                  <>
                    <div className="mt-3 flex flex-wrap items-center gap-2">
                      <div className="relative min-w-[200px] flex-1">
                        <Search className="pointer-events-none absolute top-1/2 left-2.5 h-3.5 w-3.5 -translate-y-1/2 text-ink-subtle" />
                        <input
                          type="search"
                          value={deviceFilter}
                          onChange={(e) => setDeviceFilter(e.target.value)}
                          placeholder={`Filtrar álbuns no ${activeDevice.label}...`}
                          className="w-full rounded-[6px] border border-border bg-bg py-1.5 pr-3 pl-8 text-xs text-ink placeholder:text-ink-subtle"
                        />
                      </div>
                      <div className="inline-flex rounded-[6px] border border-border bg-bg p-0.5 text-[11px] font-medium">
                        {(
                          [
                            ["all", "Todos"],
                            ["matched", "No Sarau"],
                            ["unmatched", "Fora do catálogo"],
                          ] as const
                        ).map(([mode, label]) => (
                          <button
                            key={mode}
                            type="button"
                            onClick={() => setDeviceFilterMode(mode)}
                            className={`btn-press rounded-[4px] px-2.5 py-1 ${
                              deviceFilterMode === mode
                                ? "bg-surface-active text-ink font-semibold"
                                : "text-ink-muted hover:text-ink"
                            }`}
                          >
                            {label}
                          </button>
                        ))}
                      </div>
                    </div>

                    <div className="mt-3 flex max-h-[420px] flex-col gap-1.5 overflow-y-auto pr-1">
                      {filteredDeviceItems.length === 0 ? (
                        <div className="rounded-[6px] border border-border-subtle bg-bg/50 px-3 py-6 text-center text-xs text-ink-subtle">
                          Nenhum álbum encontrado com esse filtro.
                        </div>
                      ) : (
                        filteredDeviceItems.map((entry) => {
                          const { scanned, album } = entry;
                          const displayTitle =
                            album?.name ?? scanned.tag_album ?? scanned.folder_album;
                          const displayArtist =
                            album?.artist ??
                            scanned.tag_album_artist ??
                            scanned.tag_artist ??
                            scanned.folder_artist;
                          const displayYear = album?.year ?? scanned.year ?? null;
                          const inSelection = album
                            ? ipodSelection.album_ids.includes(album.id)
                            : false;
                          const isConfirming = confirmDeleteDir === scanned.rel_dir;
                          const isDeleting = deletingDir === scanned.rel_dir;

                          return (
                            <div
                              key={scanned.rel_dir}
                              className="flex items-center justify-between gap-3 rounded-[6px] border border-border-subtle bg-bg/60 px-2.5 py-2 hover:border-border"
                            >
                              <div className="flex min-w-0 items-center gap-3">
                                {album?.cover_art_id ? (
                                  <img
                                    src={buildCoverUrl(config, album.cover_art_id, 96) ?? undefined}
                                    alt={displayTitle}
                                    loading="lazy"
                                    className="h-10 w-10 shrink-0 rounded-[4px] border border-border-subtle object-cover"
                                  />
                                ) : (
                                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-[4px] border border-border-subtle bg-surface text-ink-subtle">
                                    <Disc3 className="h-4 w-4" />
                                  </div>
                                )}
                                <div className="min-w-0">
                                  {album ? (
                                    <button
                                      type="button"
                                      onClick={() => navigate({ name: "album", id: album.id })}
                                      className="block max-w-full truncate text-left text-xs font-semibold text-ink hover:text-accent-strong"
                                    >
                                      {displayTitle}
                                    </button>
                                  ) : (
                                    <div className="truncate text-xs font-semibold text-ink">
                                      {displayTitle}
                                    </div>
                                  )}
                                  <div className="flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[11px] text-ink-muted tabular-nums">
                                    <span className="truncate">{displayArtist || "Desconhecido"}</span>
                                    {displayYear ? <span>· {displayYear}</span> : null}
                                    <span>· {scanned.track_count} faixas</span>
                                    <span>· {fmtBytes(scanned.total_size_bytes)}</span>
                                    <span className="rounded-[3px] border border-border-subtle bg-surface px-1 py-0 text-[9px] font-semibold text-ink-subtle">
                                      {scanned.audio_format}
                                    </span>
                                  </div>
                                </div>
                              </div>

                              <div className="flex shrink-0 items-center gap-1.5">
                                {album && (
                                  <button
                                    type="button"
                                    onClick={() => void toggleIpodAlbum(album.id)}
                                    className={`btn-press inline-flex items-center gap-1 rounded-[4px] border px-2 py-1 text-[10px] font-semibold ${
                                      inSelection
                                        ? "border-accent-border bg-accent-soft text-accent-strong"
                                        : "border-border text-ink-muted hover:text-ink"
                                    }`}
                                  >
                                    {inSelection && <Check className="h-3 w-3" />}
                                    <span>{inSelection ? "Na seleção" : "+ Seleção"}</span>
                                  </button>
                                )}

                                {isConfirming ? (
                                  <div className="inline-flex items-center gap-1">
                                    <button
                                      type="button"
                                      disabled={isDeleting}
                                      onClick={() =>
                                        void handleDeleteDeviceAlbum(scanned.rel_dir, displayTitle)
                                      }
                                      className="btn-press rounded-[4px] bg-danger px-2 py-1 text-[10px] font-semibold text-white disabled:opacity-50"
                                    >
                                      {isDeleting ? "Removendo..." : "Confirmar?"}
                                    </button>
                                    <button
                                      type="button"
                                      onClick={() => setConfirmDeleteDir(null)}
                                      className="btn-press rounded-[4px] border border-border px-1.5 py-1 text-[10px] text-ink-muted hover:text-ink"
                                    >
                                      Cancelar
                                    </button>
                                  </div>
                                ) : (
                                  <button
                                    type="button"
                                    title="Remover somente do dispositivo (não altera o servidor)"
                                    onClick={() => setConfirmDeleteDir(scanned.rel_dir)}
                                    className="btn-press inline-flex items-center gap-1 rounded-[4px] border border-border-subtle px-2 py-1 text-[10px] font-medium text-ink-subtle hover:border-danger/45 hover:text-danger"
                                  >
                                    <Trash2 className="h-3 w-3" />
                                    <span className="hidden sm:inline">Remover</span>
                                  </button>
                                )}
                              </div>
                            </div>
                          );
                        })
                      )}
                    </div>
                  </>
                )}

                {deviceScan && deviceScan.items.length === 0 && !scanningDevice && (
                  <p className="mt-2 text-xs text-ink-subtle">
                    Nenhum álbum encontrado na pasta de músicas deste dispositivo.
                  </p>
                )}
              </div>
            )}

            {/* Top N Artists Auto-Discography */}
            <div className="rounded-[10px] border border-border-subtle bg-surface p-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-sm font-semibold text-ink">
                    Top Artistas automáticos (discografia completa)
                  </h2>
                  <p className="text-xs text-ink-muted">
                    Inclui sempre os álbuns dos artistas que você mais ouve no Sarau.
                  </p>
                </div>
                <div className="inline-flex rounded-[6px] border border-border bg-bg p-0.5 text-xs font-medium">
                  {[0, 5, 10, 15, 20].map((n) => {
                    const active = ipodSelection.top_artists_count === n;
                    return (
                      <button
                        key={n}
                        type="button"
                        onClick={() =>
                          void updateIpodSelection({ ...ipodSelection, top_artists_count: n })
                        }
                        className={`btn-press rounded-[4px] px-2.5 py-1 tabular-nums ${
                          active
                            ? "bg-accent text-accent-ink font-semibold"
                            : "text-ink-muted hover:text-ink"
                        }`}
                      >
                        {n === 0 ? "Off" : `Top ${n}`}
                      </button>
                    );
                  })}
                </div>
              </div>

              {resolved?.top_artists && resolved.top_artists.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  {resolved.top_artists.map((a) => (
                    <button
                      key={a.id}
                      type="button"
                      onClick={() => void toggleExcludeIpodArtist(a.id)}
                      title="Clique para excluir dos Top Artistas"
                      className="btn-press inline-flex items-center gap-1.5 rounded-[4px] border border-border-subtle bg-bg/70 px-2.5 py-1 text-xs text-ink hover:border-danger/45"
                    >
                      <span className="font-medium">{a.name}</span>
                      <span className="text-[10px] text-ink-subtle tabular-nums">
                        {a.album_count} á.
                      </span>
                      <X className="h-3 w-3 text-ink-subtle" />
                    </button>
                  ))}
                </div>
              )}

              {(ipodSelection.excluded_artist_ids.length > 0 ||
                (ipodSelection.excluded_album_ids?.length ?? 0) > 0) && (
                <div className="mt-2 flex flex-wrap gap-3">
                  {ipodSelection.excluded_artist_ids.length > 0 && (
                    <button
                      type="button"
                      onClick={() =>
                        void updateIpodSelection({ ...ipodSelection, excluded_artist_ids: [] })
                      }
                      className="btn-press text-xs text-accent-strong hover:underline"
                    >
                      Restaurar {ipodSelection.excluded_artist_ids.length} artista(s) ocultado(s)
                    </button>
                  )}
                  {(ipodSelection.excluded_album_ids?.length ?? 0) > 0 && (
                    <button
                      type="button"
                      onClick={() =>
                        void updateIpodSelection({ ...ipodSelection, excluded_album_ids: [] })
                      }
                      className="btn-press text-xs text-accent-strong hover:underline"
                    >
                      Restaurar {ipodSelection.excluded_album_ids.length} álbum(ns) ocultado(s)
                    </button>
                  )}
                </div>
              )}
            </div>

            {/* Selection summary */}
            <div className="flex flex-col gap-2">
              <h2 className="px-0.5 text-xs font-semibold tracking-wide text-ink-subtle uppercase">
                Seleção para sincronizar
              </h2>
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
                {[
                  { label: "Álbuns na seleção", count: ipodSelection.album_ids.length, icon: Disc3 },
                  { label: "Artistas", count: ipodSelection.artist_ids.length, icon: Mic2 },
                  { label: "Gêneros", count: ipodSelection.genres.length, icon: Tags },
                  { label: "Playlists", count: ipodSelection.playlist_ids.length, icon: ListMusic },
                ].map(({ label, count, icon: Icon }) => (
                  <div
                    key={label}
                    className="flex items-center justify-between rounded-[8px] border border-border-subtle bg-surface px-3.5 py-3"
                  >
                    <div className="flex items-center gap-2 text-xs text-ink-muted">
                      <Icon className="h-3.5 w-3.5 text-accent" />
                      <span>{label}</span>
                    </div>
                    <span className="text-lg font-bold text-ink tabular-nums">{count}</span>
                  </div>
                ))}
              </div>
            </div>

            {/* Selected genre chips */}
            {ipodSelection.genres.length > 0 && (
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="text-xs text-ink-subtle">Gêneros marcados:</span>
                {ipodSelection.genres.map((g) => (
                  <button
                    key={g}
                    type="button"
                    onClick={() => void toggleIpodGenre(g)}
                    className="btn-press inline-flex items-center gap-1.5 rounded-[4px] border border-accent-border bg-accent-soft px-2 py-0.5 text-xs font-medium text-accent-strong"
                  >
                    <span>{g}</span>
                    <X className="h-3 w-3" />
                  </button>
                ))}
              </div>
            )}

            {/* Quick search to add albums/artists without leaving Portáteis tab */}
            <div className="rounded-[10px] border border-border-subtle bg-surface p-4">
              <div className="mb-3 flex items-center justify-between">
                <h2 className="text-sm font-semibold text-ink">
                  Adicionar à seleção · {activeProfile.name}
                </h2>
                {selectionTotalCount > 0 && (
                  <button
                    type="button"
                    onClick={() =>
                      void updateIpodSelection({
                        ...ipodSelection,
                        album_ids: [],
                        artist_ids: [],
                        genres: [],
                        playlist_ids: [],
                      })
                    }
                    className="btn-press text-xs text-ink-subtle hover:text-danger"
                  >
                    Limpar seleção
                  </button>
                )}
              </div>
              <div className="relative">
                <Search className="pointer-events-none absolute top-1/2 left-3 h-4 w-4 -translate-y-1/2 text-ink-subtle" />
                <input
                  type="search"
                  value={quickQuery}
                  onChange={(e) => setQuickQuery(e.target.value)}
                  placeholder={`Buscar álbum ou artista para ${activeProfile.name}...`}
                  className="w-full rounded-[6px] border border-border bg-bg py-2 pr-3 pl-9 text-sm text-ink placeholder:text-ink-subtle"
                />
              </div>

              {quickResults && (
                <div className="mt-3 flex flex-col gap-2">
                  {quickResults.albums.slice(0, 6).map((alb) => {
                    const checked = ipodSelection.album_ids.includes(alb.id);
                    return (
                      <button
                        key={alb.id}
                        type="button"
                        onClick={() => void toggleIpodAlbum(alb.id)}
                        className="btn-press flex items-center justify-between gap-3 rounded-[6px] border border-border-subtle bg-bg/60 px-3 py-2 text-left hover:border-accent-border"
                      >
                        <div className="min-w-0">
                          <div className="truncate text-sm font-medium text-ink">{alb.name}</div>
                          <div className="truncate text-xs text-ink-muted">
                            {alb.artist}
                            {alb.year ? ` · ${alb.year}` : ""}
                          </div>
                        </div>
                        <span
                          className={`inline-flex shrink-0 items-center gap-1 rounded-[4px] border px-2 py-0.5 text-[11px] font-semibold ${
                            checked
                              ? "border-accent-border bg-accent-soft text-accent-strong"
                              : "border-border text-ink-muted"
                          }`}
                        >
                          {checked && <Check className="h-3 w-3" />}
                          <span>{checked ? "No perfil" : "Adicionar"}</span>
                        </span>
                      </button>
                    );
                  })}
                  {quickResults.artists.slice(0, 4).map((art) => {
                    const checked = ipodSelection.artist_ids.includes(art.id);
                    return (
                      <button
                        key={art.id}
                        type="button"
                        onClick={() => void toggleIpodArtist(art.id)}
                        className="btn-press flex items-center justify-between gap-3 rounded-[6px] border border-border-subtle bg-bg/60 px-3 py-2 text-left hover:border-accent-border"
                      >
                        <div className="flex min-w-0 items-center gap-2">
                          <Mic2 className="h-3.5 w-3.5 shrink-0 text-accent" />
                          <span className="truncate text-sm font-medium text-ink">{art.name}</span>
                          <span className="text-[10px] text-ink-subtle">Artista inteiro</span>
                        </div>
                        <span
                          className={`inline-flex shrink-0 items-center gap-1 rounded-[4px] border px-2 py-0.5 text-[11px] font-semibold ${
                            checked
                              ? "border-accent-border bg-accent-soft text-accent-strong"
                              : "border-border text-ink-muted"
                          }`}
                        >
                          {checked && <Check className="h-3 w-3" />}
                          <span>{checked ? "No perfil" : "Adicionar"}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}

              <p className="mt-3 text-xs text-ink-subtle">
                Dica: os botões rápidos nas páginas da biblioteca salvam no perfil ativo ({activeProfile.name}).
              </p>
            </div>

            {/* Dry-run Plan Output */}
            {(resolved || plan) && (
              <div className="rounded-[10px] border border-border-subtle bg-surface p-4">
                <h3 className="mb-3 text-sm font-semibold text-ink">Plano diferencial (Dry-Run)</h3>
                <div className="grid grid-cols-2 gap-3 text-xs sm:grid-cols-4">
                  <div>
                    <div className="text-ink-subtle">Álbuns resolvidos</div>
                    <div className="text-base font-bold text-ink tabular-nums">
                      {resolved?.album_count ?? 0}
                    </div>
                  </div>
                  <div>
                    <div className="text-ink-subtle">A copiar</div>
                    <div className="text-base font-bold text-accent-strong tabular-nums">
                      {plan ? `+${plan.to_copy_count}` : resolved?.tracks.length ?? 0}
                    </div>
                  </div>
                  <div>
                    <div className="text-ink-subtle">Já em dia</div>
                    <div className="text-base font-bold text-ok tabular-nums">
                      {plan ? `=${plan.up_to_date_count}` : "—"}
                    </div>
                  </div>
                  <div>
                    <div className="text-ink-subtle">A remover</div>
                    <div className="text-base font-bold text-danger tabular-nums">
                      {plan ? `-${plan.to_delete_count}` : "0"}
                    </div>
                  </div>
                </div>
                <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-border-subtle pt-3 text-xs text-ink-muted tabular-nums">
                  <span>
                    Transferência estimada:{" "}
                    <strong className="text-ink">
                      {fmtBytes(plan ? plan.transfer_bytes : resolved?.total_estimated_bytes ?? 0)}
                    </strong>
                  </span>
                  {plan && (
                    <span className={plan.fits ? "text-ok" : "text-danger"}>
                      {plan.fits
                        ? `Cabe! Sobram ${fmtBytes(plan.remaining_bytes)}`
                        : `Falta espaço (${fmtBytes(plan.remaining_bytes)})`}
                    </span>
                  )}
                </div>
              </div>
            )}

            {/* Progress bar while syncing */}
            {syncing && progress && (
              <div className="rounded-[10px] border border-accent-border bg-surface p-4">
                <div className="mb-2 flex items-center justify-between gap-2 text-xs">
                  <span className="flex items-center gap-2 font-medium text-ink">
                    <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                    <span className="truncate">{progress.current_item}</span>
                  </span>
                  <span className="shrink-0 text-ink-muted tabular-nums">
                    {progress.done}/{progress.total}
                  </span>
                </div>
                <div className="h-1.5 w-full overflow-hidden rounded-[2px] bg-surface-elevated">
                  <div
                    className="h-full bg-accent transition-all duration-200"
                    style={{
                      width: `${progress.total > 0 ? Math.round((progress.done / progress.total) * 100) : 0}%`,
                    }}
                  />
                </div>
              </div>
            )}

            {syncReport && syncReport.errors.length > 0 && (
              <div className="rounded-[8px] border border-danger/35 bg-danger-soft p-3 text-xs text-danger">
                <div className="font-semibold">
                  {syncReport.errors.length} falha(s) durante a cópia:
                </div>
                <ul className="mt-1 list-disc pl-4">
                  {syncReport.errors.slice(0, 6).map((e) => (
                    <li key={e}>{e}</li>
                  ))}
                </ul>
              </div>
            )}
          </div>

          {/* Right options rail */}
          <aside className="flex flex-col gap-4 rounded-[10px] border border-border-subtle bg-surface p-4">
            <h2 className="text-sm font-semibold text-ink">Otimização &amp; Regras</h2>
            <div className="rounded-[6px] border border-border-subtle bg-bg/60 p-3 text-xs text-ink-muted">
              Aplicado apenas na cópia enviada para <strong className="text-ink">{activeProfile.name}</strong> — os arquivos originais do servidor ficam intactos.
            </div>

            <div className="flex flex-col gap-1.5 text-xs">
              <span className="font-medium text-ink">Formato de áudio</span>
              <div className="grid grid-cols-3 gap-1 rounded-[6px] border border-border bg-bg p-0.5">
                {(
                  [
                    ["raw", "Raw / Lossless"],
                    ["mp3320", "MP3 320"],
                    ["mp3192", "MP3 192"],
                  ] as const
                ).map(([mode, label]) => {
                  const active = activeProfile.audio_mode === mode;
                  return (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => void updateActivePortableProfile({ audio_mode: mode })}
                      className={`btn-press rounded-[4px] px-1.5 py-1.5 text-[11px] font-medium ${
                        active ? "bg-accent text-accent-ink font-semibold" : "text-ink-muted hover:text-ink"
                      }`}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex flex-col gap-1.5 text-xs">
              <span className="font-medium text-ink">Capas</span>
              <div className="grid grid-cols-3 gap-1 rounded-[6px] border border-border bg-bg p-0.5">
                {(
                  [
                    ["folder_baseline", "cover.jpg"],
                    ["embed_baseline", "Embutida"],
                    ["none", "Sem capa"],
                  ] as const
                ).map(([mode, label]) => {
                  const active = activeProfile.artwork_mode === mode;
                  return (
                    <button
                      key={mode}
                      type="button"
                      onClick={() => void updateActivePortableProfile({ artwork_mode: mode })}
                      className={`btn-press rounded-[4px] px-1.5 py-1.5 text-[11px] font-medium ${
                        active ? "bg-accent text-accent-ink font-semibold" : "text-ink-muted hover:text-ink"
                      }`}
                    >
                      {label}
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="flex items-center justify-between gap-2 text-xs">
              <span className="font-medium text-ink">Pasta de músicas</span>
              <div className="inline-flex rounded-[6px] border border-border bg-bg p-0.5">
                {(["Music", "MUSIC"] as const).map((dir) => {
                  const active = activeProfile.music_subdir === dir;
                  return (
                    <button
                      key={dir}
                      type="button"
                      onClick={() => void updateActivePortableProfile({ music_subdir: dir })}
                      className={`btn-press rounded-[4px] px-2.5 py-1 text-[11px] font-mono ${
                        active ? "bg-surface-active text-ink font-semibold" : "text-ink-muted hover:text-ink"
                      }`}
                    >
                      {dir}/
                    </button>
                  );
                })}
              </div>
            </div>

            <label className="flex cursor-pointer items-start justify-between gap-3 text-xs">
              <span>
                <span className="block font-medium text-ink">Sanitizar tags (ID3v2.3)</span>
                <span className="text-ink-subtle">
                  Padroniza título, artista, álbum, faixa e ano para players antigos/MP3.
                </span>
              </span>
              <input
                type="checkbox"
                checked={activeProfile.sanitize_tags}
                onChange={(e) =>
                  void updateActivePortableProfile({ sanitize_tags: e.target.checked })
                }
                className="mt-0.5 accent-[var(--color-accent)]"
              />
            </label>

            <label className="flex cursor-pointer items-start justify-between gap-3 text-xs">
              <span>
                <span className="block font-medium text-ink">Gênero único (corrige Echo Mini)</span>
                <span className="text-ink-subtle">
                  Mantém só o gênero principal na cópia para evitar quebra de listas.
                </span>
              </span>
              <input
                type="checkbox"
                checked={activeProfile.collapse_genres}
                onChange={(e) =>
                  void updateActivePortableProfile({ collapse_genres: e.target.checked })
                }
                className="mt-0.5 accent-[var(--color-accent)]"
              />
            </label>

            <label className="flex cursor-pointer items-start justify-between gap-3 text-xs">
              <span>
                <span className="block font-medium text-ink">Playlists automáticas (.m3u8)</span>
                <span className="text-ink-subtle">
                  Mais Ouvidas, Favoritas e Mix Top Artistas — espaço zero extra.
                </span>
              </span>
              <input
                type="checkbox"
                checked={ipodSelection.auto_playlists}
                onChange={(e) =>
                  void updateIpodSelection({
                    ...ipodSelection,
                    auto_playlists: e.target.checked,
                  })
                }
                className="mt-0.5 accent-[var(--color-accent)]"
              />
            </label>

            {activeProfile.artwork_mode === "folder_baseline" && (
              <label className="flex cursor-pointer items-start justify-between gap-3 text-xs">
                <span>
                  <span className="block font-medium text-ink">Limpar capa embutida (&gt;150 KB)</span>
                  <span className="text-ink-subtle">
                    Remove capas gigantes da cópia e mantém apenas cover.jpg Baseline.
                  </span>
                </span>
                <input
                  type="checkbox"
                  checked={ipodSelection.strip_heavy_embedded_art}
                  onChange={(e) =>
                    void updateIpodSelection({
                      ...ipodSelection,
                      strip_heavy_embedded_art: e.target.checked,
                    })
                  }
                  className="mt-0.5 accent-[var(--color-accent)]"
                />
              </label>
            )}

            {activeProfile.artwork_mode !== "none" && (
              <label className="flex flex-col gap-1 text-xs">
                <span className="flex justify-between font-medium text-ink tabular-nums">
                  <span>Resolução da capa</span>
                  <span className="text-accent-strong">
                    {ipodSelection.artwork_max_px}×{ipodSelection.artwork_max_px}
                  </span>
                </span>
                <input
                  type="range"
                  min={200}
                  max={600}
                  step={50}
                  value={ipodSelection.artwork_max_px}
                  onChange={(e) =>
                    void updateIpodSelection({
                      ...ipodSelection,
                      artwork_max_px: Number(e.target.value),
                    })
                  }
                  className="accent-[var(--color-accent)]"
                />
              </label>
            )}

            <label className="flex cursor-pointer items-start justify-between gap-3 text-xs">
              <span>
                <span className="block font-medium text-ink">Remover faixas não selecionadas</span>
                <span className="text-ink-subtle">
                  Desligado por padrão para proteger arquivos que já estão no player.
                </span>
              </span>
              <input
                type="checkbox"
                checked={ipodSelection.delete_unselected}
                onChange={(e) =>
                  void updateIpodSelection({
                    ...ipodSelection,
                    delete_unselected: e.target.checked,
                  })
                }
                className="mt-0.5 accent-[var(--color-accent)]"
              />
            </label>

            <label className="flex cursor-pointer items-start justify-between gap-3 border-t border-border-subtle pt-3 text-xs">
              <span>
                <span className="inline-flex items-center gap-1 font-medium text-ink">
                  <Sparkles className="h-3 w-3 text-accent" />
                  Smart Fill (opcional)
                </span>
                <span className="block text-ink-subtle">
                  Completa espaço livre com mais ouvidos e recentes. Desligado por padrão.
                </span>
              </span>
              <input
                type="checkbox"
                checked={ipodSelection.smart_fill_enabled}
                onChange={(e) =>
                  void updateIpodSelection({
                    ...ipodSelection,
                    smart_fill_enabled: e.target.checked,
                  })
                }
                className="mt-0.5 accent-[var(--color-accent)]"
              />
            </label>

            {ipodSelection.smart_fill_enabled && (
              <label className="flex flex-col gap-1 text-xs">
                <span className="flex justify-between font-medium text-ink tabular-nums">
                  <span>Reservar livre</span>
                  <span>{(ipodSelection.reserve_free_mb / 1024).toFixed(1)} GB</span>
                </span>
                <input
                  type="range"
                  min={512}
                  max={16384}
                  step={512}
                  value={ipodSelection.reserve_free_mb}
                  onChange={(e) =>
                    void updateIpodSelection({
                      ...ipodSelection,
                      reserve_free_mb: Number(e.target.value),
                    })
                  }
                  className="accent-[var(--color-accent)]"
                />
              </label>
            )}

            <div className="mt-2 flex flex-col gap-2">
              <button
                type="button"
                disabled={resolving || syncing}
                onClick={() => void handlePreviewPlan()}
                className="btn-press inline-flex items-center justify-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-4 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                {resolving ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                ) : (
                  <Search className="h-3.5 w-3.5 text-accent" />
                )}
                <span>Simular (Dry-Run)</span>
              </button>

              {syncing ? (
                <button
                  type="button"
                  onClick={() => ipodCancelSync()}
                  className="btn-press inline-flex items-center justify-center gap-2 rounded-[6px] bg-danger px-4 py-2.5 text-xs font-semibold text-white"
                >
                  <X className="h-3.5 w-3.5" />
                  <span>Cancelar</span>
                </button>
              ) : (
                <button
                  type="button"
                  disabled={
                    !activeDevice ||
                    !isTauri ||
                    (selectionTotalCount === 0 &&
                      ipodSelection.top_artists_count === 0 &&
                      !ipodSelection.smart_fill_enabled)
                  }
                  onClick={() => void handleExecuteSync()}
                  className="btn-press inline-flex items-center justify-center gap-2 rounded-[6px] bg-accent px-4 py-2.5 text-xs font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
                >
                  <Upload className="h-3.5 w-3.5" />
                  <span>Sincronizar agora</span>
                </button>
              )}
            </div>

            {activeProfile.preset === "echo_mini" && (
              <div className="mt-2 flex flex-col gap-2 rounded-[8px] border border-accent-border/40 bg-bg/60 p-3 text-xs">
                <div className="flex items-center gap-1.5 font-semibold text-ink">
                  <Palette className="h-3.5 w-3.5 text-accent-strong" />
                  <span>Temas Sarau K7 (EchoPod)</span>
                </div>
                <p className="text-[11px] leading-relaxed text-ink-muted">
                  Copia <strong className="text-ink">Sarau K7</strong> (TDK 80s) e{" "}
                  <strong className="text-ink">Sarau K7 VFD</strong> (fósforo âmbar + 7-seg) para{" "}
                  <code className="text-ink">/Themes/</code> com 5 accents Sarau.
                </p>
                <button
                  type="button"
                  disabled={!activeDevice || !isTauri || themeBusy}
                  onClick={() => void handleInstallEchoPodThemes()}
                  className="btn-press inline-flex items-center justify-center gap-2 rounded-[6px] border border-accent-border bg-accent-soft px-3 py-2 text-xs font-semibold text-accent-strong hover:bg-surface-hover disabled:opacity-50"
                >
                  {themeBusy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Palette className="h-3.5 w-3.5" />
                  )}
                  <span>Instalar Sarau K7 + VFD no SD</span>
                </button>
              </div>
            )}
          </aside>
        </div>
      )}

      {/* TAB 2: SARAU ROCKBOX THEME */}
      {isRockboxProfile && tab === "theme" && (
        <div className="grid grid-cols-1 items-start gap-8 lg:grid-cols-[minmax(0,1fr)_380px]">
          <div className="flex flex-col gap-5">
            <div className="rounded-[10px] border border-border-subtle bg-surface p-5">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <h2 className="text-base font-semibold text-ink">
                  {isVfdTint(ipodSelection.rockbox_tint)
                    ? "Sarau VFD Deck (Y2K MiniDisc)"
                    : "Sarau — Gabinete Acústico & Encarte"}
                </h2>
                <div className="inline-flex rounded-[6px] border border-border bg-bg p-0.5 text-xs font-medium">
                  {(
                    [
                      ["gabinete", "Gabinete"],
                      ["vfd", "VFD Deck (Y2K)"],
                    ] as const
                  ).map(([styleId, label]) => {
                    const active =
                      styleId === "vfd"
                        ? isVfdTint(ipodSelection.rockbox_tint)
                        : !isVfdTint(ipodSelection.rockbox_tint);
                    return (
                      <button
                        key={styleId}
                        type="button"
                        onClick={() =>
                          void updateIpodSelection({
                            ...ipodSelection,
                            rockbox_tint: withRockboxStyle(ipodSelection.rockbox_tint, styleId),
                          })
                        }
                        className={`btn-press rounded-[4px] px-3 py-1 transition-colors ${
                          active
                            ? "bg-surface-active text-ink"
                            : "text-ink-muted hover:text-ink"
                        }`}
                      >
                        {label}
                      </button>
                    );
                  })}
                </div>
              </div>
              <p className="mt-1.5 text-xs text-ink-muted">
                {isVfdTint(ipodSelection.rockbox_tint) ? (
                  <>
                    Frente acrílica preta com fósforo estilo MiniDisc 2004–2006:{" "}
                    <strong className="text-ink">VU meter estéreo L/R ao vivo (%pm)</strong>,
                    relógio digital Satoshi 22b, barra segmentada e LEDs SHF/RPT/HOLD.
                  </>
                ) : (
                  <>
                    Desenhado sob medida para a tela 320×240 do iPod Video 5.5G com fonte{" "}
                    <strong className="text-ink">Satoshi</strong> anti-aliased (RB12 4-bit),
                    wordmark vetorial <strong className="text-ink">sarau■</strong> e barra &ldquo;Na
                    vitrola&rdquo; no rodapé dos menus.
                  </>
                )}
              </p>

              <div className="mt-5 grid grid-cols-1 gap-2.5 sm:grid-cols-2">
                {ROCKBOX_BASE_TINTS.map((baseKey) => {
                  const vfdActive = isVfdTint(ipodSelection.rockbox_tint);
                  const targetTint: RockboxTint = vfdActive ? `vfd-${baseKey}` : baseKey;
                  const meta = vfdActive
                    ? ROCKBOX_VFD_TINT_META[baseKey]
                    : ROCKBOX_TINT_META[baseKey];
                  const selected = baseTintOf(ipodSelection.rockbox_tint) === baseKey;
                  return (
                    <button
                      key={targetTint}
                      type="button"
                      onClick={() =>
                        void updateIpodSelection({ ...ipodSelection, rockbox_tint: targetTint })
                      }
                      className={`btn-press flex items-center gap-3 rounded-[8px] border p-3 text-left ${
                        selected
                          ? "border-accent-border bg-surface-active"
                          : "border-border-subtle bg-bg/50 hover:border-border"
                      }`}
                    >
                      <span
                        className="h-5 w-5 shrink-0 rounded-[4px] border border-white/10"
                        style={{ backgroundColor: meta.hex }}
                      />
                      <div className="min-w-0">
                        <div className="flex items-center gap-1.5 text-sm font-semibold text-ink">
                          <span>{meta.label}</span>
                          {selected && <Check className="h-3.5 w-3.5 text-accent-strong" />}
                        </div>
                        <div className="truncate text-[11px] text-ink-subtle">{meta.desc}</div>
                      </div>
                    </button>
                  );
                })}
              </div>

              <label className="mt-5 flex cursor-pointer items-center gap-2.5 text-xs text-ink-muted">
                <input
                  type="checkbox"
                  checked={activateTheme}
                  onChange={(e) => setActivateTheme(e.target.checked)}
                  className="accent-[var(--color-accent)]"
                />
                <span>
                  Ativar automaticamente no <code className="text-ink">.rockbox/config.cfg</code>{" "}
                  (cria backup <code className="text-ink">.sarau.bak</code>)
                </span>
              </label>

              <div className="mt-5 flex flex-wrap gap-2.5">
                <button
                  type="button"
                  disabled={!activeDevice || !isTauri || themeBusy}
                  onClick={() => void handleInstallTheme()}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2.5 text-xs font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
                >
                  {themeBusy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Palette className="h-3.5 w-3.5" />
                  )}
                  <span>Instalar tema no iPod</span>
                </button>
                <button
                  type="button"
                  disabled={!activeDevice || !isTauri || themeBusy}
                  onClick={() => void handleInstallAllThemes()}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-accent-border bg-accent-soft px-4 py-2.5 text-xs font-semibold text-accent-strong hover:bg-surface-hover disabled:opacity-50"
                >
                  <Sparkles className="h-3.5 w-3.5" />
                  <span>Instalar todos os 10 temas</span>
                </button>
                <button
                  type="button"
                  disabled={!isTauri || themeBusy}
                  onClick={() => void handleExportZip()}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-4 py-2.5 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
                >
                  <Download className="h-3.5 w-3.5 text-accent" />
                  <span>Exportar pacote .zip</span>
                </button>
              </div>
            </div>
          </div>

          <RockboxThemePreview
            tint={ipodSelection.rockbox_tint}
            sampleTitle={currentTrack?.title ?? "Construção"}
            sampleArtist={currentTrack?.artist ?? "Chico Buarque"}
            sampleAlbum={currentTrack?.album ?? "Construção"}
            sampleYear={currentTrack?.year ?? 1971}
            sampleCoverUrl={buildCoverUrl(config, currentTrack?.cover_art_id ?? null, 300)}
          />
        </div>
      )}

      {/* TAB 3: SCROBBLES -> WRAPPED */}
      {isRockboxProfile && tab === "scrobbles" && (
        <div className="flex flex-col gap-5">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div className="rounded-[10px] border border-border-subtle bg-surface p-5">
              <h2 className="text-sm font-semibold text-ink">
                Importar <code className="text-accent-strong">.scrobbler.log</code> → Sarau Wrapped
              </h2>
              <p className="mt-1 text-xs text-ink-muted">
                Tudo que você ouviu offline no iPod entra no seu Resumo mensal, Top Artistas e
                Ritmo 24h com deduplicação automática (±60s).
              </p>

              <div className="mt-4 flex flex-col gap-2 text-xs text-ink-muted">
                <label className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={forwardNavidrome}
                    onChange={(e) => setForwardNavidrome(e.target.checked)}
                    className="accent-[var(--color-accent)]"
                  />
                  <span>Encaminhar plays também ao Navidrome</span>
                </label>
                <label className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={archiveAfter}
                    onChange={(e) => setArchiveAfter(e.target.checked)}
                    className="accent-[var(--color-accent)]"
                  />
                  <span>Arquivar e limpar .scrobbler.log após importar</span>
                </label>
              </div>

              <div className="mt-5 flex flex-wrap gap-2">
                <button
                  type="button"
                  disabled={!activeDevice || !isTauri || scrobbleBusy}
                  onClick={() => void handleReadScrobbles()}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-3.5 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
                >
                  <RefreshCw className="h-3.5 w-3.5 text-accent" />
                  <span>Ler .scrobbler.log</span>
                </button>
                <button
                  type="button"
                  disabled={
                    !activeDevice ||
                    !scrobbleLog ||
                    scrobbleLog.listened_count === 0 ||
                    scrobbleBusy
                  }
                  onClick={() => void handleImportScrobbles()}
                  className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2 text-xs font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
                >
                  {scrobbleBusy ? (
                    <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  ) : (
                    <Archive className="h-3.5 w-3.5" />
                  )}
                  <span>Importar para o Wrapped</span>
                </button>
              </div>
            </div>

            <div className="rounded-[10px] border border-border-subtle bg-surface p-5">
              <h2 className="text-sm font-semibold text-ink">Ajustes rápidos no Rockbox</h2>
              <p className="mt-1 text-xs text-ink-muted">
                Configure <code className="text-ink">.rockbox/config.cfg</code> sem navegar pelos
                submenus.
              </p>
              <div className="mt-4 flex flex-col gap-3">
                <label className="flex cursor-pointer items-center justify-between text-xs">
                  <span className="font-medium text-ink">Audioscrobbler (.scrobbler.log)</span>
                  <input
                    type="checkbox"
                    disabled={!activeDevice}
                    checked={activeDevice?.audioscrobbler_enabled ?? false}
                    onChange={(e) =>
                      void handleToggleRockboxCfg(
                        e.target.checked,
                        activeDevice?.tagcache_autoupdate ?? true,
                      )
                    }
                    className="accent-[var(--color-accent)]"
                  />
                </label>
                <label className="flex cursor-pointer items-center justify-between text-xs">
                  <span className="font-medium text-ink">Atualização automática do banco (tagcache)</span>
                  <input
                    type="checkbox"
                    disabled={!activeDevice}
                    checked={activeDevice?.tagcache_autoupdate ?? false}
                    onChange={(e) =>
                      void handleToggleRockboxCfg(
                        activeDevice?.audioscrobbler_enabled ?? true,
                        e.target.checked,
                      )
                    }
                    className="accent-[var(--color-accent)]"
                  />
                </label>
              </div>
            </div>
          </div>

          {scrobbleLog && (
            <div className="rounded-[10px] border border-border-subtle bg-surface p-4 text-xs">
              <div className="mb-2 flex items-center justify-between text-ink">
                <span className="font-semibold">
                  {scrobbleLog.exists
                    ? `${scrobbleLog.listened_count} ouvidas · ${scrobbleLog.skipped_count} puladas (TZ: ${scrobbleLog.tz_mode})`
                    : "Nenhum .scrobbler.log encontrado na raiz do iPod."}
                </span>
              </div>
              {scrobbleLog.entries.length > 0 && (
                <div className="max-h-60 overflow-y-auto divide-y divide-border-subtle">
                  {scrobbleLog.entries.slice(0, 40).map((e, i) => (
                    <div key={`${e.played_at_sec}-${i}`} className="flex justify-between py-1.5">
                      <span className="truncate text-ink">
                        {e.artist} — {e.title}
                      </span>
                      <span className="shrink-0 pl-3 text-ink-subtle tabular-nums">
                        {e.rating === "S" ? "Pulada" : "Ouvida"}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          )}

          {importReport && (
            <div className="rounded-[10px] border border-ok/35 bg-ok-soft p-4 text-xs text-ink">
              <div className="font-semibold text-ok">Resumo da importação</div>
              <div className="mt-1 tabular-nums">
                Recebidas: {importReport.total_received} · Importadas: {importReport.imported} ·
                Duplicadas: {importReport.duplicates} · Puladas: {importReport.skipped} · Não
                encontradas: {importReport.unmatched}
              </div>
              {importReport.unmatched_samples.length > 0 && (
                <div className="mt-2 text-ink-muted">
                  Amostra não encontrada: {importReport.unmatched_samples.join(", ")}
                </div>
              )}
            </div>
          )}
        </div>
      )}

      {/* TAB 4: INSPECTOR & ARTWORK */}
      {tab === "artwork" && (
        <div className="flex flex-col gap-5">
          {/* Disk Health & Junk Cleaner */}
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-border-subtle bg-surface p-4">
            <div>
              <h2 className="text-sm font-semibold text-ink">Limpeza &amp; Saúde do Disco</h2>
              <p className="text-xs text-ink-muted tabular-nums">
                {junkReport
                  ? `${junkReport.fsck_count} FSCK*.REC (${fmtBytes(junkReport.fsck_bytes)}) · Lixeira ${fmtBytes(junkReport.trash_bytes)} · ${junkReport.stray_lrc_count} .lrc · ${junkReport.temp_files_count} temp (${fmtBytes(junkReport.temp_files_bytes)})`
                  : "Remove arquivos recuperados FSCK*.REC, lixeira (.Trash-*), temporários (.goutputstream-* / .sarau.tmp) e letras (.lrc) antigas."}
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={!activeDevice || !isTauri || junkBusy}
                onClick={() => void handleScanJunk()}
                className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-3.5 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                <Search className="h-3.5 w-3.5 text-accent" />
                <span>Analisar lixo</span>
              </button>
              <button
                type="button"
                disabled={!activeDevice || !isTauri || junkBusy || (junkReport !== null && junkReport.total_bytes === 0 && junkReport.stray_lrc_count === 0 && junkReport.temp_files_count === 0)}
                onClick={() => void handleCleanJunk()}
                className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-danger/35 bg-danger-soft px-3.5 py-2 text-xs font-semibold text-danger hover:opacity-90 disabled:opacity-50"
              >
                <Trash2 className="h-3.5 w-3.5" />
                <span>Limpar lixo</span>
              </button>
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-border-subtle bg-surface p-4">
            <div>
              <h2 className="text-sm font-semibold text-ink">
                Inspetor &amp; Auto-cura de Capas (Baseline JPEG)
              </h2>
              <p className="text-xs text-ink-muted">
                Detecta capas ausentes, corrompidas, JPEG progressivo (SOF2) e tags embutidas
                pesadas (&gt;150 KB) que causam engasgos no iPod 5.5G.
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                disabled={!activeDevice || !isTauri || inspectBusy}
                onClick={() => void handleInspectArtwork()}
                className="btn-press inline-flex items-center gap-2 rounded-[6px] border border-border bg-surface-elevated px-3.5 py-2 text-xs font-semibold text-ink hover:bg-surface-hover disabled:opacity-50"
              >
                {inspectBusy ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-accent" />
                ) : (
                  <Search className="h-3.5 w-3.5 text-accent" />
                )}
                <span>Escanear iPod</span>
              </button>
              <button
                type="button"
                disabled={!activeDevice || !isTauri || optimizeBusy}
                onClick={() => void handleOptimizeArtwork()}
                className="btn-press inline-flex items-center gap-2 rounded-[6px] bg-accent px-4 py-2 text-xs font-semibold text-accent-ink hover:bg-accent-strong disabled:opacity-50"
              >
                {optimizeBusy ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : (
                  <Wrench className="h-3.5 w-3.5" />
                )}
                <span>Otimizar &amp; Reparar Capas</span>
              </button>
            </div>
          </div>

          {optimizeReport && (
            <div className="rounded-[8px] border border-ok/35 bg-ok-soft px-4 py-3 text-xs text-ok tabular-nums">
              {optimizeReport.inspected_albums} álbuns analisados ·{" "}
              {optimizeReport.covers_optimized} capas convertidas para Baseline JPEG{" "}
              {ipodSelection.artwork_max_px}×{ipodSelection.artwork_max_px} ·{" "}
              {optimizeReport.embedded_stripped_files} tags pesadas limpas ·{" "}
              {fmtBytes(optimizeReport.bytes_saved_est)} economizados
            </div>
          )}

          {inspection && (
            <div className="overflow-x-auto rounded-[10px] border border-border-subtle bg-surface">
              {inspection.length === 0 ? (
                <div className="p-6 text-center text-xs text-ink-muted">
                  Nenhum álbum encontrado na pasta Music do iPod.
                </div>
              ) : (
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-border-subtle text-ink-subtle">
                    <tr>
                      <th className="px-4 py-2.5 font-medium">Álbum</th>
                      <th className="px-3 py-2.5 font-medium">Faixas</th>
                      <th className="px-3 py-2.5 font-medium">Capa</th>
                      <th className="px-4 py-2.5 font-medium">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-border-subtle">
                    {inspection.map((a) => (
                      <tr key={a.rel_dir} className="hover:bg-surface-hover/50">
                        <td className="px-4 py-2.5">
                          <div className="font-medium text-ink">{a.album}</div>
                          <div className="text-[11px] text-ink-muted">{a.artist}</div>
                        </td>
                        <td className="px-3 py-2.5 tabular-nums text-ink-muted">
                          {a.track_count}
                        </td>
                        <td className="px-3 py-2.5 tabular-nums text-ink-muted">
                          {a.cover_width > 0
                            ? `${a.cover_width}×${a.cover_height} (${fmtBytes(a.cover_size_bytes)})`
                            : "—"}
                        </td>
                        <td className="px-4 py-2.5">
                          {a.status === "ok" ? (
                            <span className="inline-flex items-center gap-1 rounded-[4px] bg-ok-soft px-2 py-0.5 font-semibold text-ok">
                              <CheckCircle2 className="h-3 w-3" />
                              OK
                            </span>
                          ) : (
                            <span className="inline-flex items-center gap-1 rounded-[4px] bg-accent-soft px-2 py-0.5 font-semibold text-accent-strong">
                              {a.status === "progressive"
                                ? "Progressiva"
                                : a.status === "oversized"
                                  ? "Gigante"
                                  : a.status === "corrupted"
                                    ? "Corrompida"
                                    : a.status === "heavy_embedded"
                                      ? "Tag pesada"
                                      : "Sem capa"}
                            </span>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          )}

          {!inspection && (
            <div className="flex items-center justify-center rounded-[10px] border border-dashed border-border py-10 text-xs text-ink-subtle">
              Clique em &ldquo;Escanear iPod&rdquo; para auditar capas e tags pesadas.
            </div>
          )}
        </div>
      )}
    </div>
  );
}

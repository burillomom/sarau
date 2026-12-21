import { useEffect, useState } from "react";
import { AnimatePresence, LayoutGroup, motion } from "motion/react";
import {
  AlertCircle,
  CheckCircle2,
  ExternalLink,
  LogIn,
  RefreshCw,
  Speaker,
  Unplug,
  X,
} from "lucide-react";
import {
  checkHealth,
  clearListenBrainzConfig,
  clearWeatherConfig,
  connectAlexaRemote,
  disconnectAlexaRemote,
  getAlexaAuthStatus,
  getAlexaRemoteStatus,
  getListenBrainzConfig,
  openExternalUrl,
  saveListenBrainzConfig,
  saveWeatherConfig,
  searchWeatherCities,
  startAlexaAuth,
  syncAlexaRemote,
  type AlexaRemoteStatus,
} from "../lib/api";
import type { ListenBrainzStatus, WeatherLocation } from "../types/protocol";
import { ACCENT_TINTS, isTauriEnvironment, type IslandPosition, type IslandVisibility } from "../lib/config";
import { LOCALE_OPTIONS, resolveLocale, tintLabel, useStrings } from "../lib/i18n";
import { useSarauStore } from "../store/useSarauStore";

export function SetupModal() {
  const t = useStrings();
  const open = useSarauStore((s) => s.setupOpen);
  const setOpen = useSarauStore((s) => s.setSetupOpen);
  const config = useSarauStore((s) => s.config);
  const weather = useSarauStore((s) => s.weather);
  const refreshWeather = useSarauStore((s) => s.refreshWeather);
  const updateConfig = useSarauStore((s) => s.updateConfig);
  const setTint = useSarauStore((s) => s.setTint);

  const [tab, setTab] = useState<"hub" | "alexa">("hub");
  const [hubUrl, setHubUrl] = useState(config.hubUrl);
  const [deviceName, setDeviceName] = useState(config.deviceName);
  const [authToken, setAuthToken] = useState(config.authToken);
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<{ ok: boolean; message: string } | null>(null);
  const [cityQuery, setCityQuery] = useState("");
  const [cityResults, setCityResults] = useState<WeatherLocation[]>([]);
  const [weatherBusy, setWeatherBusy] = useState(false);
  const [lbStatus, setLbStatus] = useState<ListenBrainzStatus | null>(null);
  const [lbApiUrl, setLbApiUrl] = useState("https://api.listenbrainz.org");
  const [lbToken, setLbToken] = useState("");
  const [lbBusy, setLbBusy] = useState(false);
  const [lbMsg, setLbMsg] = useState<{ ok: boolean; text: string } | null>(null);
  const isTauri = isTauriEnvironment();

  // Direct Alexa Remote state
  const [alexaStatus, setAlexaStatus] = useState<AlexaRemoteStatus | null>(null);
  const [alexaDomain, setAlexaDomain] = useState("amazon.com.br");
  const [alexaLocale, setAlexaLocale] = useState("pt-BR");
  const [alexaInvocation, setAlexaInvocation] = useState("sarau");
  const [alexaCookie, setAlexaCookie] = useState("");
  const [alexaBusy, setAlexaBusy] = useState(false);
  const [alexaMessage, setAlexaMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const [authSessionId, setAuthSessionId] = useState<string | null>(null);
  const [authLoginUrl, setAuthLoginUrl] = useState<string | null>(null);

  useEffect(() => {
    if (open) {
      setHubUrl(config.hubUrl);
      setDeviceName(config.deviceName);
      setAuthToken(config.authToken);
      setTestResult(null);
      setAlexaMessage(null);
      setAuthSessionId(null);
      setAuthLoginUrl(null);
      setLbMsg(null);
      getListenBrainzConfig(config)
        .then((s) => {
          setLbStatus(s);
          if (s.api_url) setLbApiUrl(s.api_url);
        })
        .catch(() => setLbStatus(null));
    }
  }, [open, config.hubUrl, config.deviceName, config.authToken]);

  useEffect(() => {
    if (!open || tab !== "alexa") return;
    let cancelled = false;
    getAlexaRemoteStatus(config)
      .then((status) => {
        if (!cancelled) {
          setAlexaStatus(status);
          if (status.domain) setAlexaDomain(status.domain);
          if (status.locale) setAlexaLocale(status.locale);
          if (status.invocation) setAlexaInvocation(status.invocation);
        }
      })
      .catch(() => {
        if (!cancelled) setAlexaStatus(null);
      });
    return () => {
      cancelled = true;
    };
  }, [open, tab, config]);

  useEffect(() => {
    if (!open || tab !== "alexa" || !authSessionId) return;
    let cancelled = false;
    const poll = async () => {
      try {
        const res = await getAlexaAuthStatus(config, authSessionId);
        if (cancelled) return;
        if (res.status === "completed") {
          setAuthSessionId(null);
          setAuthLoginUrl(null);
          const updated = await getAlexaRemoteStatus(config);
          if (!cancelled) setAlexaStatus(updated);
          const count = res.echoes?.length ?? updated.echoes.length;
          setAlexaMessage({
            ok: true,
            text:
              count > 0
                ? `Alexa conectada! ${count} Echo(s) pronto(s) para controlar.`
                : "Alexa conectada! Nenhum Echo online encontrado no momento.",
          });
        } else if (res.status === "failed" || res.status === "expired") {
          setAuthSessionId(null);
          setAuthLoginUrl(null);
          setAlexaMessage({
            ok: false,
            text: res.error ?? "Login na Amazon não concluído.",
          });
        }
      } catch {
        // keep polling silently on transient blips
      }
    };
    const timer = window.setInterval(poll, 1500);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [open, tab, authSessionId, config]);

  const handleStartAmazonLogin = async () => {
    setAlexaBusy(true);
    setAlexaMessage(null);
    try {
      const res = await startAlexaAuth(config, {
        domain: alexaDomain,
        locale: alexaLocale,
        invocation: alexaInvocation,
      });
      const url = `${config.hubUrl}${res.login_path}`;
      setAuthSessionId(res.session_id);
      setAuthLoginUrl(url);
      await openExternalUrl(url);
    } catch (err) {
      setAlexaMessage({
        ok: false,
        text: err instanceof Error ? err.message : "Falha ao iniciar login com a Amazon.",
      });
    } finally {
      setAlexaBusy(false);
    }
  };

  const handleTest = async () => {
    setTesting(true);
    setTestResult(null);
    try {
      const health = await checkHealth(hubUrl);
      const navStatus = health.navidrome_connected
        ? "Navidrome conectado"
        : "Navidrome indisponível";
      setTestResult({
        ok: true,
        message: `Sarau Hub v${health.version} online. ${navStatus}.`,
      });
    } catch (err) {
      setTestResult({
        ok: false,
        message: err instanceof Error ? err.message : "Não foi possível alcançar o Hub.",
      });
    } finally {
      setTesting(false);
    }
  };

  const handleSave = (e: React.FormEvent) => {
    e.preventDefault();
    updateConfig({
      ...config,
      hubUrl,
      deviceName,
      authToken,
    });
  };

  const handleConnectAlexa = async (e: React.FormEvent) => {
    e.preventDefault();
    setAlexaBusy(true);
    setAlexaMessage(null);
    try {
      const res = await connectAlexaRemote(config, {
        domain: alexaDomain,
        locale: alexaLocale,
        invocation: alexaInvocation,
        cookie: alexaCookie,
      });
      setAlexaCookie("");
      const updated = await getAlexaRemoteStatus(config);
      setAlexaStatus(updated);
      setAlexaMessage({
        ok: true,
        text:
          res.echoes.length > 0
            ? `${res.echoes.length} Echo(s) descoberto(s) e pronto(s) para handoff!`
            : "Conectado, mas nenhum Echo online foi encontrado.",
      });
    } catch (err) {
      setAlexaMessage({
        ok: false,
        text: err instanceof Error ? err.message : "Falha ao conectar com a Amazon Alexa.",
      });
    } finally {
      setAlexaBusy(false);
    }
  };

  const handleSyncAlexa = async () => {
    setAlexaBusy(true);
    setAlexaMessage(null);
    try {
      const res = await syncAlexaRemote(config);
      const updated = await getAlexaRemoteStatus(config);
      setAlexaStatus(updated);
      setAlexaMessage({
        ok: true,
        text: `${res.echoes.length} Echo(s) atualizado(s).`,
      });
    } catch (err) {
      setAlexaMessage({
        ok: false,
        text: err instanceof Error ? err.message : "Falha ao sincronizar Echos.",
      });
    } finally {
      setAlexaBusy(false);
    }
  };

  const handleDisconnectAlexa = async () => {
    setAlexaBusy(true);
    setAlexaMessage(null);
    try {
      await disconnectAlexaRemote(config);
      const updated = await getAlexaRemoteStatus(config);
      setAlexaStatus(updated);
      setAlexaMessage({ ok: true, text: "Alexa Direta desconectada." });
    } catch (err) {
      setAlexaMessage({
        ok: false,
        text: err instanceof Error ? err.message : "Falha ao desconectar.",
      });
    } finally {
      setAlexaBusy(false);
    }
  };

  return (
    <AnimatePresence>
      {open && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.16 }}
            className="absolute inset-0 bg-backdrop"
            onClick={() => setOpen(false)}
            aria-hidden="true"
          />

          <motion.div
            initial={{ opacity: 0, scale: 0.96, y: 10, filter: "blur(4px)" }}
            animate={{ opacity: 1, scale: 1, y: 0, filter: "blur(0px)" }}
            exit={{ opacity: 0, scale: 0.97, y: 6, filter: "blur(3px)" }}
            transition={{ duration: 0.22, ease: [0.22, 1, 0.36, 1] }}
            role="dialog"
            aria-label="Configurações do Sarau Hub"
            className="relative z-10 max-h-[90dvh] w-full max-w-md overflow-y-auto rounded-xl bg-surface-elevated p-6"
            style={{ boxShadow: "var(--shadow-popover)" }}
          >
            <div className="mb-4 flex items-start justify-between gap-4">
              <div>
                <h2 className="text-lg font-semibold text-ink">Configurações</h2>
                <p className="mt-0.5 text-xs text-ink-muted">
                  Gerencie seu Hub, tema e integração direta com a Alexa.
                </p>
              </div>
              <button
                type="button"
                onClick={() => setOpen(false)}
                aria-label="Fechar configurações"
                className="btn-press rounded-md p-1 text-ink-muted hover:bg-surface-hover hover:text-ink"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <LayoutGroup id="setup-tabs">
              <div
                className="mb-5 grid grid-cols-2 gap-1 rounded-lg bg-surface p-1"
                role="tablist"
                aria-label="Seções de configuração"
              >
                {(
                  [
                    ["hub", t.tabHub],
                    ["alexa", t.tabAlexa],
                  ] as const
                ).map(([id, label]) => {
                  const active = tab === id;
                  return (
                    <button
                      key={id}
                      type="button"
                      role="tab"
                      aria-selected={active}
                      onClick={() => setTab(id)}
                      className={`btn-press relative rounded-md py-1.5 text-xs font-medium ${
                        active ? "text-accent-ink" : "text-ink-muted hover:text-ink"
                      }`}
                    >
                      {active && (
                        <motion.span
                          layoutId="setup-tab-pill"
                          transition={{ type: "spring", stiffness: 500, damping: 36 }}
                          className="pointer-events-none absolute inset-0 rounded-md bg-accent"
                        />
                      )}
                      <span className="relative z-10">{label}</span>
                    </button>
                  );
                })}
              </div>
            </LayoutGroup>

            {tab === "hub" ? (
              <form onSubmit={handleSave} className="flex flex-col gap-4">
                <label className="flex flex-col gap-1.5 text-sm">
                  <span className="font-medium text-ink">{t.hubUrl}</span>
                  <input
                    type="url"
                    required
                    value={hubUrl}
                    onChange={(e) => setHubUrl(e.target.value)}
                    placeholder="http://192.168.1.10:4545"
                    className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-ink placeholder:text-ink-subtle"
                  />
                </label>

                <label className="flex flex-col gap-1.5 text-sm">
                  <span className="font-medium text-ink">{t.deviceName}</span>
                  <input
                    type="text"
                    required
                    value={deviceName}
                    onChange={(e) => setDeviceName(e.target.value)}
                    placeholder={t.devicePlaceholder}
                    className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-ink placeholder:text-ink-subtle"
                  />
                </label>

                <label className="flex flex-col gap-1.5 text-sm">
                  <span className="font-medium text-ink">{t.accessToken}</span>
                  <input
                    type="password"
                    value={authToken}
                    onChange={(e) => setAuthToken(e.target.value)}
                    placeholder={t.accessTokenPlaceholder}
                    className="rounded-lg border border-border bg-surface px-3 py-2 text-sm text-ink placeholder:text-ink-subtle"
                  />
                </label>

                <div className="flex flex-col gap-2 text-sm">
                  <span className="font-medium text-ink">{t.language}</span>
                  <div className="grid grid-cols-4 gap-1.5">
                    {LOCALE_OPTIONS.map((opt) => {
                      const active = (config.locale ?? "auto") === opt.id;
                      return (
                        <button
                          key={opt.id}
                          type="button"
                          onClick={() => updateConfig({ ...config, locale: opt.id })}
                          className={`btn-press truncate rounded-lg border px-2 py-1.5 text-xs font-medium ${
                            active
                              ? "border-accent bg-accent-soft text-accent-strong"
                              : "border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
                          }`}
                        >
                          {opt.label}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="flex flex-col gap-2 text-sm">
                  <span className="font-medium text-ink">{t.accentColor}</span>
                  <div className="grid grid-cols-3 gap-2">
                    {ACCENT_TINTS.map((item) => {
                      const selected = config.tint === item.id;
                      return (
                        <button
                          key={item.id}
                          type="button"
                          onClick={() => setTint(item.id)}
                          className={`btn-press flex items-center gap-2 rounded-lg border px-2.5 py-2 text-xs font-medium ${
                            selected
                              ? "border-accent bg-accent-soft text-accent-strong"
                              : "border-border bg-surface text-ink-muted hover:bg-surface-hover hover:text-ink"
                          }`}
                        >
                          <span
                            aria-hidden="true"
                            className={`h-3.5 w-3.5 shrink-0 rounded-full ${item.swatchClass}`}
                          />
                          <span className="truncate">{tintLabel(item.id, t)}</span>
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="flex flex-col gap-2 rounded-lg border border-border/70 bg-surface/60 p-3 text-sm">
                  <span className="font-medium text-ink">{t.weatherSection}</span>
                  <label className="flex cursor-pointer items-center gap-2 text-xs text-ink-muted">
                    <input
                      type="checkbox"
                      checked={config.showMomentCard}
                      onChange={(e) =>
                        updateConfig({ ...config, showMomentCard: e.target.checked })
                      }
                      className="accent-[var(--accent)]"
                    />
                    <span>{t.weatherShowCard}</span>
                  </label>
                  {weather?.location && (
                    <div className="flex items-center justify-between rounded-md bg-accent-soft px-2.5 py-1.5 text-xs text-accent-strong">
                      <span className="truncate">
                        {weather.location.name}
                        {weather.location.region ? `, ${weather.location.region}` : ""}
                        {" · "}
                        {t.weatherSaved}
                      </span>
                      <button
                        type="button"
                        disabled={weatherBusy}
                        onClick={async () => {
                          setWeatherBusy(true);
                          try {
                            await clearWeatherConfig(config);
                            await refreshWeather();
                          } finally {
                            setWeatherBusy(false);
                          }
                        }}
                        aria-label={t.weatherClear}
                        className="ml-2 rounded p-0.5 hover:bg-surface/40"
                      >
                        <X className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  )}
                  <div className="flex gap-2">
                    <input
                      type="text"
                      value={cityQuery}
                      onChange={(e) => setCityQuery(e.target.value)}
                      placeholder={t.weatherCityPlaceholder}
                      className="min-w-0 flex-1 rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
                    />
                    <button
                      type="button"
                      disabled={weatherBusy || cityQuery.trim().length < 2}
                      onClick={async () => {
                        setWeatherBusy(true);
                        try {
                          const lang = resolveLocale(config.locale);
                          const list = await searchWeatherCities(config, cityQuery.trim(), lang);
                          setCityResults(list);
                        } finally {
                          setWeatherBusy(false);
                        }
                      }}
                      className="btn-press rounded-lg border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
                    >
                      {t.weatherSearch}
                    </button>
                  </div>
                  {cityResults.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {cityResults.map((loc) => (
                        <button
                          key={`${loc.name}-${loc.latitude}-${loc.longitude}`}
                          type="button"
                          disabled={weatherBusy}
                          onClick={async () => {
                            setWeatherBusy(true);
                            try {
                              await saveWeatherConfig(config, loc);
                              setCityResults([]);
                              setCityQuery("");
                              await refreshWeather();
                            } finally {
                              setWeatherBusy(false);
                            }
                          }}
                          className="btn-press rounded-full border border-border bg-surface px-2.5 py-1 text-[11px] text-ink hover:border-accent hover:text-accent-strong"
                        >
                          {loc.name}
                          {loc.region ? `, ${loc.region}` : ""}
                          {loc.country ? ` (${loc.country})` : ""}
                        </button>
                      ))}
                    </div>
                  )}
                </div>

                {isTauri && (
                  <div className="flex flex-col gap-2 rounded-lg border border-border/70 bg-surface/60 p-3 text-sm">
                    <span className="font-medium text-ink">Ilha flutuante (Desktop)</span>
                    <div className="grid grid-cols-2 gap-2 text-xs">
                      <label className="flex flex-col gap-1">
                        <span className="text-ink-muted">Posição</span>
                        <select
                          value={config.islandPosition}
                          onChange={(e) =>
                            updateConfig({
                              ...config,
                              islandPosition: e.target.value as IslandPosition,
                            })
                          }
                          className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-ink"
                        >
                          <option value="top-center">Topo · Centro</option>
                          <option value="top-left">Topo · Esquerda</option>
                          <option value="top-right">Topo · Direita</option>
                          <option value="off">Desativada</option>
                        </select>
                      </label>
                      <label className="flex flex-col gap-1">
                        <span className="text-ink-muted">Visibilidade</span>
                        <select
                          value={config.islandVisibility}
                          onChange={(e) =>
                            updateConfig({
                              ...config,
                              islandVisibility: e.target.value as IslandVisibility,
                            })
                          }
                          className="rounded-lg border border-border bg-surface px-2.5 py-1.5 text-xs text-ink"
                        >
                          <option value="playing">Quando há faixa</option>
                          <option value="always">Sempre visível</option>
                        </select>
                      </label>
                    </div>
                  </div>
                )}

                <div className="flex flex-col gap-2 rounded-lg border border-border/70 bg-surface/60 p-3 text-sm">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-medium text-ink">ListenBrainz / Maloja</span>
                    {lbStatus?.configured && (
                      <span className="rounded-full bg-ok-soft px-2 py-0.5 text-[10px] font-medium text-ok">
                        {lbStatus.username ? `@${lbStatus.username}` : "Ativo"}
                      </span>
                    )}
                  </div>
                  <div className="grid grid-cols-1 gap-2">
                    <input
                      type="url"
                      value={lbApiUrl}
                      onChange={(e) => setLbApiUrl(e.target.value)}
                      placeholder="https://api.listenbrainz.org"
                      className="rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
                    />
                    <input
                      type="password"
                      value={lbToken}
                      onChange={(e) => setLbToken(e.target.value)}
                      placeholder={
                        lbStatus?.configured
                          ? "Novo token (opcional para manter o atual)"
                          : "User Token do ListenBrainz"
                      }
                      className="rounded-lg border border-border bg-surface px-3 py-1.5 text-xs text-ink placeholder:text-ink-subtle"
                    />
                  </div>
                  <div className="flex items-center justify-end gap-2">
                    {lbStatus?.configured && (
                      <button
                        type="button"
                        disabled={lbBusy}
                        onClick={async () => {
                          setLbBusy(true);
                          setLbMsg(null);
                          try {
                            const s = await clearListenBrainzConfig(config);
                            setLbStatus(s);
                            setLbToken("");
                            setLbMsg({ ok: true, text: "ListenBrainz desconectado." });
                          } catch (err) {
                            setLbMsg({
                              ok: false,
                              text: err instanceof Error ? err.message : "Erro ao desconectar.",
                            });
                          } finally {
                            setLbBusy(false);
                          }
                        }}
                        className="btn-press rounded-lg bg-danger-soft px-3 py-1.5 text-xs font-medium text-danger"
                      >
                        Desconectar
                      </button>
                    )}
                    <button
                      type="button"
                      disabled={lbBusy || (!lbToken.trim() && !lbStatus?.configured)}
                      onClick={async () => {
                        setLbBusy(true);
                        setLbMsg(null);
                        try {
                          const s = await saveListenBrainzConfig(config, {
                            api_url: lbApiUrl,
                            token: lbToken.trim() || undefined,
                            enabled: true,
                          });
                          setLbStatus(s);
                          setLbToken("");
                          setLbMsg({
                            ok: true,
                            text: s.username
                              ? `Conectado como @${s.username}!`
                              : "ListenBrainz salvo!",
                          });
                        } catch (err) {
                          setLbMsg({
                            ok: false,
                            text: err instanceof Error ? err.message : "Falha ao validar token.",
                          });
                        } finally {
                          setLbBusy(false);
                        }
                      }}
                      className="btn-press rounded-lg border border-border bg-surface-elevated px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover disabled:opacity-50"
                    >
                      {lbBusy ? "Validando..." : "Salvar scrobbler"}
                    </button>
                  </div>
                  {lbMsg && (
                    <p className={`text-[11px] ${lbMsg.ok ? "text-ok" : "text-danger"}`}>
                      {lbMsg.text}
                    </p>
                  )}
                </div>

                {testResult && (
                  <div
                    className={`flex items-start gap-2 rounded-lg px-3 py-2.5 text-xs ${
                      testResult.ok ? "bg-ok-soft text-ok" : "bg-danger-soft text-danger"
                    }`}
                  >
                    {testResult.ok ? (
                      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
                    ) : (
                      <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                    )}
                    <span>{testResult.message}</span>
                  </div>
                )}

                <div className="mt-2 flex items-center justify-end gap-2">
                  <button
                    type="button"
                    onClick={handleTest}
                    disabled={testing}
                    className="btn-press rounded-lg border border-border bg-surface px-4 py-2 text-sm font-medium text-ink hover:bg-surface-hover"
                  >
                    {testing ? "Testando..." : "Testar conexão"}
                  </button>
                  <button
                    type="submit"
                    className="btn-press rounded-lg bg-accent px-4 py-2 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
                  >
                    {t.save}
                  </button>
                </div>
              </form>
            ) : (
              <div className="flex flex-col gap-4">
                {alexaStatus?.remote_connected ? (
                  <div className="flex flex-col gap-3">
                    <div className="flex items-center justify-between rounded-lg bg-ok-soft px-3 py-2.5 text-xs text-ok">
                      <span className="flex items-center gap-2 font-medium">
                        <CheckCircle2 className="h-4 w-4 shrink-0" />
                        <span>Conectado direto ({alexaStatus.domain})</span>
                      </span>
                      {alexaStatus.has_refresh_token && (
                        <span className="text-[11px] opacity-90">Renovação automática ativa</span>
                      )}
                    </div>

                    <div className="flex flex-col gap-1.5">
                      <span className="text-xs font-medium text-ink-subtle">
                        Echos descobertos ({alexaStatus.echoes.length})
                      </span>
                      {alexaStatus.echoes.length === 0 ? (
                        <p className="rounded-lg bg-surface px-3 py-2.5 text-xs text-ink-muted">
                          Nenhum Echo online encontrado ainda.
                        </p>
                      ) : (
                        alexaStatus.echoes.map((echo) => (
                          <div
                            key={echo.serial}
                            className="flex items-center gap-2.5 rounded-lg bg-surface px-3 py-2 text-sm text-ink"
                          >
                            <Speaker className="h-4 w-4 shrink-0 text-accent" />
                            <span className="truncate font-medium">{echo.name}</span>
                          </div>
                        ))
                      )}
                    </div>

                    <div className="flex items-center justify-end gap-2">
                      <button
                        type="button"
                        disabled={alexaBusy}
                        onClick={handleSyncAlexa}
                        className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-border bg-surface px-3.5 py-2 text-xs font-medium text-ink hover:bg-surface-hover"
                      >
                        <RefreshCw className="h-3.5 w-3.5" />
                        <span>Atualizar Echos</span>
                      </button>
                      <button
                        type="button"
                        disabled={alexaBusy}
                        onClick={handleDisconnectAlexa}
                        className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-danger-soft px-3.5 py-2 text-xs font-medium text-danger hover:opacity-90"
                      >
                        <Unplug className="h-3.5 w-3.5" />
                        <span>Desconectar</span>
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="flex flex-col gap-3">
                    <p className="rounded-lg bg-surface px-3 py-2.5 text-xs leading-relaxed text-ink-muted">
                      Entre com sua conta Amazon direto pelo navegador para controlar seus Echos
                      pelo Sarau (play, pause, volume e handoff), sem Home Assistant e sem copiar
                      cookies.
                    </p>

                    <div className="grid grid-cols-2 gap-2.5">
                      <label className="flex flex-col gap-1 text-xs">
                        <span className="font-medium text-ink">Domínio</span>
                        <input
                          type="text"
                          value={alexaDomain}
                          onChange={(e) => setAlexaDomain(e.target.value)}
                          className="rounded-lg border border-border bg-surface px-2.5 py-2 text-xs text-ink"
                        />
                      </label>
                      <label className="flex flex-col gap-1 text-xs">
                        <span className="font-medium text-ink">Idioma</span>
                        <input
                          type="text"
                          value={alexaLocale}
                          onChange={(e) => setAlexaLocale(e.target.value)}
                          className="rounded-lg border border-border bg-surface px-2.5 py-2 text-xs text-ink"
                        />
                      </label>
                    </div>

                    <label className="flex flex-col gap-1 text-xs">
                      <span className="font-medium text-ink">Invocação da skill</span>
                      <input
                        type="text"
                        value={alexaInvocation}
                        onChange={(e) => setAlexaInvocation(e.target.value)}
                        className="rounded-lg border border-border bg-surface px-2.5 py-2 text-xs text-ink"
                      />
                    </label>

                    {authSessionId && authLoginUrl ? (
                      <div className="flex flex-col gap-2.5 rounded-lg border border-accent bg-accent-soft px-3.5 py-3 text-xs text-accent-strong">
                        <p className="leading-relaxed">
                          Finalize o login na aba da Amazon que abriu no seu navegador. Assim que
                          concluir, seus Echos aparecem aqui automaticamente.
                        </p>
                        <div className="flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => void openExternalUrl(authLoginUrl)}
                            className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-accent px-3 py-1.5 text-xs font-semibold text-accent-ink hover:bg-accent-strong"
                          >
                            <ExternalLink className="h-3.5 w-3.5" />
                            <span>Abrir tela de login</span>
                          </button>
                          <button
                            type="button"
                            onClick={() => {
                              setAuthSessionId(null);
                              setAuthLoginUrl(null);
                            }}
                            className="btn-press rounded-lg border border-border bg-surface px-3 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover"
                          >
                            Cancelar
                          </button>
                        </div>
                      </div>
                    ) : (
                      <button
                        type="button"
                        disabled={alexaBusy}
                        onClick={handleStartAmazonLogin}
                        className="btn-press inline-flex items-center justify-center gap-2 rounded-lg bg-accent px-4 py-2.5 text-sm font-semibold text-accent-ink hover:bg-accent-strong"
                      >
                        <LogIn className="h-4 w-4" />
                        <span>{alexaBusy ? "Abrindo Amazon..." : "Entrar com Amazon"}</span>
                      </button>
                    )}

                    <details className="rounded-lg border border-border bg-surface px-3 py-2 text-xs">
                      <summary className="cursor-pointer font-medium text-ink-muted hover:text-ink">
                        Avançado: conectar com cookie manual
                      </summary>
                      <form onSubmit={handleConnectAlexa} className="mt-3 flex flex-col gap-2.5">
                        <textarea
                          required
                          rows={3}
                          value={alexaCookie}
                          onChange={(e) => setAlexaCookie(e.target.value)}
                          placeholder="session-id=...; ubid-acbbr=...; csrf=..."
                          className="rounded-lg border border-border bg-surface-elevated px-2.5 py-2 font-mono text-[11px] text-ink placeholder:text-ink-subtle"
                        />
                        <div className="flex justify-end">
                          <button
                            type="submit"
                            disabled={alexaBusy}
                            className="btn-press rounded-lg border border-border bg-surface-elevated px-3.5 py-1.5 text-xs font-medium text-ink hover:bg-surface-hover"
                          >
                            {alexaBusy ? "Conectando..." : "Conectar com cookie"}
                          </button>
                        </div>
                      </form>
                    </details>
                  </div>
                )}

                {alexaMessage && (
                  <div
                    className={`flex items-start gap-2 rounded-lg px-3 py-2.5 text-xs ${
                      alexaMessage.ok ? "bg-ok-soft text-ok" : "bg-danger-soft text-danger"
                    }`}
                  >
                    {alexaMessage.ok ? (
                      <CheckCircle2 className="mt-0.5 h-4 w-4 shrink-0" />
                    ) : (
                      <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
                    )}
                    <span>{alexaMessage.text}</span>
                  </div>
                )}
              </div>
            )}
          </motion.div>
        </div>
      )}
    </AnimatePresence>
  );
}

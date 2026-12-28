import type { DeviceDirective, RepeatMode, SessionSnapshot, Track } from "../types/protocol";
import { buildCoverUrl, buildStreamUrl, scrobbleTrack } from "./api";
import type { SarauConfig } from "./config";

interface AudioEngineCallbacks {
  onProgress: (trackId: string, positionMs: number) => void;
  onTrackEnded: (gaplessAdvancedTrackId?: string) => void;
  onMediaPlay: () => void;
  onMediaPause: () => void;
  onMediaNext: () => void;
  onMediaPrevious: () => void;
  onMediaSeek: (positionMs: number) => void;
  onPlaybackError: (message: string) => void;
}

/**
 * Dual-element lossless gapless AudioEngine.
 * Zero transcoding: streams the original FLAC/source files directly from the Hub.
 */
export class AudioEngine {
  private audioA: HTMLAudioElement;
  private audioB: HTMLAudioElement;
  private activeSlot: "a" | "b" = "a";
  private config: SarauConfig;
  private callbacks: AudioEngineCallbacks;
  private activeTrack: Track | null = null;
  private upcomingTrack: Track | null = null;
  private preloadedTrackId: string | null = null;
  private repeatMode: RepeatMode = "off";
  private isActiveDevice = false;
  private scrobbledTrackId: string | null = null;
  private nowPlayingSentId: string | null = null;
  private heartbeatTimer: number | null = null;
  private audioCtx: AudioContext | null = null;
  private gainNode: GainNode | null = null;
  private currentVolume = 1.0;
  private analyser: AnalyserNode | null = null;
  private freqBuf: Uint8Array<ArrayBuffer> | null = null;
  private analyserDisabled = false;

  constructor(config: SarauConfig, callbacks: AudioEngineCallbacks) {
    this.config = config;
    this.callbacks = callbacks;
    this.audioA = this.createElement();
    this.audioB = this.createElement();
    this.bindAudioEvents(this.audioA, "a");
    this.bindAudioEvents(this.audioB, "b");
    this.bindMediaSession();
  }

  private get audio(): HTMLAudioElement {
    return this.activeSlot === "a" ? this.audioA : this.audioB;
  }

  private get standby(): HTMLAudioElement {
    return this.activeSlot === "a" ? this.audioB : this.audioA;
  }

  private createElement(): HTMLAudioElement {
    const el = new Audio();
    el.crossOrigin = "anonymous";
    el.preload = "auto";
    return el;
  }

  private applyVolumeGain(scalar: number): void {
    const v = Math.max(0, Math.min(1, Number.isFinite(scalar) ? scalar : 1));
    this.currentVolume = v;
    if (this.gainNode && this.audioCtx) {
      // Keep element volume at unity so WebKitGTK/GStreamer never double-scales or ignores changes.
      this.audioA.volume = 1;
      this.audioB.volume = 1;
      if (this.audioCtx.state === "running") {
        this.gainNode.gain.setTargetAtTime(v, this.audioCtx.currentTime, 0.012);
      } else {
        this.gainNode.gain.value = v;
      }
    } else {
      this.audioA.volume = v;
      this.audioB.volume = v;
    }
  }

  setVolume(volumePercent: number): void {
    this.applyVolumeGain(volumePercent / 100);
  }

  private ensureAnalyser(): void {
    if (this.analyser || this.analyserDisabled || typeof window === "undefined") return;
    try {
      const Ctor =
        window.AudioContext ||
        (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!Ctor) {
        this.analyserDisabled = true;
        return;
      }
      const ctx = new Ctor();
      const gain = ctx.createGain();
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      analyser.smoothingTimeConstant = 0.82;
      const srcA = ctx.createMediaElementSource(this.audioA);
      const srcB = ctx.createMediaElementSource(this.audioB);
      srcA.connect(gain);
      srcB.connect(gain);
      gain.connect(analyser);
      analyser.connect(ctx.destination);
      this.audioA.volume = 1;
      this.audioB.volume = 1;
      gain.gain.value = this.currentVolume;
      this.audioCtx = ctx;
      this.gainNode = gain;
      this.analyser = analyser;
      this.freqBuf = new Uint8Array(new ArrayBuffer(analyser.frequencyBinCount));
    } catch {
      this.analyserDisabled = true;
    }
  }

  getFrequencyBands(count = 32): Float32Array | null {
    if (!this.isActiveDevice || !this.analyser || !this.freqBuf || this.audio.paused) {
      return null;
    }
    try {
      this.analyser.getByteFrequencyData(this.freqBuf);
      const out = new Float32Array(count);
      const bins = Math.min(this.freqBuf.length, 64);
      const step = bins / count;
      for (let i = 0; i < count; i += 1) {
        const start = Math.floor(i * step);
        const end = Math.max(start + 1, Math.floor((i + 1) * step));
        let sum = 0;
        for (let j = start; j < end && j < this.freqBuf.length; j += 1) {
          sum += this.freqBuf[j];
        }
        out[i] = Math.min(1, sum / ((end - start) * 255));
      }
      return out;
    } catch {
      return null;
    }
  }

  updateConfig(config: SarauConfig): void {
    this.config = config;
  }

  syncUpcoming(snapshot: SessionSnapshot): void {
    this.repeatMode = snapshot.repeat;
    if (!this.isActiveDevice || snapshot.current_index === null || snapshot.queue.length === 0) {
      this.upcomingTrack = null;
      return;
    }
    const idx = snapshot.current_index;
    let next: Track | null = null;
    if (snapshot.repeat === "one") {
      next = snapshot.queue[idx] ?? null;
    } else if (idx + 1 < snapshot.queue.length) {
      next = snapshot.queue[idx + 1] ?? null;
    } else if (snapshot.repeat === "all" && snapshot.queue.length > 0) {
      next = snapshot.queue[0] ?? null;
    }
    this.upcomingTrack = next;
    // If current track is short (< 35s) or already close to ending, preload immediately.
    if (next && this.activeTrack) {
      const remaining = (this.activeTrack.duration_ms || this.audio.duration * 1000) - this.currentPositionMs();
      if (!Number.isFinite(remaining) || remaining <= 25_000) {
        this.maybePreloadStandby();
      }
    }
  }

  private maybePreloadStandby(): void {
    const next = this.upcomingTrack;
    if (!next || !this.isActiveDevice || this.repeatMode === "one") return;
    if (this.activeTrack?.id === next.id) return;
    if (this.preloadedTrackId === next.id) return;

    this.preloadedTrackId = next.id;
    const el = this.standby;
    el.pause();
    el.volume = this.gainNode ? 1 : this.currentVolume;
    el.src = buildStreamUrl(this.config, next.id);
    el.load();
  }

  applyDirective(directive: DeviceDirective): void {
    switch (directive.action) {
      case "activate": {
        this.isActiveDevice = true;
        this.applyVolumeGain(directive.volume / 100);

        const sameTrack = this.activeTrack?.id === directive.track.id;
        this.activeTrack = directive.track;

        if (!sameTrack) {
          // If standby already has this exact track preloaded, swap into it cleanly.
          if (this.preloadedTrackId === directive.track.id && this.standby.src) {
            this.audio.pause();
            this.activeSlot = this.activeSlot === "a" ? "b" : "a";
            this.preloadedTrackId = null;
          } else {
            this.standby.pause();
            this.audio.src = buildStreamUrl(this.config, directive.track.id);
            this.audio.load();
          }
          this.scrobbledTrackId = null;
          this.nowPlayingSentId = null;
        }

        if (!sameTrack || Math.abs(this.audio.currentTime * 1000 - directive.position_ms) > 1500) {
          this.seekSafely(directive.position_ms);
        }
        this.updateMediaMetadata(directive.track);

        if (directive.playing) {
          this.ensureAnalyser();
          if (this.audioCtx?.state === "suspended") {
            void this.audioCtx.resume().catch(() => undefined);
          }
          if (this.audio.paused) {
            void this.audio.play().catch(() => {
              this.callbacks.onPlaybackError(
                "O navegador bloqueou a reprodução automática. Clique em Play para liberar o áudio.",
              );
            });
          }
          if (this.nowPlayingSentId !== directive.track.id) {
            this.nowPlayingSentId = directive.track.id;
            void scrobbleTrack(this.config, directive.track.id, false);
          }
          this.startHeartbeat();
        } else {
          this.audio.pause();
          this.stopHeartbeat();
        }
        break;
      }

      case "deactivate": {
        this.isActiveDevice = false;
        this.stopHeartbeat();
        this.audioA.pause();
        this.audioB.pause();
        break;
      }

      case "play": {
        if (!this.isActiveDevice) return;
        this.ensureAnalyser();
        if (this.audioCtx?.state === "suspended") {
          void this.audioCtx.resume().catch(() => undefined);
        }
        if (Math.abs(this.audio.currentTime * 1000 - directive.position_ms) > 1500) {
          this.seekSafely(directive.position_ms);
        }
        void this.audio.play().catch(() => {
          this.callbacks.onPlaybackError(
            "Clique em Play para permitir a reprodução de áudio neste dispositivo.",
          );
        });
        this.startHeartbeat();
        break;
      }

      case "pause": {
        this.stopHeartbeat();
        this.audio.pause();
        if (Math.abs(this.audio.currentTime * 1000 - directive.position_ms) > 1500) {
          this.seekSafely(directive.position_ms);
        }
        break;
      }

      case "seek": {
        this.seekSafely(directive.position_ms);
        break;
      }

      case "set_volume": {
        this.applyVolumeGain(directive.volume / 100);
        break;
      }
    }
  }

  currentPositionMs(): number {
    if (!Number.isFinite(this.audio.currentTime)) return 0;
    return Math.max(0, Math.floor(this.audio.currentTime * 1000));
  }

  syncRemoteMetadata(track: Track | null, playing: boolean): void {
    if (!track) return;
    if (!this.isActiveDevice) {
      this.updateMediaMetadata(track);
      if ("mediaSession" in navigator) {
        navigator.mediaSession.playbackState = playing ? "playing" : "paused";
      }
    }
  }

  destroy(): void {
    this.stopHeartbeat();
    this.audioA.pause();
    this.audioA.src = "";
    this.audioB.pause();
    this.audioB.src = "";
    if (this.audioCtx) {
      void this.audioCtx.close().catch(() => undefined);
      this.audioCtx = null;
      this.gainNode = null;
      this.analyser = null;
      this.freqBuf = null;
    }
  }

  private seekSafely(positionMs: number): void {
    const el = this.audio;
    const targetSec = Math.max(0, positionMs / 1000);
    const apply = () => {
      try {
        el.currentTime = targetSec;
      } catch {
        // wait for metadata
      }
    };

    if (el.readyState >= 1) {
      apply();
    } else {
      const onLoaded = () => {
        apply();
        el.removeEventListener("loadedmetadata", onLoaded);
      };
      el.addEventListener("loadedmetadata", onLoaded);
    }
  }

  private startHeartbeat(): void {
    if (this.heartbeatTimer !== null) return;
    this.heartbeatTimer = window.setInterval(() => {
      if (!this.isActiveDevice || !this.activeTrack || this.audio.paused) return;
      const posMs = this.currentPositionMs();
      this.callbacks.onProgress(this.activeTrack.id, posMs);

      const durMs = this.activeTrack.duration_ms || this.audio.duration * 1000;
      if (Number.isFinite(durMs) && durMs > 0 && durMs - posMs <= 25_000) {
        this.maybePreloadStandby();
      }

      const scrobbleThreshold = Math.min(durMs * 0.5, 240_000);
      if (
        durMs > 10_000 &&
        posMs >= scrobbleThreshold &&
        this.scrobbledTrackId !== this.activeTrack.id
      ) {
        this.scrobbledTrackId = this.activeTrack.id;
        void scrobbleTrack(this.config, this.activeTrack.id, true);
      }
    }, 1000);
  }

  private stopHeartbeat(): void {
    if (this.heartbeatTimer !== null) {
      window.clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
  }

  private bindAudioEvents(el: HTMLAudioElement, slot: "a" | "b"): void {
    el.addEventListener("ended", () => {
      if (!this.isActiveDevice || this.activeSlot !== slot) return;

      // Instantaneous gapless handoff when standby already buffered the upcoming track.
      if (
        this.upcomingTrack &&
        this.repeatMode !== "one" &&
        this.preloadedTrackId === this.upcomingTrack.id &&
        this.standby.readyState >= 2
      ) {
        const nextTrack = this.upcomingTrack;
        this.activeSlot = slot === "a" ? "b" : "a";
        this.activeTrack = nextTrack;
        this.preloadedTrackId = null;
        this.scrobbledTrackId = null;
        this.nowPlayingSentId = nextTrack.id;
        this.applyVolumeGain(this.currentVolume);
        this.audio.currentTime = 0;
        void this.audio.play().catch(() => undefined);
        this.updateMediaMetadata(nextTrack);
        void scrobbleTrack(this.config, nextTrack.id, false);
        this.callbacks.onTrackEnded(nextTrack.id);
        return;
      }

      this.callbacks.onTrackEnded();
    });

    el.addEventListener("play", () => {
      if (this.activeSlot === slot && "mediaSession" in navigator) {
        navigator.mediaSession.playbackState = "playing";
      }
    });

    el.addEventListener("pause", () => {
      if (this.activeSlot === slot && "mediaSession" in navigator) {
        navigator.mediaSession.playbackState = "paused";
      }
    });

    el.addEventListener("error", () => {
      if (this.isActiveDevice && this.activeSlot === slot && this.activeTrack) {
        this.callbacks.onPlaybackError(`Não foi possível carregar "${this.activeTrack.title}".`);
      }
    });
  }

  private updateMediaMetadata(track: Track): void {
    if (!("mediaSession" in navigator)) return;
    const cover = buildCoverUrl(this.config, track.cover_art_id, 512);
    navigator.mediaSession.metadata = new MediaMetadata({
      title: track.title,
      artist: track.artist,
      album: track.album,
      artwork: cover ? [{ src: cover, sizes: "512x512" }] : [],
    });
  }

  private bindMediaSession(): void {
    if (!("mediaSession" in navigator)) return;
    try {
      navigator.mediaSession.setActionHandler("play", () => this.callbacks.onMediaPlay());
      navigator.mediaSession.setActionHandler("pause", () => this.callbacks.onMediaPause());
      navigator.mediaSession.setActionHandler("nexttrack", () => this.callbacks.onMediaNext());
      navigator.mediaSession.setActionHandler("previoustrack", () =>
        this.callbacks.onMediaPrevious(),
      );
      navigator.mediaSession.setActionHandler("seekto", (details) => {
        if (typeof details.seekTime === "number") {
          this.callbacks.onMediaSeek(Math.floor(details.seekTime * 1000));
        }
      });
    } catch {
      // unsupported media session action
    }
  }
}

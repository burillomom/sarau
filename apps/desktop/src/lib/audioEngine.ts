import type { DeviceDirective, Track } from "../types/protocol";
import { buildCoverUrl, buildStreamUrl, scrobbleTrack } from "./api";
import type { SarauConfig } from "./config";

interface AudioEngineCallbacks {
  onProgress: (trackId: string, positionMs: number) => void;
  onTrackEnded: () => void;
  onMediaPlay: () => void;
  onMediaPause: () => void;
  onMediaNext: () => void;
  onMediaPrevious: () => void;
  onMediaSeek: (positionMs: number) => void;
  onPlaybackError: (message: string) => void;
}

export class AudioEngine {
  private audio: HTMLAudioElement;
  private config: SarauConfig;
  private callbacks: AudioEngineCallbacks;
  private activeTrack: Track | null = null;
  private isActiveDevice = false;
  private scrobbledTrackId: string | null = null;
  private nowPlayingSentId: string | null = null;
  private heartbeatTimer: number | null = null;
  private audioCtx: AudioContext | null = null;
  private analyser: AnalyserNode | null = null;
  private freqBuf: Uint8Array<ArrayBuffer> | null = null;
  private analyserDisabled = false;

  constructor(config: SarauConfig, callbacks: AudioEngineCallbacks) {
    this.config = config;
    this.callbacks = callbacks;
    this.audio = new Audio();
    this.audio.crossOrigin = "anonymous";
    this.audio.preload = "auto";
    this.bindAudioEvents();
    this.bindMediaSession();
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
      const source = ctx.createMediaElementSource(this.audio);
      const analyser = ctx.createAnalyser();
      analyser.fftSize = 256;
      analyser.smoothingTimeConstant = 0.82;
      source.connect(analyser);
      analyser.connect(ctx.destination);
      this.audioCtx = ctx;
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

  applyDirective(directive: DeviceDirective): void {
    switch (directive.action) {
      case "activate": {
        this.isActiveDevice = true;
        this.audio.volume = Math.max(0, Math.min(1, directive.volume / 100));
        const sameTrack = this.activeTrack?.id === directive.track.id;
        this.activeTrack = directive.track;

        if (!sameTrack) {
          this.scrobbledTrackId = null;
          this.nowPlayingSentId = null;
          this.audio.src = buildStreamUrl(this.config, directive.track.id);
          this.audio.load();
        }

        this.seekSafely(directive.position_ms);
        this.updateMediaMetadata(directive.track);

        if (directive.playing) {
          this.ensureAnalyser();
          if (this.audioCtx?.state === "suspended") {
            void this.audioCtx.resume().catch(() => undefined);
          }
          void this.audio.play().catch(() => {
            this.callbacks.onPlaybackError(
              "O navegador bloqueou a reprodução automática. Clique em Play para liberar o áudio.",
            );
          });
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
        this.audio.pause();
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
        this.audio.volume = Math.max(0, Math.min(1, directive.volume / 100));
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
    this.audio.pause();
    this.audio.src = "";
    if (this.audioCtx) {
      void this.audioCtx.close().catch(() => undefined);
      this.audioCtx = null;
      this.analyser = null;
      this.freqBuf = null;
    }
  }

  private seekSafely(positionMs: number): void {
    const targetSec = Math.max(0, positionMs / 1000);
    const apply = () => {
      try {
        this.audio.currentTime = targetSec;
      } catch {
        // wait for metadata
      }
    };

    if (this.audio.readyState >= 1) {
      apply();
    } else {
      const onLoaded = () => {
        apply();
        this.audio.removeEventListener("loadedmetadata", onLoaded);
      };
      this.audio.addEventListener("loadedmetadata", onLoaded);
    }
  }

  private startHeartbeat(): void {
    if (this.heartbeatTimer !== null) return;
    this.heartbeatTimer = window.setInterval(() => {
      if (!this.isActiveDevice || !this.activeTrack || this.audio.paused) return;
      const posMs = this.currentPositionMs();
      this.callbacks.onProgress(this.activeTrack.id, posMs);

      const durMs = this.activeTrack.duration_ms || this.audio.duration * 1000;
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

  private bindAudioEvents(): void {
    this.audio.addEventListener("ended", () => {
      if (this.isActiveDevice) {
        this.callbacks.onTrackEnded();
      }
    });

    this.audio.addEventListener("play", () => {
      if ("mediaSession" in navigator) {
        navigator.mediaSession.playbackState = "playing";
      }
    });

    this.audio.addEventListener("pause", () => {
      if ("mediaSession" in navigator) {
        navigator.mediaSession.playbackState = "paused";
      }
    });

    this.audio.addEventListener("error", () => {
      if (this.isActiveDevice && this.activeTrack) {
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

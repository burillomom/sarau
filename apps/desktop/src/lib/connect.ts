import { PROTOCOL_VERSION, type ClientMessage, type ServerMessage } from "../types/protocol";
import { buildWsUrl } from "./api";
import type { SarauConfig } from "./config";

export type ConnectionState = "connecting" | "connected" | "reconnecting" | "disconnected";

interface ConnectHandlers {
  onStateChange: (state: ConnectionState) => void;
  onMessage: (msg: ServerMessage) => void;
}

export class ConnectClient {
  private ws: WebSocket | null = null;
  private config: SarauConfig;
  private handlers: ConnectHandlers;
  private stopped = false;
  private retryMs = 1000;
  private reconnectTimer: number | null = null;
  private pingTimer: number | null = null;

  constructor(config: SarauConfig, handlers: ConnectHandlers) {
    this.config = config;
    this.handlers = handlers;
  }

  start(): void {
    this.stopped = false;
    this.open(false);
  }

  stop(): void {
    this.stopped = true;
    this.clearTimers();
    if (this.ws) {
      try {
        this.ws.close(1000, "client shutdown");
      } catch {
        // ignore
      }
      this.ws = null;
    }
    this.handlers.onStateChange("disconnected");
  }

  send(msg: ClientMessage): boolean {
    if (!this.ws || this.ws.readyState !== WebSocket.OPEN) {
      return false;
    }
    try {
      this.ws.send(JSON.stringify(msg));
      return true;
    } catch {
      return false;
    }
  }

  private open(isRetry: boolean): void {
    if (this.stopped) return;
    this.clearTimers();
    this.handlers.onStateChange(isRetry ? "reconnecting" : "connecting");

    let socket: WebSocket;
    try {
      socket = new WebSocket(buildWsUrl(this.config));
    } catch {
      this.scheduleReconnect();
      return;
    }

    this.ws = socket;

    socket.addEventListener("open", () => {
      if (this.stopped || this.ws !== socket) return;
      this.retryMs = 1000;
      this.send({
        type: "hello",
        protocol_version: PROTOCOL_VERSION,
        device_id: this.config.deviceId,
        name: this.config.deviceName,
        kind: this.config.deviceKind,
        capabilities: {
          can_play_audio: true,
          can_control_volume: true,
        },
      });
      this.handlers.onStateChange("connected");
      this.pingTimer = window.setInterval(() => {
        this.send({ type: "ping", ts_ms: Date.now() });
      }, 20_000);
    });

    socket.addEventListener("message", (event) => {
      if (this.stopped || this.ws !== socket) return;
      try {
        const parsed = JSON.parse(String(event.data)) as ServerMessage;
        this.handlers.onMessage(parsed);
      } catch {
        // ignore malformed frame
      }
    });

    socket.addEventListener("close", () => {
      if (this.ws === socket) {
        this.ws = null;
      }
      this.clearTimers();
      if (!this.stopped) {
        this.scheduleReconnect();
      }
    });

    socket.addEventListener("error", () => {
      // close event handles reconnect
    });
  }

  private scheduleReconnect(): void {
    const delay = this.retryMs;
    this.retryMs = Math.min(this.retryMs * 1.75, 10_000);
    this.handlers.onStateChange("reconnecting");
    this.reconnectTimer = window.setTimeout(() => {
      this.open(true);
    }, delay);
  }

  private clearTimers(): void {
    if (this.reconnectTimer !== null) {
      window.clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.pingTimer !== null) {
      window.clearInterval(this.pingTimer);
      this.pingTimer = null;
    }
  }
}

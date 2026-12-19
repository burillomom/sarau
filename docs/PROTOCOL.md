# Sarau Connect Protocol (v1)

The Sarau Connect Protocol coordinates a single authoritative **Session** across all connected **Devices** over WebSocket.

## Endpoint

```
GET /api/ws
```

When `SARAU_AUTH_TOKEN` is configured on the **Hub**, clients pass it via `?token=<token>` or the `Authorization: Bearer <token>` header.

## Connection Lifecycle

1. Client opens the WebSocket connection.
2. Client immediately sends a `hello` frame declaring `protocol_version`, a stable `device_id`, human-readable `name`, `kind`, and `capabilities`.
3. Hub registers the **Device** and replies with a `welcome` frame containing the current `SessionSnapshot`.
4. All subsequent state mutations broadcast a `state` frame with an incremented monotonic `revision` to every connected **Device**.
5. Playback instructions (`directive` frames) are unicast **only** to the **Device** that must act on them.
6. Client sends `ping` periodically to keep the connection alive; Hub responds with `pong`.

## Framing

All messages are UTF-8 JSON objects tagged with `"type"` in `snake_case`.

### Client -> Hub (`ClientMessage`)

| `type` | Fields | Purpose |
|---|---|---|
| `hello` | `protocol_version`, `device_id`, `name`, `kind`, `capabilities` | Registers the device in the session |
| `command` | `command` (`ClientCommand`) | Requests a session mutation or handoff |
| `progress` | `track_id`, `position_ms` | Reports playback clock from the **Active Device** |
| `ping` | `ts_ms` | Keepalive and latency check |

### Hub -> Client (`ServerMessage`)

| `type` | Fields | Purpose |
|---|---|---|
| `welcome` | `protocol_version`, `device_id`, `snapshot` | Initial acknowledgment and session snapshot |
| `state` | `snapshot` (`SessionSnapshot`) | Authoritative session state broadcast |
| `directive` | `directive` (`DeviceDirective`) | Unicast playback command for this device |
| `error` | `code`, `message` | Command rejection or protocol error |
| `pong` | `ts_ms`, `server_ts_ms` | Keepalive response |

### Unicast Directives (`DeviceDirective`)

Tagged with `"action"` in `snake_case`:

- `activate`: `{ track, position_ms, playing, volume }` — load the track, seek to `position_ms`, apply `volume`, and play if `playing` is `true`.
- `deactivate`: pause and release audio focus; this device is no longer the **Active Device**.
- `play`: `{ position_ms }` — resume at `position_ms`.
- `pause`: `{ position_ms }` — pause at `position_ms`.
- `seek`: `{ position_ms }` — jump to `position_ms`.
- `set_volume`: `{ volume }` — update output level (`0..=100`).

## Revision & Clock Extrapolation

Every `SessionSnapshot` includes:

- `revision`: strictly increasing `u64`. Clients ignore snapshots older than the highest revision already applied.
- `position_ms`: anchored playback position at `updated_at_ms`.
- `updated_at_ms`: Unix epoch milliseconds when `position_ms` was anchored.

When `status` is `"playing"`, clients smoothly extrapolate:

```
estimated_position_ms = position_ms + max(0, now_ms - updated_at_ms)
```

clamped to the current track's `duration_ms`.

The **Active Device** sends `progress` heartbeats roughly every second. The Hub **ignores** progress frames from non-active devices or mismatched `track_id`s, and only broadcasts a full `state` snapshot when drift exceeds `2000ms` (preventing broadcast storms).

## Handoff Sequence

When Device B requests `handoff` targeting Device C:

1. Hub verifies Device C is online and has `capabilities.can_play_audio == true`.
2. Hub freezes `pos = effective_position_ms(now_ms)`.
3. Hub preserves current intent (`start_playing` if explicitly given, otherwise `status == playing`).
4. Hub unicasts `directive: deactivate` to the previous **Active Device** (if different from C).
5. Hub updates `active_device_id = C`, increments `revision`, and broadcasts `state`.
6. Hub unicasts `directive: activate { track, position_ms: pos, playing, volume }` to Device C.

## Active Device Disconnect Semantics

When the **Active Device** disconnects:

1. Hub freezes `position_ms = effective_position_ms(now_ms)`.
2. Hub transitions `status` from `playing` to `paused` so music does not unexpectedly start blasting on another room's speakers.
3. Hub clears `active_device_id` (assigning no device until another connects or is targeted), increments `revision`, and broadcasts `state`.

# Hub-authoritative session and stream proxy

Instead of peer-to-peer casting between clients or sharing raw OpenSubsonic credentials with every device, the Hub owns the single authoritative Session and proxies media and cover art streams from the Music Source.

## Considered Options

- **Direct client-to-Navidrome streaming with shared state:** Reduces Hub bandwidth, but leaks Navidrome credentials to every client and breaks environments where clients reach the Hub over Tailscale or a reverse proxy while Navidrome stays on the LAN.
- **UPnP/DLNA casting from the phone:** Couples playback to the phone staying awake and cannot reach Alexa or remote devices over WAN.

## Consequences

- Audio seeking still works seamlessly because the Hub forwards HTTP `Range` headers and upstream `206 Partial Content` responses without buffering entire files.
- Devices outside the home LAN only need access to the Hub URL, and a single optional `SARAU_AUTH_TOKEN` protects every endpoint.
- Scrobbling and playback progress converge on the Hub, avoiding duplicate scrobbles during Handoff.

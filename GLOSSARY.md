# Sarau

A self-hosted music listening environment where playback moves effortlessly across every room and screen connected to a user's personal library.

## Language

**Hub**:
The central authority that owns the **Session**, tracks connected **Devices**, brokers **Music Source** access, and coordinates **Handoff**.
_Avoid_: Server, backend, controller

**Music Source**:
An external catalog supplying tracks, albums, artists, playlists, favorites, and cover art to the **Hub**.
_Avoid_: Provider, library server, origin

**Device**:
Any client or speaker endpoint capable of observing a **Session**, issuing playback controls, or rendering audio.
_Avoid_: Client, node, player, endpoint

**Active Device**:
The single **Device** currently responsible for rendering audio for the **Session**.
_Avoid_: Master, host, primary player

**Session**:
The shared, authoritative playback state—**Queue**, current position, playback status, volume, shuffle, and repeat—synchronized across all connected **Devices**.
_Avoid_: Room, state, player state

**Queue**:
The ordered list of tracks scheduled for playback inside the **Session**.
_Avoid_: Playlist, up next, tracklist

**Handoff**:
The atomic transfer of the **Active Device** role from one **Device** to another while preserving the **Queue**, track, position, and playback intent.
_Avoid_: Cast, push, switch, transfer

**Device Adapter**:
A bridge that translates **Hub** directives into controls and audio streams understood by a closed ecosystem **Device** that cannot connect natively.
_Avoid_: Plugin, driver, connector

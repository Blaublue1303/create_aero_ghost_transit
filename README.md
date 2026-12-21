# Create: Aero Ghost Transit

Level of detail for automated airships of **Create Aeronautics: Automated Logistics** (AAL), NeoForge 1.21.1.

| Nearest player | What happens |
|---|---|
| closer than `materializeDistance` (128) | The real ship is there, with physics and all blocks. AAL brings it back also **in the middle of its route** and at timed / Redstone Link stops. |
| up to `ghostDistance` (512) | The server only advances the position (AAL's unloaded transit). Players see a plain black box where the ship is. |
| further away | Only the position advances. Nothing is sent or drawn. |

Made with AI assistance (Claude by Anthropic).

## How it works

- AAL already simulates unloaded ships (`tickUnloadedTransit`) but only brings them back at hold points. A mixin
  calls AAL's own `tryMaterializeUnloadedShip` when a player is near. There is no own loading or teleport logic.
- After a mid-route restore, AAL holds a Sable lease. It is released as soon as AAL's catch is finished, so the ship
  can unload normally again. Leases at real dock stops are never touched.
- Only `TransportMode.AIRSHIP`. `TRAIN` (Simurail) is unchanged.
- Never two ships: nothing is done while the ship's sub-level is live, `STORED_BODY_AMBIGUOUS` / `CORRUPT` are logged
  once and not forced, and if another sub-level is where the ship would appear the restore waits.
- The black box is a custom packet (no entity), sent at most every `updateIntervalTicks`, interpolated on the client,
  hidden as soon as the client has the real sub-level, removed after 40 ticks without an update.
- Unloading is Sable's normal chunk unloading: a ship stays loaded as long as players keep its chunks loaded
  (view distance), even beyond 128 blocks.

## Config (`serverconfig/aeroghosttransit-server.toml`)

`enabled`, `materializeDistance` (128), `unloadHysteresis` (32), `ghostEnabled`, `ghostDistance` (512),
`updateIntervalTicks` (10), `driveActiveFrequency` (two item ids; while AAL flies a loaded ship a Redstone Link
signal is sent on this frequency, e.g. to switch the ship's own drive off. Empty = off).

## Command

`/aeroghost status` (operators): state, position and nearest player per ship.

## Compatibility

Needs Create 6.0.10+, AAL 0.6.2+ (checked: 0.6.2 and 0.7.0), Sable 2.x (2.0.5 to 2.0.7 checked). Without AAL, or if a name in AAL changed,
the mod switches itself off with a log message. Install on server and clients; clients without it just see no box.

## License

MIT

## Config (0.2.0)
- Server (`serverconfig/aeroghosttransit-server.toml`): `materializeDistance`, `ghostDistance`, `maxGhostsPerPlayer`, `updateIntervalTicks`, `driveActiveFrequency`.
- Client (`config/aeroghosttransit-client.toml`): `ghostRendering`, `ghostColor`, `faceShading`, `maxVisibleGhosts`.

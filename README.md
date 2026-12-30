# Create: Aero Ghost Transit

Level of detail for automated airships of **Create Aeronautics: Automated Logistics** (AAL), NeoForge 1.21.1.

| Nearest player | What happens |
|---|---|
| closer than `materializeDistance` (128) | The real ship is there, with physics and all blocks. AAL brings it back also **in the middle of its route** and at timed / Redstone Link stops. |
| up to `ghostDistance` (512) | The server only advances the position (AAL's unloaded transit). Players see the shape of the ship (dark, coloured or a plain box). |
| further away | Only the position advances. Nothing is sent or drawn. |

Made with AI assistance (Claude by Anthropic).

## How it works

- AAL already simulates unloaded ships (`tickUnloadedTransit`) but only brings them back at hold points. A mixin
  calls AAL's own `tryMaterializeUnloadedShip` when a player is near. AAL loads and
  places the ship itself.
- AAL only teleports the body with the transponder. Everything attached to it (coupled cars, bearing parts, bodies on
  ropes or springs) is moved along with the same movement (`moveAttachedShips`).
- After a server restart AAL waits until the next route point of a ship is loaded. That chunk is loaded for a few
  seconds, at most 4 routes at once, so the route goes on without a player (`resumeAfterRestart`).
- After a mid-route restore, AAL holds a Sable lease. It is released as soon as AAL's catch is finished, so the ship
  can unload normally again. Leases at real dock stops are never touched.
- Only `TransportMode.AIRSHIP`. `TRAIN` (Simurail) is unchanged.
- Never two ships: nothing is done while the ship's sub-level is live, `STORED_BODY_AMBIGUOUS` / `CORRUPT` are logged
  once and not forced, and if another sub-level is where the ship would appear the restore waits.
- The distant ship is a custom packet (no entity), sent at most every `updateIntervalTicks`, interpolated on the client,
  hidden as soon as the client has the real sub-level, removed after 40 ticks without an update.
- Ship shapes are scanned while a ship is loaded (a few chunk sections per tick), reduced to at most 40 cells along the
  longest side, sent once per player and saved in the world.
- Unloading is Sable's normal chunk unloading: a ship stays loaded as long as players keep its chunks loaded
  (view distance), even beyond 128 blocks.

## Config

In the game: Mods > Create: Aero Ghost Transit > Config (English and German), or a key set under Controls. The window
looks like Create's train schedule: a preview shows the ship at every distance, the two distances are marks that can be
dragged. Server settings can be changed there only in your own world.

- **Server** (`aeroghosttransit-server.toml`): `enabled`, `materializeDistance` (128), `unloadHysteresis` (32),
  `restoreLookaheadTicks` (20), `retryBlockedSeconds` (300), `excludedRoutes`,
  `moveAttachedShips`, `resumeAfterRestart`, `ghostEnabled`, `ghostDistance` (512),
  `updateIntervalTicks` (10), `maxGhostsPerPlayer` (64), `shapeResolution` (40, 0 = only boxes), `driveActiveFrequency`
  (two item ids; while AAL flies a loaded ship a Redstone Link signal is sent on this frequency, e.g. to switch the
  ship's own drive off. Empty = off).
- **Client** (`aeroghosttransit-client.toml`): `ghostRendering`, `ghostLook` (`SILHOUETTE`, `COLORED`, `BOX`),
  `ghostColor`, `faceShading`, `maxVisibleGhosts`.

## Commands (operators)

- `/aeroghost status`: state, position and nearest player per ship.
- `/aeroghost retry`: tries ships again that could not be brought back.

## Compatibility

Needs Create 6.0.10+, AAL 0.5.1+ (checked: every version from 0.5.1 to 0.7.0), Sable 2.x (2.0.0, 2.0.6 and 2.0.7
checked in CI). Without AAL, or if a name in AAL changed, the mod switches itself off with a log message. Install on
server and clients; clients without it just do not see the distant ships. Versions from 0.2.0 on can be mixed.

## License

MIT

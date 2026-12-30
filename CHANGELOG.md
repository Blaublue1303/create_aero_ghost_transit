# Changelog

## [0.5.0]
- **New settings window in the look of Create's train schedule** (Mods > Create: Aero Ghost Transit > Config, or a key you can set under Controls). It replaces the plain list.
- **Live preview:** a ship runs along a distance bar and shows what you see at that distance: the real ship, its distant shape or nothing. If the server has sent a distant ship, the preview shows that ship, else a small maglev. Drag it to turn it.
- **Drag the distances:** the bring-back distance and the range of the distant ships are two marks on the bar.
- Colour swatches or #RRGGBB, switches, and values that change with the mouse wheel. Changes apply at once.
- Server settings can be changed in your own world; on a server they are shown but locked.
- The old list with all settings is still there (button at the bottom left), also for excluded routes and the frequency.

## [0.4.0]
- **Coupled cars come along:** when a ship is brought back in the middle of its route, everything attached to it (docked or roped cars, turning parts of swivel bearings, bodies on springs) now moves with it. Before, only the part with the transponder was moved and the rest stayed where the ship had been unloaded. Server option `moveAttachedShips`.
- **Coupled cars in the distance:** attached parts are now drawn too, with their real shape (server and client need 0.4.0).
- **Routes go on after a server restart:** a ship that was on its way when the server stopped waited until a player came by at exactly that place. Now its chunk is loaded for a few seconds and the ship flies on by itself. Server option `resumeAfterRestart`.
- **Fast ships come back much sooner:** at 120 m/s a ship could already have passed the player before it was real. Several waiting times are gone.
- `/aeroghost status` shows how many routes still wait for their ship after a restart.
- New automatic tests: a ship with an attached body, a route at 120 m/s and a server restart during the flight.

## [0.3.0]
- **Real ship shapes in the distance:** instead of a plain box you see the shape of the ship. Client option `ghostLook`: `SILHOUETTE` (dark shape, default), `COLORED` (with the colours of its blocks) or `BOX` (as before). The server scans each ship a little per tick, sends the shape once and remembers it after a restart. Server option `shapeResolution` (0 = only boxes).
- **Works with more versions:** Automated Logistics 0.5.1 to 0.7.0 (before: 0.6.2 and newer).
- **Fast ships come back earlier:** a ship that flies towards a player is brought back up to 1 second ahead (`restoreLookaheadTicks`).
- **Blocked ships recover:** a ship that could not be brought back several times is tried again after 5 minutes (`retryBlockedSeconds`), or at once with the new command `/aeroghost retry`.
- **Settings in the game:** Mods > Create: Aero Ghost Transit > Config, in English and German.
- New server option `excludedRoutes`: route names the mod leaves alone.
- Fixed: a new ship that flew away before the first world save could not be brought back (error inside Automated Logistics), and the mod switched itself off. The world is now saved once for such a ship, and a problem with one ship no longer affects the others.
- Fixed: a ship stayed loaded if its route was stopped by hand while it was being brought back.
- Fixed: with more ships in range than `maxGhostsPerPlayer`, players got random ships instead of the nearest ones, and extra updates on turns were lost.
- 0.2.0 and 0.3.0 can be mixed on server and client; the older side shows plain boxes.

## [0.2.0]
- New client config `aeroghosttransit-client.toml`: `ghostRendering` (switch the boxes off), `ghostColor` (#RRGGBB), `faceShading` (sides and bottom a bit darker, so the box looks solid) and `maxVisibleGhosts` (only the nearest boxes are drawn).
- New server config `maxGhostsPerPlayer` (bandwidth limit on huge networks).
- The box is now a very dark blue-grey with shading instead of flat black. Set `ghostColor` to `#000000` for the old look.
- Unit tests for the new colour, shading and nearest-first logic.

## [0.1.2]
- Verified with Sable 2.0.7 (server start test in CI). No behaviour change.

## [0.1.1]
- Black box is drawn ahead along the ship velocity, so fast ships (120 m/s) are not drawn behind; extra update when the ship turns or stops. Network version 2 (0.1.0 clients see no box).

## [0.1.0]
- First version: automated airships come back mid-route when a player is near, black box in the distance,
  `/aeroghost status`, optional Redstone Link signal while Automated Logistics flies the ship.

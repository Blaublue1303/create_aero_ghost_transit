# Changelog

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

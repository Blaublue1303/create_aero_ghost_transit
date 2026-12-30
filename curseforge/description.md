> **Made with AI.** The code and texts of this mod were largely written by Claude (Anthropic) and reviewed and published by Blaublue1303. The logo is drawn by a script, the screenshot is a real in-game test image.

# Create: Aero Ghost Transit

A server-side helper for **Create Aeronautics: Automated Logistics**. Long automated airship routes (for example a maglev) normally fly "unloaded": the ship does not exist while nobody is near, and a player standing at the track sees nothing. This mod fixes that, and it keeps the cost low far away.

## What it does

- **Under 128 blocks** (configurable): the real ship is brought back in the middle of its route, using Automated Logistics' own restore, and flies on normally. When nobody is near any more it is put away again.
- **128 to 512 blocks:** only the server moves the ship's position. Players see the **shape of the ship** as a dark silhouette, moving smoothly. In the client config you can switch to **block colours** or a **plain box**. Nothing heavy is loaded: the shape is sent once and drawn as one simple mesh.
- **Coupled cars and turning parts** (docking connectors, ropes, springs, swivel bearings) come back together with the ship and are part of the distant shape.
- **After a server restart** ships that were on their way fly on by themselves.
- **Over 512 blocks:** nothing is sent and nothing is drawn.
- The distant ship is drawn **ahead along the ship's speed**, so fast ships (120 m/s tested) are not drawn behind, and an extra update is sent when the ship turns or stops.
- Optional: a Create Redstone Link frequency signal while Automated Logistics flies a loaded ship.
- `/aeroghost status` (operators) shows every route, its state and the nearest player. `/aeroghost retry` tries blocked ships again.
- **Settings window in the look of Create's train schedule** (Mods > Config, or a key of your choice), in English and German: a live preview shows the ship at every distance, and the two distances can be dragged with the mouse.

## Needs

- Minecraft 1.21.1, NeoForge, **Create Aeronautics: Automated Logistics** 0.5.1 or newer (0.5.1 to 0.7.0 tested), Create, Sable.
- Install on the **server**. Install on clients too to see the distant ships (clients without the mod can join and simply do not see them).
- Without Automated Logistics (or with an unknown version) the mod switches itself off with a clear message in the log.

## Config

**Server:** `enabled`, `materializeDistance` (128), `unloadHysteresis` (32), `restoreLookaheadTicks` (20), `retryBlockedSeconds` (300), `excludedRoutes`, `moveAttachedShips`, `resumeAfterRestart`, `ghostEnabled`, `ghostDistance` (512), `updateIntervalTicks` (10), `maxGhostsPerPlayer` (64), `shapeResolution` (40), `driveActiveFrequency` (off by default).

**Client:** `ghostRendering`, `ghostLook` (SILHOUETTE, COLORED, BOX), `ghostColor`, `faceShading`, `maxVisibleGhosts`.

## Tested and not tested

Tested automatically with Automated Logistics 0.5.1 to 0.7.0: a real small ship with a second body on a swivel bearing flies a route on a dedicated server, is unloaded, comes back in the middle of the route, flies on, gives its chunk hold back and is unloaded again, also at 120 m/s and with a server restart in the middle of the trip. Also tested: the distant shapes on a real client, frame rate and server time (large ships: the distant view is cheaper). **Not yet tested:** long trains with many cars, onboard redstone, shader packs. Please report problems on the issue tracker.

License: MIT. Source: https://github.com/Blaublue1303/create_aero_ghost_transit

> **Made with AI.** The code and texts of this mod were largely written by Claude (Anthropic) and reviewed and published by Blaublue1303. The logo is drawn by a script, the screenshot is a real in-game test image.

# Create: Aero Ghost Transit

A server-side helper for **Create Aeronautics: Automated Logistics**. Long automated airship routes (for example a maglev) normally fly "unloaded": the ship does not exist while nobody is near, and a player standing at the track sees nothing. This mod fixes that, and it keeps the cost low far away.

## What it does

- **Under 128 blocks** (configurable): the real ship is brought back in the middle of its route, using Automated Logistics' own restore, and flies on normally. When nobody is near any more it is put away again.
- **128 to 512 blocks:** only the server moves the ship's position. Players see a **simple black box** of the ship's size, moving smoothly. Nothing heavy is loaded or rendered.
- **Over 512 blocks:** nothing is sent and nothing is drawn.
- The box is drawn **ahead along the ship's speed**, so fast ships (120 m/s tested) are not drawn behind, and an extra update is sent when the ship turns or stops.
- Optional: a Create Redstone Link frequency signal while Automated Logistics flies a loaded ship.
- `/aeroghost status` (operators) shows every route, its state and the nearest player.

## Needs

- Minecraft 1.21.1, NeoForge, **Create Aeronautics: Automated Logistics** 0.5.2 or newer (0.6.2 and 0.7.0 tested, 0.5.2 and 0.6.1 start-checked), Create, Sable.
- Install on the **server**. Install on clients too to see the black box (clients without the mod can join and simply see no box).
- Without Automated Logistics (or with an unknown version) the mod switches itself off with a clear message in the log.

## Config (server)

`enabled`, `materializeDistance` (128), `unloadHysteresis` (32), `ghostEnabled`, `ghostDistance` (512), `updateIntervalTicks` (10), `driveActiveFrequency` (off by default).

## Tested and not tested

Tested automatically: server start with Automated Logistics 0.5.2, 0.6.1, 0.6.2 and 0.7.0 and without it, the black box on a real client, and frame rate and server time with a real ship against the box (large ships: the box is cheaper). **Not yet tested on a real built route:** restoring mid-route, releasing the chunk hold, restart during a trip, coupled cars, onboard redstone. Please report problems on the issue tracker.

License: MIT. Source: https://github.com/Blaublue1303/create_aero_ghost_transit

# Kontext – Create: Aero Ghost Transit

Stand 2026-12-17, Version 0.1.0. NeoForge-Mod (Minecraft 1.21.1) als Ergänzung zu **Create Aeronautics: Automated Logistics** (AAL, SprocketGames, MIT). Für Daniels Magnetschwebebahn (ein AAL-„Airship“) auf seinem Dedicated Server. Mod-ID `aeroghosttransit`, Paket `io.github.blaublue1303.aeroghosttransit`, MIT.

## Nutzer
GitHub `Blaublue1303`, schreibt Deutsch (oft Spracheingabe). Antworten auf Deutsch. JARs immer als ZIP schicken. Versionen nie raten, Namen im AAL-Quellcode belegen.

## AAL-Anbindung (alle Namen geprüft in 0.6.2 = Commit 6edb740 und 0.7.0)
- `VehicleRoutePlaybackService` (Instanz `AutomatedLogisticsServices.PLAYBACK`), Feld `activePlaybacks` (Map<RouteId, ActivePlayback>).
- Private innere Klasse `ActivePlayback`: Invoker in `mixin/ActivePlaybackAccessor` (route, controller(), guidancePosition/Rotation, restoreCatchPosition/Rotation, isRestoring, isUnloadedTransit, isWaiting, requiresStationContext, requiresDockLock, isDockQueueHeld, isPaused, awaitingMaterialization(boolean), targetIndex).
- `mixin/PlaybackServiceMixin`: HEAD von `tickUnloadedTransit` → `TransitController.beforeUnloadedTick`. Bei Erfolg wird AALs Tick übersprungen, sonst würde er den gerade begonnenen Restore-Catch abbrechen (`cancelRestoreCatch` im Transit-Zweig).
- `tryMaterializeUnloadedShip` wird per Reflection aufgerufen (Rückgabetyp ist ein privates Enum). Der genaue Ergebnistyp (AMBIGUOUS/CORRUPT) kommt über `@ModifyVariable` (STORE) auf die lokale `result`. Ein `@WrapOperation` von MixinExtras wurde erst nach `postApply` angewendet und war dort nicht nachweisbar, daher die einfache Mixin-Variante.
- AALs Cooldown in `canAttemptUnloadedMaterialize` zählt **Aufrufe**, nicht Ticks: Solange ein Spieler nah ist, wird jeden Tick aufgerufen (ergibt AALs 20-Tick-Takt). Danach `awaitingMaterialization(false)`, damit der gespeicherte Zustand nicht hängen bleibt.
- Sable-Lease: nach Erfolg ruft AAL `SableSubLevelForceLoadService.holdForDockStop`. `TransitController.handleLeaseRelease` ruft `releaseDockStop`, sobald der Catch fertig ist (nicht bei Dock-Stopps, Timeout 1200 Ticks, Catch verloren 200 Ticks). Leases sind nicht persistent, ein Neustart hinterlässt nichts.
- Redstone-Link-Abfahrt: AAL prüft `REDSTONE_LINK` über `Create.REDSTONE_LINK_NETWORK_HANDLER.hasAnyLoadedPower` (global), funktioniert also auch mit ungeladener Bahn. Nichts zu bauen.
- `AalCompat` prüft beim Start Version (≥0.6.2) und alle Namen; sonst aus mit Fehlermeldung. `AalMixinPlugin` wendet Mixins nur an, wenn AAL da ist, und prüft in `postApply`, ob der Hook im Bytecode steckt.

## Weitere Teile
- `aal/GhostBroadcaster` + `net/GhostPayload`/`GhostRemovePayload` (optionaler Kanal, Version "1"), `client/GhostRenderer` (RenderType.debugQuads, AFTER_TRANSLUCENT_BLOCKS, beide Wicklungen), `client/GhostClientState` (Interpolation, 40 Ticks Timeout), `client/SableClientView` (versteckt Quader, wenn Client das Sub-Level kennt).
- `aal/ShipSizes` (SavedData `aeroghosttransit_ship_sizes`): Box um den Controller im Schiffsrahmen, aus Plot-Bounds (Fallback: Welt-Bounds zurücktransformiert). Standard 5×5×20.
- `aal/DriveSignal`: virtueller Create-Link-Sender am Controller-Block (Plot-Koordinaten), solange AAL eine geladene Bahn steuert.
- `logic/*`: reine Logik mit JUnit-Tests.

## Build / CI
Lokal geht der Build in der Cloud nicht (Maven Central 429). GitHub Actions (`.github/workflows/build.yml`): build + JUnit (AAL 0.6.2), Kompilieren gegen 0.7.0, Server-Selbsttest (`runSelfTest`, Matrix AAL 0.6.2 / 0.7.0 / ohne AAL), Client-Test mit xvfb (`runClientTest`, Quader zeichnen, Pixelprüfung). Jars und Screenshots stehen base64 zwischen `BEGIN-FILE`/`END-FILE` im Log.

## Nicht getestet (braucht echtes Spiel)
Echte Strecke mit gebauter Bahn: Zurückholen unterwegs, Lease-Freigabe, Neustart während der Fahrt, mehrere gekoppelte Wagen, Redstone an Bord, MSPT. Siehe `docs/TESTPLAN.md`.

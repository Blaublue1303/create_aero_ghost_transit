# Kontext – Create: Aero Ghost Transit

Stand 2026-12-30, Version 0.4.1. NeoForge-Mod (Minecraft 1.21.1) als Ergänzung zu **Create Aeronautics: Automated Logistics** (AAL, SprocketGames, MIT). Für Daniels Magnetschwebebahn (ein AAL-„Airship“) auf seinem Dedicated Server. Mod-ID `aeroghosttransit`, Paket `io.github.blaublue1303.aeroghosttransit`, MIT.

## Nutzer
GitHub `Blaublue1303`, schreibt Deutsch (oft Spracheingabe). Antworten auf Deutsch. JARs immer als ZIP schicken. Versionen nie raten, Namen im AAL-Quellcode belegen. Versionsnummern: kleine Updates (z. B. nur ein neues Menü) erhöhen um 0.0.1.

## AAL-Anbindung (alle Namen geprüft in den Jars 0.5.0 bis 0.7.0)
- `VehicleRoutePlaybackService` (Instanz `AutomatedLogisticsServices.PLAYBACK`), Feld `activePlaybacks` (Map<RouteId, ActivePlayback>).
- Private innere Klasse `ActivePlayback`: Zugriff nur per Reflection in `aal/Playback` (seit 0.3.0, vorher Accessor-Mixins). `awaitingMaterialization` gibt es erst ab AAL 0.6.2, `Route.transportMode` erst ab 0.6.0, beide sind optional. AAL 0.5.0 selbst startet auf keinem Dedicated Server (lädt `SystemToast`), daher ab 0.5.1.
- `stopPlayback` in AAL gibt den Dock-Lease nicht frei, das macht `TransitController.releaseLease`, wenn eine Route verschwindet.
- `mixin/PlaybackServiceMixin`: HEAD von `tickUnloadedTransit` → `TransitController.beforeUnloadedTick`. Bei Erfolg wird AALs Tick übersprungen, sonst würde er den gerade begonnenen Restore-Catch abbrechen (`cancelRestoreCatch` im Transit-Zweig).
- `tryMaterializeUnloadedShip` wird per Reflection aufgerufen (Rückgabetyp ist ein privates Enum). Der genaue Ergebnistyp (AMBIGUOUS/CORRUPT) kommt über `@ModifyVariable` (STORE) auf die lokale `result`. Ein `@WrapOperation` von MixinExtras wurde erst nach `postApply` angewendet und war dort nicht nachweisbar, daher die einfache Mixin-Variante.
- AALs Cooldown in `canAttemptUnloadedMaterialize` zählt **Aufrufe**, nicht Ticks: Solange ein Spieler nah ist, wird jeden Tick aufgerufen (ergibt AALs 20-Tick-Takt). Danach `awaitingMaterialization(false)`, damit der gespeicherte Zustand nicht hängen bleibt.
- Sable-Lease: nach Erfolg ruft AAL `SableSubLevelForceLoadService.holdForDockStop`. `TransitController.handleLeaseRelease` ruft `releaseDockStop`, sobald der Catch fertig ist (nicht bei Dock-Stopps, Timeout 1200 Ticks, Catch verloren 200 Ticks). Leases sind nicht persistent, ein Neustart hinterlässt nichts.
- **Angehängte Körper (0.4.0):** AALs `SableSubLevelVehicleController.relocate` teleportiert nur das Sub-Level mit dem Transponder. `VehicleRelocateMixin` → `AttachedShips` bewegt `SubLevelHelper.getConnectedChain` (plus alles, was Sable beim Zurückholen mitgeladen hat) starr mit, ohne Schiffe mit eigener Route. Lage im Schiffsrahmen als `ShipPart` in `ShipShapes`, Paket `GhostPartsPayload`.
- **Neustart (0.4.0):** AAL hält Routen in `pendingRuntimePlaybacks`, bis der Chunk des nächsten Routenpunkts geladen ist. `RestartResume` lädt ihn mit einem Ticket, das nach 100 Ticks verfällt.
- **Wartezeiten (0.4.0):** `MaterializationLifecycleMixin` überspringt AALs 20 Ticks nur, wenn das Schiff schon länger als 20 Ticks entladen ist (Klasse erst ab AAL 0.6.0). `Playback.clearCooldown` höchstens alle 20 Ticks.
- Redstone-Link-Abfahrt: AAL prüft `REDSTONE_LINK` über `Create.REDSTONE_LINK_NETWORK_HANDLER.hasAnyLoadedPower` (global), funktioniert also auch mit ungeladener Bahn. Nichts zu bauen.
- `AalCompat` prüft beim Start Version (≥0.5.1) und alle Namen; sonst aus mit Fehlermeldung. `AalMixinPlugin` wendet Mixins nur an, wenn AAL da ist, und prüft in `postApply`, ob der Hook im Bytecode steckt.

## Weitere Teile
- Schiffsformen: `aal/ShapeScanner` (6 Sektionen pro Tick) → `logic/ShapeGrid` (Raster, Kompression, Greedy-Mesh, Innenräume weg) → `aal/ShipShapes` (SavedData) → `net/GhostShapePayload` (einmal pro Spieler und Schiff) → `client/GhostShapes` (VBO). Daniel wollte ursprünglich einen schwarzen Quader, daher ist die dunkle Silhouette Standard.
- `aal/RouteSelfTest`: echtes Schiff mit Transponder auf echter Route im CI-Server (zwei geladene Bereiche, gedachter Spieler). `mixin/SelfTestScheduleMixin` nur im Test aktiv, weil AAL Routen ohne Fahrplan pausiert (`holdUnscheduledPlaybacks`).
- `aal/GhostBroadcaster` + `net/GhostPayload`/`GhostRemovePayload` (optionaler Kanal, Version "1"), `client/GhostRenderer` (RenderType.debugQuads, AFTER_TRANSLUCENT_BLOCKS, beide Wicklungen), `client/GhostClientState` (Interpolation, 40 Ticks Timeout), `client/SableClientView` (versteckt Quader, wenn Client das Sub-Level kennt).
- `aal/ShipSizes` (SavedData `aeroghosttransit_ship_sizes`): Box um den Controller im Schiffsrahmen, aus Plot-Bounds (Fallback: Welt-Bounds zurücktransformiert). Standard 5×5×20.
- `aal/DriveSignal`: virtueller Create-Link-Sender am Controller-Block (Plot-Koordinaten), solange AAL eine geladene Bahn steuert.
- **Einstellungsfenster (0.4.1):** `client/GhostConfigScreen` (Creates Zugfahrplan-Optik, Texturen zur Laufzeit aus Creates Jar) mit `client/ShipPreview` (Schiff aus `ShapeGrid`, eigenes Schiff oder eingebaute Magnetbahn) und `logic/DistanceScale` (logarithmische Entfernungsleiste). Servereinstellungen nur in der eigenen Welt änderbar. Daniel will Oberflächen im Create-Stil, passend und interaktiv.
- `logic/*`: reine Logik mit JUnit-Tests.

## Build / CI
Lokal geht der Build in der Cloud nicht (Maven Central 429). GitHub Actions (`.github/workflows/build.yml`): build + JUnit (AAL 0.6.2), Kompilieren gegen 0.7.0, Server-Selbsttest (`runSelfTest`, Matrix AAL 0.5.1 bis 0.7.0 / ohne AAL), Client-Test mit xvfb (`runClientTest`, Quader zeichnen, Pixelprüfung). Jars und Screenshots stehen base64 zwischen `BEGIN-FILE`/`END-FILE` im Log.

## Nicht getestet (braucht echtes Spiel)
Lange Züge mit vielen Wagen, Redstone an Bord, MSPT, Shader. Neustart, 120 m/s und ein angehängter Körper laufen in der CI (`-Pselftest_mode=fast|prepare|resume`). Siehe `docs/TESTPLAN.md`.

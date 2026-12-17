# Testplan im Spiel (auf einer Kopie der Welt)

Vorher: Mod auf Server und Client, `/aeroghost status` zeigt „active (Automated Logistics …)“.
Für Fehlersuche hilft AALs Debug-Logging; unsere eigenen Meldungen stehen im Log unter „Aero Ghost Transit“.

1. **Niemand in der Nähe:** Bahn 30 Minuten pendeln lassen. `/aeroghost status` zeigt meist `UNLOADED`, „restored 0x“.
2. **Spieler mitten an der Strecke** (weiter als 128 Blöcke von jeder Station): zuerst schwarzer Quader, dann die echte Bahn an derselben Stelle und in derselben Richtung. Status: `CATCHING`, danach `LOADED`, „restored 1x“, kein „lease held“ mehr.
3. **Spieler geht weg** (weiter als Sichtweite): Bahn wird von Sable entladen, Status wieder `UNLOADED`, kein „lease held“.
4. **Server-Neustart während der Fahrt:** danach genau eine Bahn, sie fährt weiter.
5. **Zwei Spieler** an verschiedenen Stellen, einer loggt sich genau beim Wechsel aus.
6. **Mehrere gekoppelte Wagen:** alle Wagen kommen zusammen und an der richtigen Stelle zurück.
7. **Abfahrt per Redstone Link:** einmal mit geladener, einmal mit ungeladener Bahn. Danach prüfen, ob Türen, Lampen und Links an Bord reagieren. Optional `driveActiveFrequency` setzen und prüfen, ob der Antrieb an Bord abschaltet.
8. **spark:** je 60 Sekunden vorher und nachher, MSPT vergleichen (`/spark tps`, `/spark profiler --timeout 60`).

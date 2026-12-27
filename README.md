# Einer zu viel

![Logo](src/main/resources/logo.png)

*Du spielst allein. Zähl noch mal nach.*

Psychologischer Horror für **Minecraft 1.20.1 mit Forge 47**. Kein Monster, das dich jagt, und keine Kreischbilder. Etwas in deiner Welt beobachtet dich und lernt, du zu sein. Es kennt deine Wege, deine Türen und deine Truhen, denn die Mod zeichnet sie wirklich auf. Deshalb verläuft es in jeder Welt anders.

> Am besten wirkt die Mod, wenn du vorher nichts über die Ereignisse liest. Alles bis zum Abschnitt „Ausprobieren“ verrät nichts.

## Installation

1. **Forge 47 für Minecraft 1.20.1** installieren, falls noch nicht vorhanden: <https://files.minecraftforge.net>
2. Unter [Releases](../../releases/latest) die Datei `einerzuviel-….jar` herunterladen.
3. Die Datei in den Ordner `mods` legen. Du findest ihn so:
   - Windows: `Win + R`, dann `%appdata%\.minecraft\mods`
   - macOS: `~/Library/Application Support/minecraft/mods`
   - Linux: `~/.minecraft/mods`
4. Minecraft mit dem Forge-Profil starten und spielen, wie du sonst auch spielst.

Wer mit anderen spielt, braucht die Mod auf dem Server und bei jedem Spieler im Ordner `mods`. Das gilt auch für „Im LAN öffnen“. Weitere Mods braucht sie nicht.

### So geht es los

- In den ersten 15 Minuten passiert nichts. Danach beginnt es leise.
- Schlaf in deinem Bett und benutze deine Türen und Truhen. So lernt die Mod, wo du zu Hause bist.
- Spiel mit Kopfhörern. Die Lautstärke der Umgebung darf nicht auf null stehen.
- Alle vier Phasen dauern zusammen etwa fünf bis acht Spielstunden.

### Versprochen

- Die Mod tötet dich nicht und macht nie Schaden.
- Kein Gegenstand geht verloren, und nichts, was du gebaut hast, wird zerstört.
- Im Kampf, bei wenig Leben, im Fallen und unter Wasser hält sie sich heraus. Monster bleiben immer hörbar.
- Es gibt keine Lichtblitze und kein Flackern.

## Einstellungen

Im Hauptmenü: **Mods → Einer zu viel → Konfigurieren**. Jeder Schalter hat eine Erklärung, wenn du mit der Maus darauf bleibst.

Dieselben Einstellungen stehen auch als Text in zwei Dateien. Das ist der Weg für Server:

| Datei | gilt für |
|---|---|
| `config/einerzuviel-common.toml` | die Welt oder den Server: Häufigkeit, Tempo, Schonfrist, Eingriffe in die Welt, einzelne Ereignisse, Dimensionen |
| `config/einerzuviel-client.toml` | nur dich: Lautstärke, Nebel, Stille, eigener Skin |

Die Spielregel `/gamerule mobGriefing false` verhindert ebenfalls jede Veränderung der Welt.

## Befehle

Kurzform ist überall `/ezv`.

| Befehl | Wirkung |
|---|---|
| `/einerzuviel ich aus` und `ich an` | Sich selbst abmelden oder wieder anmelden. Darf jeder Spieler, wenn der Server es erlaubt. |
| `/einerzuviel pause 60` und `weiter` | 60 Minuten Ruhe, oder die Ruhe beenden |
| `/einerzuviel reset` | Alles vergessen und von vorn beginnen |
| `/einerzuviel zuhause` | Dein Zuhause ist da, wo du gerade stehst |

Außer `ich an` und `ich aus` brauchen alle Befehle Operator-Rechte, im Einzelspieler also erlaubte Cheats. Hinter jeden Befehl kannst du einen Spielernamen setzen.

## Ausprobieren (verrät etwas)

| Befehl | Wirkung |
|---|---|
| `/einerzuviel stufe 1` bis `stufe 4` | Springt in eine Phase |
| `/einerzuviel liste` | Zeigt alle Ereignisse |
| `/einerzuviel ereignis waldrand` | Löst ein Ereignis aus. Passt es an deinem Ort nicht, steht der Grund im Chat. |
| `/einerzuviel status` | Zeigt, was die Regie gerade weiß |
| `/einerzuviel protokoll` | Zeigt, was bisher passiert ist |

Ein guter erster Eindruck: einen Wald suchen, `/einerzuviel stufe 2`, dann `/einerzuviel ereignis waldrand`. Oder nachts mit einer Fackel im Haus und Glas in der Wand: `/einerzuviel stufe 3`, dann `/einerzuviel ereignis fenster`.

## Wenn etwas nicht klappt

- **Es passiert nichts.** `/einerzuviel status` zeigt, wann die nächste Gelegenheit kommt und ob gerade Gefahr, Pause oder Schonfrist ist. Im Kreativmodus läuft die Regie nur, wenn du sie dort einschaltest.
- **Man hört nichts.** In den Audio-Einstellungen von Minecraft den Regler „Umgebung“ prüfen.
- **Das Zuhause ist falsch.** Dort hinstellen, wo es sein soll, und `/einerzuviel zuhause` eingeben.

## Für Entwickler

```
./gradlew build                 baut die Mod nach build/libs
./gradlew runClient             startet Minecraft mit der Mod
./gradlew runGameTestServer     löst jedes Ereignis auf einem Testserver aus und prüft es
./gradlew runSelftestClient     spielt im echten Client und macht Bildschirmfotos
bash tools/zwei-clients.sh      zwei echte Clients spielen zusammen (Linux mit xvfb)
```

Vor `runGameTestServer` einmal `tools/testwelt.properties` nach `run-gametest/server.properties` kopieren. Gebraucht wird Java 17. Gradle lädt den Rest selbst.

Auf GitHub laufen Bau und Tests bei jeder Änderung von allein. Steht in `gradle.properties` eine neue `mod_version`, erscheint danach unter Releases eine neue Datei.

| Ordner | Inhalt |
|---|---|
| `core` | Regie: Anspannung, Auswahl, Tempo, Speichern. `core/logic` kommt ganz ohne Minecraft aus. |
| `presence` | Das Wesen: Zustände, Position, sichtbare Gestalt, Platzsuche im Gelände |
| `memory` | Was es über dich weiß: Spur, Zuhause, aufgezeichnete Runden |
| `event` | Katalog aller Ereignisse und ihre Szenen |
| `client` | Klangsystem, Nebel, Karte, Kompass, Schwarzblende, Darstellung, Einstellungen |
| `src/selftest` | Tests. Sie landen nicht in der fertigen Mod. |

**Ein neues Ereignis hinzufügen:** eine Klasse schreiben, die `Scene` erweitert, und in `Events.java` mit Phase, Gewicht, Sperrzeit und Bedingung eintragen. Name und Hinweis kommen in die beiden Sprachdateien.

Alle eigenen Klänge und das Logo sind berechnet, nicht aufgenommen oder übernommen. Die Programme dazu liegen in `tools`.

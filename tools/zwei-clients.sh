#!/bin/bash
# Mehrspieler-Test: startet zwei echte Clients, die in derselben Welt spielen (Ablauf in TwoClients.java).
# Braucht Linux mit xvfb. Ergebnisse: run-gastgeber/ergebnis.txt und ../gast/run-gast/ergebnis.txt
set -u
export LIBGL_ALWAYS_SOFTWARE=1 ALSOFT_DRIVERS=null
treff=$(mktemp -d)

# Einmal bauen, dann bekommt der zweite Spieler eine eigene Kopie. So kommen sich beide Gradle-Laeufe nicht in die Quere.
./gradlew classes selftestClasses --no-daemon || exit 1
rm -rf ../gast && cp -r . ../gast
mkdir -p run-gastgeber ../gast/run-gast
cp tools/testclient.options run-gastgeber/options.txt
cp tools/testclient.options ../gast/run-gast/options.txt

starte() { # rolle, Nummer des unsichtbaren Bildschirms
  timeout 35m xvfb-run -n "$2" -s "-screen 0 1280x720x24 +extension GLX" \
    ./gradlew runSelftestClient --no-daemon -Prolle="$1" -Ptreff="$treff" > "$1.log" 2>&1
}

starte gastgeber 101 &
# Der zweite wartet, bis der erste alle Dateien heruntergeladen hat.
for _ in $(seq 1 900); do [ -f run-gastgeber/logs/latest.log ] && break; sleep 1; done
(cd ../gast && starte gast 102) &
wait

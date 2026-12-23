# HealthLog

Offline-Android-App zur Tageserfassung für Daniels Health OS. Reine Web-App
in einer Datei, die per [apk-builder](../apk-builder) zur APK wird. Felder,
Exportformat und Datenmodell stehen in [README.md](README.md), Versionen in
[CHANGELOG.md](CHANGELOG.md).

## Build & Test

Kein Bundler, kein Build-Step. Testen über http: Testserver `health-logger`
aus der Workspace-`.claude/launch.json` (Port 8150, `node tools/serve.mjs`),
dann `http://localhost:8150/web/`. `?debug=1` führt den Selbsttest aus
(Konsole und Zeile auf der Startseite, auch per `hlTests()`). Er muss
komplett `OK` zeigen.

APK bauen, **immer über den eigenen Wrapper** (baut die Brücke `HlAndroid`
ein: `android-src/FileBridge.java` + Patch in `MainActivity`):

```powershell
cd "D:\claude code projects\health-logger"
.\build.ps1 -VersionName "1.1" -VersionCode 2 -Release   # signiert -> dist\healthlog-<v>.apk
```

Nur auf dem Gerät prüfbar: native Zwischenablage (`copyText`), Teilen-Menü,
Datei-Backup, Zeit- und Zahleneingabe mit der Android-Tastatur.

### Gerätetest am Pixel (seit 2026-12-23)

Immer mit `..\apk-builder\tools\pixel.mjs`, keine eigenen adb- oder uiautomator-Skripte.

1. Logik am PC prüfen (Selbsttest, Browser).
2. Testversion bauen (`.\build.ps1` ohne `-Release`) und aus `..\apk-builder` testen:
   `node tools\pixel.mjs test out\HealthLog-debug-<Stempel>.apk ..\health-logger\tools\geraetetest.mjs --shots <Ordner>`.
   Nur prüfen, was der PC nicht kann. Sie liegt mit eigenen, leeren Daten neben der echten App und wird danach gelöscht.
3. Echte App: `node tools\pixel.mjs update <release.apk>` (Update, Start, Absturz-Log).

Auch Kurz- und Nachtests laufen so: neue Prüfpunkte als Schritte in `geraetetest.mjs`, nicht als einzelne
adb-Taps mit Screenshots. In der echten App nur prüfen, was deren Daten oder Signatur braucht. Wer einen
Test beauftragt (Koordinator), schreibt das in den Auftrag.

Fehlt `tools/geraetetest.mjs`, beim ersten Gerätetest anlegen (Muster: `..\zirkus\tools\geraetetest.mjs`)
und vorher mit `pixel.mjs pc` ohne Handy proben. Vor jedem Lauf Daniel fragen, App und Umfang nennen;
ein Ja gilt für genau diesen Lauf. Cloud-Sitzungen erreichen das Handy nicht: Ablauf schreiben, Lauf offen melden.
HealthLog-Übergabe, Sicherung und Datenumzug nur an der Release-App prüfen. Details: `..\apk-builder\CLAUDE.md`.

## Konventionen

- Alles in `web/index.html`, kein Framework. Netz nur für Oura (seit 1.6): ausschließlich `OuraClient.java` in Java, nie aus der Web-App; Tokens und Client-Secret bleiben in SharedPreferences "oura", nie im localStorage oder Backup.
- Feldnamen = Feldnamen des Health OS Analyzer. Neue Felder erst mit dem
  Skill `health-os-debrief` abgleichen (Kopie zum Bearbeiten in
  `..\health-os-skills\`), dann in `FLAGS`/`dayJson`/`logText`/`openItems`
  und im Selbsttest ergänzen.
- `openItems()` bildet "Lücken bestimmen" aus dem Skill nach. Ändert sich
  dort die Pflichtliste, hier nachziehen.
- Tippen statt Schreiben: jede häufige Eingabe ist ein Tap. Eingabefelder
  speichern bei `change` ohne Neuzeichnen, damit der Fokus bleibt.
- Kein `confirm()`/`alert()`: Der WebView hat keinen WebChromeClient.
- Seed-Vorlagen greifen nur beim ersten Start; Änderungen für ein
  installiertes Gerät brauchen einen Schritt in `migrate()`.
- Die App empfiehlt nichts und bewertet nichts (das macht der Health-OS-Chat). Ausnahme auf Daniels Wunsch (2026-12-05): die Hebel der Prognose („Was heute Abend noch hilft“) – nur aus seinen eigenen Daten, nur in sinnvoller Richtung. Weitere Ausnahmen (2026-12-12): die Programme „Jünger werden“ (mit Quellen) und die Stellschrauben der Wochenbilanz – nur nach den festen Regeln des Wochencheck-Skills. Seit 2.16 (Daniels Wunsch, 2026-12-16): „Was bringt mir guten Schlaf?“ (Rangliste aus eigenen Daten, als Zusammenhang gekennzeichnet) und die Einordnung von Experimenten nach den Rauschgrenzen des Wochenchecks. Seit 2.17 (Daniels Wunsch, 2026-12-16): „Oura tief“ – Tiefpunkt-Faktoren und Bettzeit-Fenster nur als Zusammenhang aus eigenen Daten, Last-Verhältnis nach Gabbett mit Quelle.

## Aktueller Stand

v1.0 (code 1, 2026-11-14): Tagesansicht mit Protein-Vorlagen, Ja/Nein-Chips
(drei Zustände), Werten, Zeiten, Training, Notiz, Liste der offenen Punkte,
"Für Health-OS kopieren" und "Teilen", Verlauf der letzten 14 Tage,
Einstellungen (Untergrenze, Vorlagen, Backup). Selbsttest 23/23, im Browser
durchgeklickt. Signierte APK `dist/healthlog-1.0.apk`, **auf dem Gerät noch
nicht getestet**. Der Skill-Abschnitt für das HEALTHLOG-Format ist
geschrieben (`..\health-os-skills\health-os-debrief.skill`); aktiv wird er
erst, wenn Daniel ihn in seinem Claude-Konto hochlädt.

v1.1 (code 2, 2026-12-02): Sammelstelle fuer den Health-OS-Tagesbericht
(`HealthOsInbox.java`, ContentProvider `com.daniel.healthlog.inbox`, nur
Apps mit derselben Signatur; `HealthOsBridge.java` ist das Original der
Senderklasse in sieben Apps). Karte „Tagesbericht für Claude“, Format
`HEALTHOS-TAG` (im Debrief-Skill beschrieben). HealthLog zuerst
installieren. Selbsttest 24/24; am Geraet ungetestet.

v1.2 (code 3, 2026-12-03): „Was hilft?“ (`compare`/`compareAll` über `rowsAll`, `HABITS`/`OUTCOMES` mit lag), Experimente (`db.exps`, `expStats`, `expText`, `parseExpProposal`), Archiv der Lieferungen (`metricsFromText`, `archiveInbox`, `db.metrics`). Bewusst nur Zahlen ohne Empfehlung (Konvention oben gilt weiter). EXPERIMENT-BILANZ-Format gekoppelt an beide Skills. Selbsttest 34/34, im Browser mit Testdaten angesehen; am Geraet ungetestet (archiveInbox mit echten Lieferungen).

v1.3 (code 4, 2026-12-03): Sprachassistent-Schnittstelle fuer Fundus 2.6 (`HealthOsInbox` .../cmd und .../status, `FileBridge.takeCommands`/`publishStatus`, Web `applyCmd`, `statusJson`). Befehle wirken erst, wenn HealthLog sichtbar wird; Fundus rechnet ausstehende Befehle selbst dazu. Selbsttest 35/35; am Geraet ungetestet.

v1.4 (code 5, 2026-12-03): Routinen ueber mehrere Apps (`RT_APPS`, `rtSteps`, `rtGo`, `rtCheckReturn`, Bruecke `appsInstalled`/`launchApp` ohne NEW_TASK, damit Zurueck hierher fuehrt). Erledigt-Erkennung ueber Briefkasten-Lieferungen seit Routine-Start; Apps ohne Lieferung fragen nach. Risiko: laeuft eine App schon in eigenem Task, entsteht eine zweite Instanz in HealthLogs Task. Selbsttest 37/37; am Geraet ungetestet.

v1.5 (code 6, 2026-12-03): Sammelstelle der gemeinsamen Sicherung (`BackupHub.java`, Provider-Pfade `backup/<paket>[/done|restored|pending]`, Gegenstueck `apk-builder/templates/webview/.../AppBackup.java.tmpl`). Wirkt erst, wenn die anderen Apps mit dem neuen Template gebaut sind (alle am 2026-12-03 neu gebaut). Selbsttest 38/38; Geraetetest 2026-12-04: Schnappschuesse aller 15 Apps und Einspielen (Klangraum) klappen, Ordner-Sicherung auch.

Geraetetest 1.4 (2026-12-04): Routinen laufen am Pixel (Rueckkehr, automatisches Weiter). Daniel hat den 4-s-Countdown nicht bewusst gesehen, kam aber automatisch weiter; falls stoerend: Countdown groesser/laenger machen. Reihenfolge der Ablaeufe noch nicht beurteilt.

v1.6 (code 7, 2026-12-04): Oura-Abruf am Handy (`OuraClient.java`, Brücke `ouraStatus/ouraSetClient/ouraLogin/ouraLogout/ouraFetch/ouraTake`, Web `ouraDays`, `ouraMerge`, `ouraBand`, `ouraStats`, `ouraText`, `ouraSync`, Test mit `window.HL_FAKE_OURA` = Rohdaten). OURA-Block im Tagesbericht ist an den Debrief-Skill gekoppelt (Abschnitt „Oura aus HealthLog“) – Format nur gemeinsam ändern. Selbsttest 45/45, im Browser mit nachgebauten Daten; am Gerät ungetestet (Anmeldung über localhost:3000, Refresh-Token, Abruf).

v1.6.1–1.6.5 (2026-12-04, Gerätetest-Fixes): Eingaben/Scroll überleben App-Wechsel; Rücksprung aus Chrome über Deep Link `healthlog://oura` (Chrome öffnet nur BROWSABLE-Activities); Fehlergründe sichtbar (Release-Build hat keine Logzeilen!). Entscheidend war 1.6.5: Authorize-URL exakt wie Ouras Beispiele (scope mit `+`) plus PKCE — vorher bekam der Token nur „not authorized access daily scope“. Freigegebene Scopes heißen jetzt `extapi:daily …` und stehen in der Oura-Karte. **Gerätetest 2026-12-04: Anmeldung und Abruf klappen (121 Tage).** Laptop-MCP-Token bleibt dabei gültig. Client-ID/Secret: developer.ouraring.com/applications (altes cloud.ouraring.com-Portal stillgelegt).

v1.7 (code 13, 2026-12-04): Verlauf für Fundus 2.8 (`historyJson`, `publishHistorySoon`, Brücke `publishHistory`, Provider `.../history`, Datei `healthos_history.json` im App-Speicher). Formatänderungen am Verlauf mit Fundus `memApply`/`dayBody` abstimmen. Selbsttest 46/46; am Gerät ungetestet.

v1.8 (code 14, 2026-12-05): Prognose „Morgen früh“ (`FC_TARGETS`, `FC_LEVERS` mit Art g/b/x, `fcFit`/`fcPredict`/`forecast`/`fcBacktest`, `fcHomeCard`, `fcCheck`, `fcReportText`, `fcInsightsCard`; kv `healthlog.forecast.v1`). Uhrzeit im Test über `window.HL_NOW_H`. Achtung: Oura-Werte am Datum D gehören zur Nacht vor D; `lesen_ok` meint den Vorabend und ist deshalb kein Hebel. Selbsttest 53/53 (im Browser mit erfundenen 120 Tagen); am Gerät ungetestet.

v1.9 (code 15, 2026-12-05): Protein per Essensfoto (`FOODS`, `foodMatch`, `parseNanoFoods`, `photoRows`, `photoTemplate`, `photoDialog`; `HlAi.java`, `MealPhoto.java`, Provider `${applicationId}.photo`). Nano schätzt nur Lebensmittel und Mengen, das Protein rechnet die Tabelle. Build braucht jetzt AndroidX + genai-prompt (wie Fundus). Selbsttest 58/58, Dialog im Browser mit nachgespieltem Foto; am Gerät ungetestet (Kamera-Rückgabe, Nano-Qualität bei Essen, Antwortzeit).

Geraetetest 1.9 (2026-12-05): Essensfoto klappt am Pixel „ganz solide, wenn gut erkennbar“.

v2.0 (code 16, 2026-12-05): Studienlabor (`ST_DAYS`, `stPlan` gepaarte Zufallsfolge, `activeStudy`, `stStats` mit Vorzeichen-Permutation exakt bis 14 Paare, `stVerdict`, `stMde`, `stHist`, `stText` Format STUDIE + STUDIE-JSON, `stHomeCard`, `stInsightsCard`, `stDialog`). Studien liegen in `db.exps` mit `study: true` (`activeExp` und die Liste früherer Experimente blenden sie aus). Ein Paar zählt erst, wenn sein zweiter Tag vorbei ist. Das STUDIE-Format kennen die Skills noch nicht (Claude liest es frei); bei Bedarf im Debrief-Skill ergänzen. Selbsttest 65/65, im Browser mit erfundenen Oura-Werten durchgespielt (Start, Tageskarte, fertige Studie +5 ms → „hilft“, p 0.016); am Gerät ungetestet.

Geraetetest 2.0 (2026-12-05): Studienlabor laeuft am Pixel („sollte passen“).

v2.1 (code 17, 2026-12-06): Wochen-Simulator (`simModels`, `simLevers`, `simRun` verkettet `fcFit`-Modelle über 7 Abende, `simWeek`, `simPreset` last/good, `simChart`, `simText` Format WOCHENPLAN-SIMULATION, `simDialog`; kv `healthlog.sim.v1`). Leerer Plan = Abendprognose für die erste Nacht (Test). Selbsttest 70/70, im Browser mit erfundenen 90 Tagen angesehen; am Gerät ungetestet.

v2.2 (code 18, 2026-12-06): Studien mit Automatik (`ST_AUTO`, bisher `bw_res_abend`): Vorlage-Chip im Studien-Dialog setzt Name, Messgröße und `auto` (bleibt nur, wenn der Name unverändert ist). `stAutoLog` (rein) trägt aus den Breathe-Well-Lieferungen der letzten 14 Tage ein (`bwEveningRes`: Zeile „HH:MM Mein Resonanz-Tempo|Coherent … | N min“, ab 17 Uhr, ≥ 5 min; Ja-Tag = gemacht, Nein-Tag = nicht gemacht), markiert in `alog`; Hand-Einträge haben Vorrang, heute bleibt offen, bis eine Sitzung da ist. `historyJson` hängt die laufende Studie an den heutigen Tag (`study: {id, name, start, days, plan, auto}`) – Breathe Well 2.7 liest das. Selbsttest 73/73, Dialog im Browser; am Gerät offen.

v2.3 (code 19, 2026-12-07): **Design 2026** (gemeinsame Grundlage aus Breathe Well 2.9, Akzent Grün `--acc: #57C98A`, `--on-acc`). Nur ein CSS-Block am Ende von <style>, der Tokens und Bausteine überschreibt (Nachtblau mit Lichtschein, Karten ohne Rahmen mit Schatten, Pillen-Chips, Protein-Balken als Verlauf, Modal mit Blur). Aufbau unverändert. Im Browser geprüft.

v2.4 (code 20, 2026-12-09): Morgenblatt liefert in den Tagesbericht (`HOS_APPS` um `com.daniel.morgenblatt` ergänzt; Block MORGENBLATT mit JSON, siehe Debrief-Skill). Sonst unverändert.

v2.5 (code 21, 2026-12-10): Briefkasten-Pfad `query …/oura` (HealthOsInbox, Signatur-Check) ruft `OuraClient.morning` auf: sleep/daily_sleep/daily_readiness der letzten 15 Tage, kompakt je Tag {readiness, schlafscore, schlaf_h, hrv, ruhepuls, temp_abw, bett_start, aufwachen}, 10 min Cache in Prefs `oura_morning`. Abnehmer: Morgenblatt 2.4 (Tagesform). Am Gerät ungetestet.
v2.6 (code 22, 2026-12-12): **Körper-Alter** (`VIEWS.kalter`, Modul vor dem Backup-Abschnitt: `KA_AREAS` mit Normen, `kaCompute(asOf)` Gewichtung 1/sd², `kaStamp` -> `db.metrics[heute].koerperalter`, Einbeinstand `kaEinbeinDialog`, Speicher `healthlog.kalter.v1`). Neu aus Exporten: `nahpunkt_cm` (Sehkraft-Textzeile), `lab_hoer_khz` (Körper-Labor 1.10). Oura: `ouraLoginHeart` (Scope + heart_health), `OuraClient.fetch` holt `HEART`-Endpunkte nur mit Freigabe, Fehler dort brechen nichts ab; `ACT.ourayear` holt ab 1. Januar. Selbsttest 86/86. Am Gerät ungetestet (Freigabe heart_health, Gefäßalter/VO₂max je nach Ring).
v2.7 (code 23, 2026-12-12): **Jünger werden** (`JW`, `jwStats`/`jwWeek`/`jwBase`/`jwNow`/`jwDue`, Programme in `db.kalter.progs`; `jwArea` rechnet mit kurzem Fenster 14/21 Tage über den neuen Parameter `win` der Oura-Bereiche), **Essen** (`FOOD_FIBER`, `photoFett` = Fett-Regel des Debrief-Skills, `fiberDay`, `essenWeek`, `viewEssen`; `ballaststoffe_g` nur wenn jede Mahlzeit `ballast_g` hat; `fett_tag` in FLAGS, nicht Pflicht; Vorlagen-Feld `b`, Einstellung `flohB`), **Woche** (`wkStats`, `wkLine` = KENNZAHLEN-Format des Wochencheck-Skills, `wkPlan`, `wkLevers`, `wkOutliers`, `wkText` WOCHENBILANZ, `viewWoche`; `historyJson` hängt `week` an den Sonntag der letzten 8 Wochen). `metricsFromText` setzt `cardio_4x4` aus dem Gym-Coach. Neue Views werden erst nach `VIEWS = {}` registriert. Skills (debrief, wochencheck) am selben Tag ergänzt. Selbsttest 102/102 (der Tagesbericht-Test bekommt jetzt leere Oura-Daten, sonst schlug er mit echten Oura-Werten im Speicher fehl). Am Gerät ungetestet.
v2.7.1 (code 24, 2026-12-12): `guessFiber` (FIBER_HINTS aus den Anhaltswerten des Debrief-Skills, sonst foodMatch je Teil mit gelesener Grammzahl), `mealFiber` in `fiberDay`; Vorlagen einmalig vorbelegt (`t.b`, `t.bNo` wenn Daniel das Feld leert). Selbsttest 103/103.
v2.8 (code 25, 2026-12-12): **Bildschirmzeit** (`ScreenTime.java` über Brücke `screenGranted/screenSettings/screenTime`, Manifest `PACKAGE_USAGE_STATS` mit `tools:ignore`; Web `scSync`/`scMerge`/`scText`/`scHomeCard`/`scInsightsCard`/`scSettingsCard`, Test über `window.HL_FAKE_SCREEN`). `rowsAll` mischt `db.screen` ein (5. Parameter). BILDSCHIRM-Block an den Debrief-Skill gekoppelt. Selbsttest 106/106. Am Gerät ungetestet (Freigabe, Ereignis-Aufbewahrung, Sommerzeit).
v2.9 (code 26, 2026-12-12): Knöpfe `sofa_eingenickt`, `krampf_nacht`, `krampf_belastung` (FLAGS, nicht Pflicht); HABITS `sofa_eingenickt`, `stress_hoch`; OUTCOME `krampf_nacht_pct` (in `dayRow`: 0/100 nur an Tagen mit Eintrag, weil der Knopf nur bei Krampf gedrückt wird). Selbsttest 108/108. Am Gerät ungetestet.
v2.10 (code 27, 2026-12-13): `alkohol_getraenke`, `wasser_l`, `training_ende` (dayJson/logText/VALUE_KEYS, ACT `alkn`/`wasser`), HABITS `training_spaet`/`alkohol_viel`/`wasser_ok`; Schlafplan-Karte in der Woche (`spWeek`, `spText`, Zielzeiten fest im Code nach Schlafplan 26.09.2026; Oura am Datum D = Nacht vor D). Selbsttest 111/111. Am Gerät ungetestet.

v2.11 (code 28, 2026-12-13): **Jetzt zählt** (`jzCtx`, `jzMeta`, `JZ_CAT`, `jzMicro`, `jzHomeCard`, ACT `jzmin/jzen/jzort/jzok/jzweg/jzgo`, Speicher `healthlog.jetzt.v1`). Rangfolge der Hebel wie im Wochencheck-Skill (Schlaf > Ballaststoffe/ApoB > 4x4 > Kraft > Lesen); Zahlen in den Begründungen aus Befund 11.09. und Belastungs-EKG 15.09. Selbsttest 115/115. Am Gerät ungetestet.

v2.12 (code 29, 2026-12-13): **Oura-Hintergrundabruf** (`android-src/OuraBg.java`, Receiver + BOOT_COMPLETED/MY_PACKAGE_REPLACED im Manifest aus build.ps1, Bridge `ouraBgTake`, Web `ouraBgTake()` vor `ouraSync`). Weckzeiten 06:30/08:30/10:30, ungenau (Doze kann verschieben). Am Gerät ungetestet.

v2.13 (code 31, 2026-12-13): **Deine Apps** (`AP_LIST`, `apMerge`, `apSync`, `apRows`, `VIEWS.apps`, `apWeekLine`; native `ScreenTime.apps` + Bridge `appUsage`, nur com.daniel.*). Daniel hat der Ausweitung der Nutzungsdaten auf seine eigenen Apps zugestimmt (2026-12-13); fremde Apps bleiben tabu. Selbsttest 117/117.

v2.13.1 (code 32, 2026-12-13): Sprachbefehle nehmen Tag/Uhrzeit aus `at` des Briefkastens (`applyCmd`), Backup mit `screen`/`apps`/`sim`, Speicherwarnung je Bereich (`saveFail`, `storeRaw`). Selbsttest 120/120. Am Gerät ungetestet.

v2.14 (code 33, 2026-12-13): `OuraClient.morning` antwortet aus dem Speicher und frischt im Hintergrund auf (`morningFetch`, auch aus `OuraBg`); `fetch` meldet `gaps`, Web `ouraGaps` (Hinweis, Nachholen nach 15 min bei 429/5xx); Diagnose-Seite `VIEWS.diag` (`diagRows`/`diagCtx`/`diagText`, Format HEALTHLOG-DIAGNOSE). APKs als GitHub-Release, `dist/` in .gitignore. Selbsttest 123/123. Am Gerät ungetestet.

v2.15 (code 34, 2026-12-13): Ideen aus Vergleichs-Apps: Raster „Alles auf einen Blick“ (`corrGrid`), Ansicht Jahr (`jahrCells`), Basis-Abweichung auf der Oura-Karte (`baseDev`, 30 Nächte), Laborwerte (`VIEWS.labor`, `healthlog.labor.v1`, Format LABORWERTE, im Backup), CSV-Export (`csvText`, Bridge `saveFileAs`), Abend-Erinnerung (`Reminder.java`, `remindPayload`), Health Connect lesen (`HealthData.java`, Framework-API ab Android 14, `hcSync`/`hcFill`, `healthlog.hc.v1`). Selbsttest 132/132, im Browser mit erfundenen 300 Tagen und nachgebauter Brücke angesehen. Am Gerät offen: Benachrichtigung, HC-Freigabe-Dialog.

v2.16 (code 35, 2026-12-16): Experimente mit Einordnung (`expJudge`, `EXP_NOISE` = Rauschgrenzen des Wochencheck-Skills, Welch-t ≥ 2, `freshExp` Ergebnis-Karte, `EXP_TPL`), „Was bringt mir guten Schlaf?“ (`sbRank`/`sbCard`, mind. 10 Abende je Seite), Wochencheck mit MUSTER (`wkMuster`), Fitness-Soll 2× 4x4, Handy-Regel, Supps/Alkohol/Wasser. Fix: `dayRow` setzt `cardio_4x4` bei Training „4x4“. `hlTests` stellt db und localStorage in `finally` wieder her (`hlTestsRun`). EXPERIMENT-BILANZ hat jetzt `einordnung`, WOCHENBILANZ die Blöcke ERNÄHRUNG & MEHR und MUSTER – Skills lesen das frei, bei Bedarf dort ergänzen. Selbsttest 141/141, im Browser mit erfundenen 120 Tagen angesehen. Am Gerät ungetestet.
v2.16.1 (code 36, 2026-12-16): `sbRank` markiert `mixed` (deutlich in beide Richtungen) als „gemischt“, nicht im Wochen-Muster. Gerätetest 2.16: alles sichtbar; Top 5 füllt sich erst mit mehr HealthLog-Einträgen. Selbsttest 142/142.
v2.17 (code 37, 2026-12-16): **Oura tief** (`VIEWS.tief`, `ouraCurves`/`ktMerge` Speicher `healthlog.ouratief.v1`, `tfNight`, `tfRhythm`, `tfLoadStats`, `tfText` Format OURA-TIEF). `ouraDays` neu: `nadir_h`/`nadir_zeit`/`hrv_anstieg`, `akt_*`, `wo_*` (Endpunkt `workout` in `OuraClient.ENDPOINTS`). Einmaliger 120-Tage-Abruf über `db.oura.tief`. Selbsttest 150/150. Am Gerät ungetestet.
v2.17.1 (code 38, 2026-12-22): Durchsicht ohne neue Funktionen. Endlosschleife weg (`wkText` → `apSync` → `store` → `publishHistorySoon`): Was beim Veröffentlichen oder Zeichnen läuft, darf nur mit `storeRaw` speichern. `mut(fn, date)`: Dialoge geben ihren Tag mit. `welchT(a, b)` gibt es nur einmal (positiv = b höher). `fcExamples`, `apFresh`, `addDays` mit Zwischenspeicher. Offen: `schlaf_unvollstaendig` wird überall ausgewertet, ist in der App aber nicht eintragbar („Nächte ausgeschlossen“ ist immer 0). Selbsttest 157/157. Am Gerät ungetestet.
v2.17.2 (code 39, 2026-12-22): Oura-Hintergrundabruf über Wecker plus Auftrag (`OuraBg.attempt`/`enqueue`, `OuraBgJob`), Versuche in Prefs `oura_bg`, `ouraBgInfo` für die Diagnose. Ursache am Gerät: Hintergrunddaten im Mobilfunk für HealthLog gesperrt (Android-Einstellung), nicht der Wecker. Selbsttest 158/158.
v2.18 (code 40, 2026-12-23): Knopf „Ring saß locker“ (`ACT.ringlocker`, Feld `schlaf_unvollstaendig` am Tag D = Nacht vor D). `db.oura.days` sind Rohwerte: Auswertungen lesen immer über `ouraOk()` bzw. `rowsAll` (`ouraMask`, Tageswerte in `OURA_DAY` bleiben). Selbsttest 163/163. Am Gerät ungetestet.

# Changelog

## 2.18 (code 40) – 2026-12-23

**Knopf „Ring saß locker“** auf der Oura-Karte (Startseite, je Tag; gemeint ist die Nacht vor diesem Tag, auch rückwirkend über die Tagespfeile oder den Verlauf).
- Eine markierte Nacht zählt in keiner Auswertung: Wochenbilanz, „Was hilft?“, Schlaf-Top-5, Experimente, Studien, Prognose, Normalband, Basis-Abweichung, Ausreißer, Schlafplan, Körper-Alter, „Oura tief“, Jahr und CSV. Schritte, Aktivität und Trainings des Tages zählen weiter. Vorher stand „Nächte ausgeschlossen“ immer auf 0, weil niemand das Feld setzen konnte.
- Die Oura-Werte bleiben gespeichert und auf der Karte sichtbar; nochmal tippen nimmt die Markierung zurück (`ouraMask`, `ouraOk`).
- Feld `schlaf_unvollstaendig` im HEALTHLOG- und OURA-Block (das kennt der Debrief-Skill schon); eine Rücknahme geht als `false` raus. Dazu je eine lesbare Zeile.
- Morgenblatt holt seine Werte direkt aus dem Oura-Speicher und kennt die Markierung nicht.
- Selbsttest 163/163, im Browser mit erfundenen Nächten angesehen. Am Gerät ungetestet.

## 2.17.2 (code 39) – 2026-12-22

**Oura im Hintergrund** lief seit dem 14.12. nicht mehr. Am Handy ausgelesen: Der Wecker löst dreimal täglich aus, der Abruf bricht aber nach 0,25 s ohne Netz ab, weil Android für HealthLog die Hintergrunddaten im Mobilfunk sperrt.
- Der Wecker stellt jetzt zusätzlich einen Android-Auftrag (`OuraBgJob.java`, JobScheduler, neue Berechtigung `ACCESS_NETWORK_STATE`). Der wartet auf erlaubtes Netz, bei der Sperre also auf WLAN, und darf bis zu 10 min laufen. Er kommt auch nach Neustart und App-Update.
- Jeder Versuch wird mit Zeit, Weg und Fehlergrund vermerkt (Prefs `oura_bg`, Brücke `ouraBgInfo`) und steht unter „Läuft alles?“, ebenso die Mobilfunk-Sperre.
- Der Wecker wird nach höchstens 20 s quittiert, damit Android die App nicht beendet.
- Selbsttest 158/158.

## 2.17.1 (code 38) – 2026-12-22

Durchsicht des ganzen Projekts, keine neuen Funktionen.
- **Endlosschleife behoben (seit 2.13):** Bei offener App baute HealthLog alle rund 2 s den ganzen Verlauf für Fundus neu, schrieb ihn und fragte Android nach der App-Nutzung, ohne dass jemand tippte. Ursache: `wkText` rief `apSync` auf, dessen Speichern stieß über `store` das nächste Veröffentlichen an. Jetzt speichert `apSave` mit `storeRaw`, und die Nutzungsdaten werden im Hintergrund höchstens stündlich geholt (`apFresh`).
- **Schneller:** Verlauf für Fundus nach jedem Tippen etwa ein Viertel der bisherigen Rechenzeit, „Was hilft?“ etwa ein Drittel (`addDays` mit Zwischenspeicher, `fcExamples` einmal statt je Nacht, `sbRank` und `rowsAll` je Woche nur einmal). Die Ausgaben sind mit erfundenen 360 Tagen unverändert. Abends stößt das Zeichnen der Startseite kein Veröffentlichen mehr an.
- **Mahlzeit über Mitternacht:** Der Mahlzeit- und der Foto-Dialog speichern an dem Tag, an dem sie geöffnet wurden. Vorher konnte ein offen gelassener Dialog am neuen Tag eine falsche Mahlzeit ändern oder löschen.
- **EXPERIMENT-BILANZ:** `t` im JSON hatte seit 2.17 das falsche Vorzeichen (zweite Funktion `welchT` überschrieb die erste). Die Einordnung war richtig, sie nutzt nur den Betrag.
- **Backup einspielen:** Ein Export aus 2.6 ohne Programme legte die Startseite lahm. Die Abend-Erinnerung wird nach dem Einspielen neu gestellt.
- Kleiner: „Ei“ wird beim Essensfoto erkannt; ein abgelehnter Sprachbefehl legt keinen leeren Tag mehr an.
- **Oura (Java):** Ohne Netz heißt es nicht mehr „neu anmelden“. Ein zweiter Anmeldeversuch wird nicht mehr vom ersten abgebrochen, stumme Verbindungen des Browsers blockieren die Anmeldung nicht mehr. Der nächste Hintergrund-Abruf wird vor dem laufenden geplant.
- **Sicherung (Java):** Der alte Stand einer App bleibt erhalten, wenn das Ersetzen scheitert; nach einer gescheiterten Ordner-Sicherung kommt der nächste Versuch nach 1 h statt 20 h. **Health Connect:** Hintergrund-Thread wird nach jedem Abruf beendet.
- Selbsttest 157/157. Die vier geänderten Java-Klassen kompilieren gegen Android 14; am Gerät ungetestet.

## 2.17 (code 37) – 2026-12-16

**Oura tief** (neue Ansicht, Startseite → „Oura tief“, auch über „Oura tief ›“ auf der Oura-Karte). Tiefer als die Oura-App, nur aus Daniels eigenen Daten:
- **Nachtkurven** (`ouraCurves`, `tfNight`, `tfAvgCurve`, `tfCurveSvg`): Puls-Tiefpunkt der letzten Nacht (Uhrzeit, Stunden nach dem Zubettgehen, Anteil der Nacht), HRV zweite gegen erste Nachthälfte, Median der letzten 30 Nächte, Puls- und HRV-Kurve der Nacht gegen die mittlere Kurve. „Was verschiebt deinen Tiefpunkt?“: Abende mit/ohne Alkohol, später Mahlzeit, spätem Training, Stress, Arbeit nach 19 Uhr, Handy nach 23 Uhr, Kaffee ab 14 Uhr (je Seite ≥ 5 Abende, farbig ab 30 min und Welch-t ≥ 2), als Zusammenhang gekennzeichnet. `ouraDays` speichert dazu `nadir_h`, `nadir_zeit`, `hrv_anstieg`; die 30-min-Kurven liegen in `healthlog.ouratief.v1` (150 Tage).
- **Schlafrhythmus** (`tfRhythm`): Werktag gegen Wochenende (Bett, Aufwachen, Schlafmitte, Dauer; 28 Nächte), Social Jetlag, Regelmäßigkeit (Streuung von Bett- und Aufstehzeit, 14 Nächte), Schlafschuld der letzten 14 Nächte mit wählbarem Bedarf (7–8,5 h, Einstellung `schlafBedarf`), Bettzeit-Fenster à 30 min mit Readiness/Schlaf/HRV der Nacht danach (120 Nächte, je ≥ 5 Nächte; bestes Fenster nur ab 3 Punkten Vorsprung hervorgehoben).
- **Trainingslast & Erholung** (`tfLoad`, `tfLoadStats`): Belastung je Tag = mittlere + 2× hohe Aktivitätsminuten (Oura `daily_activity`, neu `akt_mittel_min`/`akt_hoch_min`), Verhältnis 7 zu 28 Tagen mit Einordnung nach Gabbett (2016). HRV-Erholung nach harten Tagen je Art (Kraft, 4x4, Padel aus HealthLog/Gym-Coach, Oura-Training „hard“ ≥ 20 min, ≥ 30 min hohe Aktivität): Abweichung in Nacht 1–3 gegen die 7 Nächte davor, Median der Nächte bis zurück auf ≥ −5 %.
- Oura-Abruf holt jetzt auch `workout` (Java `ENDPOINTS`, Scope war schon freigegeben; je Tag `wo_min`, `wo_hart_min`, `wo_art`). Nach dem Update einmal 120 Tage neu, damit Kurven rückwirkend da sind (`db.oura.tief`); bis das geklappt hat, wartet der automatische Abruf nur 15 statt 120 min.
- „Für Health-OS kopieren“ liefert den Block OURA-TIEF + OURA-TIEF-JSON (Skills kennen ihn noch nicht; Claude liest ihn frei). Der OURA-Block im Tagesbericht bleibt unverändert.
- Selbsttest 150/150, im Browser mit erfundenen 120 Nächten angesehen. Am Gerät ungetestet (echte Kurven, Workout-Endpunkt).

## 2.16.1 (code 36) – 2026-12-16

- „Was bringt mir guten Schlaf?“: Ist eine Gewohnheit bei einem Wert deutlich besser und bei einem anderen deutlich schlechter (am Gerät gesehen: früher ins Bett = +36 min Schlaf, aber +9 min Einschlafen), heißt sie jetzt „gemischt“ statt „deutlich“ und landet nicht im Wochen-Muster (`sbRank` → `mixed`). Selbsttest 142/142.

## 2.16 (code 35) – 2026-12-16

- **Experimente mit Einordnung** (`expJudge`, `EXP_NOISE`, `expSummary`/`expSummaryHtml`, `freshExp`, `EXP_TPL`): Jede Messgröße bekommt „messbar besser“, „messbar schlechter“, „im üblichen Schwanken“ oder „zu wenige Tage“. Verändert heißt: Unterschied über der Rauschgrenze des Wochenchecks (3 Readiness, 4 ms HRV, 20 min Schlaf; übrige Größen eigene vorsichtige Grenzen) und Welch-t ≥ 2, mind. 5 Tage je Seite. Unvollständige Oura-Nächte zählen nicht. Unter 70 % Umsetzung gibt es einen Hinweis. Vorlagen im Start-Dialog (Magnesium abends, Kein Kaffee ab 12 Uhr, Handy ab 22:30 raus, …). Nach dem Ende zeigt die Startseite 7 Tage lang eine Ergebnis-Karte (ausblendbar, Merker `seen`). EXPERIMENT-BILANZ: je Zeile die Einordnung, im JSON `einordnung` und `t`; der alte Hinweis „Oura bitte im Chat ergänzen“ ist weg, weil HealthLog Oura selbst abruft.
- **Was bringt mir guten Schlaf?** („Was hilft?“, `sbRank`, `sbCard`, `SB_HABITS`): Die App sucht selbst, welche Abend-Gewohnheit mit einer besseren Nacht danach einhergeht (HRV, Readiness, Schlafdauer, Einschlafdauer, Effizienz), Top 5 aus 180 Tagen. Gewohnheiten, die schaden, erscheinen als „Ohne: …“. Mind. 10 Abende je Seite, „deutlich“ und „stabil“ (gleiche Richtung in beiden Hälften), Sofa- und unvollständige Nächte raus. `lesen_ok` wird richtig dem Vorabend zugeordnet. Knopf „Als Experiment testen“ füllt den Experiment-Dialog vor.
- **Wochencheck vollständiger** (`viewWoche`, `wkText`): neuer Block MUSTER (Hypothesen) mit den höchstens 3 deutlichen Zusammenhängen aus 90 Tagen (`wkMuster`); Programm „Fitness“ setzt das 4x4-Soll auf 2× (`s.vierN`, `s.fitness`); Handy-Stellschraube nach der Skill-Regel (4 von 7 Abenden lang oder spät UND die Nächte danach in den eigenen Daten deutlich schlechter); Supps, Alkohol (Tage, Getränke), Wasser, Handy abends; Experiment mit bisherigem Effekt. Die KENNZAHLEN-Zeile bleibt unverändert.
- **Fix: 4x4 von Hand zählt.** `dayRow` setzt `cardio_4x4`, wenn das Training „4x4“ ist. Vorher zählten Woche und Fitness-Programm nur 4x4 aus dem Gym-Coach.
- **Selbsttest geschützt**: `hlTests` sichert db und alle `healthlog.*`-Einträge im Speicher und stellt sie in `finally` wieder her, auch wenn ein Test abbricht (Tests laufen jetzt in `hlTestsRun`). Selbsttest 141/141.

## 2.15 (code 34) – 2026-12-13

Ideen aus vergleichbaren Apps (Bearable, Daylio, Visible, Guava, Exist). Alles nur Zahlen, keine Empfehlung.
- **Alles auf einen Blick** („Was hilft?“, `corrGrid`/`corrGridCard`): alle Gewohnheiten gegen alle Messgrößen als farbiges Raster, gleiche Rechnung wie `compare` (Effektstärke, Versatz, mind. 4 Tage je Seite). Grün/rot = bessere/schlechtere Richtung, Tippen wählt die Messgröße für die Liste darunter.
- **Jahr** (`VIEWS.jahr`, `jahrFields`/`jahrCells`/`jahrStats`): ein Feld als Kachel je Tag über 53 Wochen, Färbung nach Fünfteln der eigenen Werte bzw. ja/nein, dazu Monatsmittel. Felder: Messgrößen aus OUTCOMES, Protein, Gewicht, Schritte, Wasser, Ballaststoffe, Handy abends, Me-Time, Schlafscore, Temperatur und alle Gewohnheiten.
- **Abweichung von der eigenen Basis** (Oura-Karte, `baseDev`/`baseDevHtml`): HRV (log), Ruhepuls, Temperatur, Atemfrequenz der Nacht gegen die 30 Nächte davor (mind. 14). Ab 1,5 sd in die auffällige Richtung wird der Wert genannt; zwei oder mehr zugleich werden hervorgehoben. Der OURA-Block im Tagesbericht bleibt unverändert.
- **Laborwerte** (`VIEWS.labor`, `LAB_KEYS`, `labAdd`/`labSeries`/`labText`, Speicher `healthlog.labor.v1`): Befund mit Datum eintragen (14 feste Werte + eigene), Verlauf mit Mini-Kurve, „Verlauf kopieren“ im Format LABORWERTE + LABORWERTE-JSON (Skills kennen es noch nicht; Claude liest es frei). Erststart belegt ApoB 112 und LDL 144 vom 11.09.2026 vor. Im Backup als `labor`.
- **CSV-Export** (Einstellungen → Nur HealthLog, `csvText`): alle Tage, alle Felder aus `rowsAll` plus Textfelder, Semikolon, Dezimalkomma, ja/nein als 1/0, mit BOM für Excel. Native `saveFileAs(name, text, mime)`, damit die Datei .csv bleibt.
- **Abend-Erinnerung** (Einstellungen, `remindPayload`/`remindPush`/`remindCard`, native `Reminder.java`): zur gewählten Uhrzeit (Standard 21:00, ungenauer Alarm wie OuraBg) eine Benachrichtigung „N Punkte offen: …“ aus `openItems`; alles erfasst = keine. Die Web-App legt den Stand bei jeder Änderung ab (`remindState`), Neustart/Update planen neu. Android 13+ fragt einmal nach der Erlaubnis (`POST_NOTIFICATIONS`).
- **Health Connect lesen** (`HealthData.java` über die Android-eigene Schnittstelle ab Android 14, keine Zusatzbibliothek; Web `hcSync`/`hcMerge`/`hcFill`/`hcHomeCard`/`hcSettingsCard`, Speicher `healthlog.hc.v1`, im Backup als `hc`): Schritte (Tagessumme), Gewicht, Körperfett, Training, Ruhepuls, Blutdruck der letzten 14 Tage, höchstens stündlich. Gewicht landet in Tagen ohne Gewicht (nie überschreiben, Merker `gewicht_hc`, nicht im Export). In `rowsAll` als `hc_schritte`, `hc_ruhepuls`, `fett_pct`, `rr_sys`/`rr_dia`, `hc_training_min`. Manifest: Leserechte + activity-alias für VIEW_PERMISSION_USAGE/HEALTH_PERMISSIONS; MainActivity reicht `onRequestPermissionsResult` weiter (`hlPermDone`).
- Titel der Diagnose-Seite stimmt jetzt. Selbsttest 132/132.

## 2.14 (code 33) – 2026-12-13

- **Morgenblatt hängt nicht mehr**: `query …/oura` antwortet sofort aus dem Speicher (`at` zeigt das Alter) und frischt im Hintergrund auf, wenn der Stand älter als 10 Minuten ist (`OuraClient.morning`/`morningFetch`). Nur der allererste Aufruf ohne Speicher wartet. `OuraBg` frischt die Tagesform morgens mit auf; bei einem Fehler bleibt der alte Stand.
- **Oura-Lücken sichtbar**: `OuraClient.fetch` meldet Endpunkte, die nicht (ganz) kamen, als `gaps` (z. B. `daily_stress: HTTP 429`), auch für die Herz-Endpunkte. Web `ouraGaps`: Hinweis auf der Oura-Karte (heute) und in den Einstellungen; bei 429/5xx holt HealthLog nach 15 Minuten nach statt nach 2 Stunden.
- **Diagnose** (Einstellungen → „Läuft alles?“, `VIEWS.diag`, rein `diagRows`/`diagText`): Brücke, Speicher, Oura (Abruf, Freigaben, Hintergrund, Lücken), Bildschirmzeit, Deine Apps, Lieferungen heute, Sicherung, Gemini Nano; „Für Claude kopieren“ als HEALTHLOG-DIAGNOSE ohne Gesundheitswerte.
- README verweist auf die GitHub-Releases; `dist/` ist nicht mehr im Repo.
- Selbsttest 123/123.

## 2.13.1 (code 32) – 2026-12-13

- **Sprachbefehle mit echter Zeit**: Ohne `date`/`zeit` im Befehl nimmt `applyCmd` jetzt Tag und Uhrzeit aus `at` (Zeitpunkt, an dem der Briefkasten den Befehl annahm), nicht mehr den Moment, in dem HealthLog geöffnet wird. Vorher landete „40 g Protein“ von 12:30 bei 19:00, nach Mitternacht sogar am falschen Tag.
- **Backup vollständiger**: Der JSON-Export enthält jetzt auch Bildschirmzeit (`screen`), Deine Apps (`apps`) und den Wochenplan (`sim`); der Import übernimmt sie, ältere Exporte ohne diese Teile lassen den Stand unverändert. Jetzt zählt und Routinenläufe bleiben draußen (nur Tageszustand).
- **Speicherwarnung**: `saveFail` merkt sich je Bereich, ob das letzte Speichern scheiterte (vorher nur ein Merker, der nie zurückging, und die Bildschirmzeit schluckte Fehler still). Die Startseite warnt, solange ein Bereich nicht gespeichert ist.
- Selbsttest 120/120.

## 2.13 (code 31) – 2026-12-13

- **Deine Apps** (Einstellungen → Bildschirmzeit): wann jede eigene App zuletzt benutzt wurde, Tage und Zeit in 30 Tagen, Block „Kandidaten zum Stilllegen“ (≥ 30 Tage nicht geöffnet) und „Stillgelegt, noch installiert“. Native `ScreenTime.apps` liest nur `com.daniel.*` aus der Nutzungsstatistik (gleiche Freigabe wie Bildschirmzeit); HealthLog merkt sich „zuletzt“ selbst (`healthlog.apps.v1`). WOCHENBILANZ: Zeile „APPS: seit 30+ Tagen nicht geöffnet: …“. Mehr Pakete in `<queries>`. Selbsttest 117/117.

## 2.12.1 (code 30) – 2026-12-13

- OuraBg protokolliert Start, Ergebnis und Übernahme (logcat-Tag `OuraBg`), weil der Test am Gerät ohne Spur blieb. Fußzeile zeigte noch „v2.8“.

## 2.12 (code 29) – 2026-12-13

- **Oura im Hintergrund**: `OuraBg.java` (BroadcastReceiver) weckt morgens 06:30, 08:30, 10:30 per `setAndAllowWhileIdle` (ungenau, keine Sonderberechtigung), holt die letzten 8 Tage wie der App-Abruf und legt sie in `files/oura_bg.json`; nach Neustart/Update neu geplant (`RECEIVE_BOOT_COMPLETED`). Die App mischt die Datei beim Start/Zurückkehren ein (`ouraBgTake`), Einstellungen zeigen „im Hintergrund …“. Selbsttest 116/116.

## 2.11 (code 28) – 2026-12-13

- **Jetzt zählt** (Karte oben auf der Startseite, `jzHomeCard`). Meta „Diese Woche“ (`jzMeta`, max. 3, nur wenn offen): Bett bis 23:30 nach späten Abenden (Oura), 4x4 ab Do, Kraft wenn 2/Woche sonst nicht mehr passt, Flohsamen, Kindle ab 19 Uhr; ✓ / ✕ pro Tag, 3× weggewischt rutscht nach unten; Sonntagabend kein Sport mehr. Mikro „Ich habe gerade 5/15/30/60 min“ + platt/normal/fit + Ort (`JZ_CAT`, `jzMicro`): 3 passende Dinge aus allen Apps nach Wirkung, Fälligkeit (Stress, Ellbogen, 4x4/Kraft offen), Tageszeit (nach 20 Uhr nichts Anstrengendes), heute schon gelieferte Apps nach unten, nicht installierte weg. Zustand in `healthlog.jetzt.v1`. Selbsttest 115/115.

## 2.10 (code 27) – 2026-12-13

- **Alkohol-Menge**: bei Alkohol = ja Chips 1–5+ (`alkohol_getraenke`, nur mit `alkohol: true` im Export). **Wasser**: + 0,25 / + 0,5 / − 0,25 l (`wasser_l`). **Trainingsende**: Uhrzeit mit „Jetzt“ (`training_ende`, nicht bei Ruhetag). Alles freiwillig, nie Lücke.
- „Was hilft?“: Gewohnheiten `training_spaet` (Ende ab 20 Uhr), `alkohol_viel` (≥ 3), `wasser_ok` (≥ 2 l).
- **Woche → Schlafplan** (`SP_BETT`, `SP_AUF`, `spWeek`, `spText`): Bettzeit je Abend gegen den Schlafplan vom 26.09. (Mo–Do und So 23:30, Fr/Sa 0:45, +15 min), Aufstehen Sa 9:00 / So 8:00 (+30 min), Montagsnacht gegen Di–Fr; Zeile auch in der WOCHENBILANZ.
- Skills debrief und wochencheck ergänzt. Selbsttest 111/111.

## 2.9 (code 26) – 2026-12-12

- **Krämpfe und Sofa**: drei freiwillige Ja/Nein-Knöpfe `sofa_eingenickt`, `krampf_nacht` (Krampf in der Nacht vor dem Tag, morgens getippt), `krampf_belastung`. Nie Pflicht, ohne Tap zählt der Tag als „nein“.
- „Was hilft?“: neue Gewohnheiten „Auf dem Sofa eingenickt“ und „Stress ≥ 4“ (`stress_hoch`), neue Messgröße „Wadenkrampf in der Nacht danach“ (`krampf_nacht_pct`, lag 1, 0/100 je Tag mit HealthLog-Eintrag).
- Skills debrief und wochencheck kennen die Felder (Wochencheck: kein Magnesium-Rat unter 8 Krampfnächten; Sofa-Nächte nicht als schlechten Schlaf werten). Selbsttest 108/108.

## 2.8 (code 25) – 2026-12-12

- **Bildschirmzeit**: `android-src/ScreenTime.java` liest aus Androids Nutzungsprotokoll nur Bildschirm an/aus (keine App-Namen). Je Tag: Minuten am Abend (21–3 Uhr), davon nach 23 Uhr, letztes Ausschalten, Tag gesamt. Freigabe „Zugriff auf Nutzungsdaten“ erteilt Daniel selbst (Karte in den Einstellungen). Gespeichert in `healthlog.screen.v1`, Abruf beim Öffnen und Zurückkommen (Android hält die Ereignisse nur einige Tage).
- Startseite: Karte „Handy am Abend“ (gestern, zuletzt aus, eigener Schnitt, heute bisher). „Was hilft?“: letzte 7 Abende als Balken, Vergleich der Nacht danach (HRV, Einschlafdauer, Effizienz, Schlafdauer, Readiness) für ≥ 45 min abends und ≥ 15 min nach 23 Uhr; neue Gewohnheiten `handy_abend`, `handy_spaet` (Abend zählt zur Nacht danach), Hebel in der Abendprognose.
- Tagesbericht: Block BILDSCHIRM für den Vorabend (Format im Debrief-Skill). Skills debrief (auch neue Collection `labor` für Laborwerte) und wochencheck ergänzt. Selbsttest 106/106.

## 2.7.1 (code 24) – 2026-12-12

- **Ballaststoffe schätzt HealthLog selbst**: Vorlagen bekommen einmalig einen Wert (Skyr-Bowl 4 g ohne Flohsamen, Brot Pute/Käse 3 g, Proteinriegel 3 g, Shakes/Skyr/Quark/Eier 0 g – Anhaltswerte wie im Debrief-Skill), Mahlzeiten ohne Wert werden aus dem Namen geschätzt (Hinweise plus Lebensmittel-Tabelle, Mengen in g werden gelesen). Unbekanntes bleibt offen. Ein geleertes Vorlagenfeld bleibt leer.
- Selbsttest schreibt kein Test-Programm mehr in den Speicher. 103/103.

## 2.7 (code 23) – 2026-12-12

- **Jünger werden** (Körper-Alter und Startseite): Programme für die Bereiche, die auf Training ansprechen – Gleichgewicht (10 Wochen, 5 Übungstage pro Woche, Stufen von Augen offen bis Kissen mit Kopfdrehen), Fitness (10 Wochen, 2× Norwegian 4x4, erkennt das 4x4 aus dem Gym-Coach) und Gefäße & Herz (12 Wochen, 4 Tage mit ≥ 30 min Ausdauer, Cardio und Padel zählen von selbst). Wochensoll mit Balken, „Heute gemacht“, Einbeinstand-Nachmessen alle 14 Tage (Hinweis auf der Startseite), vorher/nachher als Bereichsalter, Text JUENGER-WERDEN für Claude. Augen und Ohren bewusst ohne Programm.
- **Essen**: Ballaststoffe werden geschätzt (Essensfoto mit Ballaststoff-Tabelle, Vorlagen mit eigenem Wert, Flohsamen-Löffel, „+ Eigene“ mit Feld) und als `ballaststoffe_g` exportiert, wenn jede Mahlzeit des Tages einen Wert hat. Neuer Ja/Nein-Punkt **Fett-Tag** (`fett_tag`, Regel wie im Debrief-Skill; das Foto setzt ihn bei Wurst, Schinken, Pizza oder ab 60 g Käse). Seite „Essen“: die Ernährungs-Kennzahlen des Wochenchecks (Protein, Tage ab Untergrenze, Ballaststoffe, Flohsamen, Fett-Tage, Alkohol, Essfenster, Abstand zur Bettzeit) gegen die Woche davor, dazu „Essen und deine Nächte“ (Vergleich ab 6 Tagen je Seite, unter 10 grau). Kein Gemüse-Feld (laut Wochencheck kein Thema).
- **Woche**: Wochenbilanz Mo–So mit der KENNZAHLEN-Zeile im Format des Wochencheck-Skills, Abgleich mit dem Plan, Ausreißer-Nächte, bis zu drei Stellschrauben nach den festen Regeln des Wochenchecks, „Für den Wochencheck kopieren“ (WOCHENBILANZ). Sonntag und Montag als Karte auf der Startseite; abgeschlossene Wochen gehen an Fundus (ab 2.16 als Karte).
- Startseiten-Navigation in zwei Reihen. Selbsttest 102/102.

## 2.6 (code 22) – 2026-12-12

- **Körper-Alter** (Startseite → „Körper-Alter“): vergleicht Messwerte mit veröffentlichten Altersnormen und zeigt je Bereich ein Alter mit Spanne, dazu ein Gesamtalter (genauere Bereiche zählen mehr), den Verlauf je Monatsende und das Kalenderalter als Strich.
  - Augen: Nahpunkt aus dem Sehkraft-Trainer (Textzeile `SEHKRAFT-NAHPUNKT`, neu als `nahpunkt_cm`), Norm Hofstetter.
  - Ohren: höchster gehörter Ton aus dem Körper-Labor 1.10 (`lab_hoer_khz`), Norm Wang et al. 2021.
  - Gleichgewicht: Einbeinstand mit geschlossenen Augen, Test direkt auf der Seite (3 Pieptöne, Vollbild-Stopp, 3 Versuche, max. 45 s), Norm Springer et al. 2007.
  - Gefäße: Oura-Gefäßalter; Fitness: Oura-VO₂max gegen die HUNT-Mittelwerte. Ohne Gefäßalter ersatzweise HRV gegen Ring-Normen (weite Spanne).
  - Ohne Altersnorm, nur Verlauf (90 Tage): Reaktion, Sprung, Schwanken, BOLT, Luft anhalten, Ruhepuls.
  - Normen für Männer/Frauen und Geburtsjahr einmal eingeben (nur auf dem Handy). Monatsnotiz per Gemini Nano, „Für Claude kopieren“ (`KOERPERALTER`-Text).
  - Ändert sich das Gesamtalter, steht es als `koerperalter` in den Messwerten des Tages (für Fundus „Dein Jahr“).
- **Oura:** „Ganzes Jahr laden“ (alle Nächte seit 1. Januar) und „Herz-Daten freischalten“ (neue Anmeldung mit `heart_health`; dann `daily_cardiovascular_age` → `gefaessalter`, `vO2_max` → `vo2max`, auch im OURA-Block). Ohne Freigabe läuft alles wie bisher.
- Backup enthält das Körper-Alter (`kalter`). Selbsttest 86/86.

## 2.5 (code 21) – 2026-12-10

- **Tagesform für Morgenblatt**: Der Briefkasten beantwortet `…/oura` mit den Oura-Werten der letzten 15 Nächte (Readiness, Schlaf, HRV, Ruhepuls, Temperatur), frisch von Oura geholt und 10 Minuten zwischengespeichert. Nur für Apps mit Daniels Signatur.

## 2.4 (code 20) – 2026-12-09

- Tagesbericht: **Morgenblatt** liefert jetzt mit (Zeile MORGENBLATT: Ausgabe, durchgelesen, Minuten, gelesene Artikel).

## 2.1 (code 17) – 2026-12-06

- **Woche durchspielen** (Abendkarte „Morgen früh“ und „Was hilft?“ → „Wie gut trifft die Prognose?“): die nächsten 7 Abende planen – je Hebel und Abend ✓ machen, ✗ lassen oder leer = wie sonst – und sehen, wohin HRV, Readiness und Schlaf Nacht für Nacht laufen. Zwei Pläne A und B gegen „wie immer“ (gestrichelt), Vorlagen „wie letzte Woche“ und „alles gut“, Wochenschnitt mit Abstand zu „wie immer“. „Für Claude kopieren“ liefert den Block WOCHENPLAN-SIMULATION.
- Rechnung: das Prognose-Modell aus 1.8 Abend für Abend hintereinander, jede Nacht startet bei der vorhergesagten Nacht davor (`simRun`); nur gelernte Hebel erscheinen. Pläne liegen in kv `healthlog.sim.v1` nach Datum, vergangene Tage fallen weg.

## 2.0 (code 16) – 2026-12-05

- **Studienlabor** (unter „Was hilft?“): eine Frage wie „Hilft Magnesium abends meiner HRV?“ als echte kleine Studie. Der Zufall legt je zwei Tage einen Ja- und einen Nein-Tag fest (14, 20 oder 28 Tage); die Startseite zeigt jeden Morgen „Heute: JA“ oder „NEIN“, abhaken mit „wie geplant“ / „nicht geklappt“. Auswertung je Paar: Unterschied, 95-%-Bereich und Zufallstest (Vorzeichen-Permutation), dazu ein Urteil in Worten (hilft / schadet / kaum Wirkung / unklar). Beim Start zeigt die App, ab welchem Unterschied die Studie ihn findet (aus den eigenen Schwankungen). „Für Claude kopieren“ liefert den Block STUDIE mit JSON.

## 1.9 (code 15) – 2026-12-05

- **Protein per Essensfoto:** Protein-Karte → „📷 Foto“ → Kamera oder Galerie. Gemini Nano (auf dem Handy, ML Kit GenAI wie in Fundus) nennt die Lebensmittel mit geschätzter Menge; das Protein rechnet HealthLog selbst aus der eingebauten Tabelle `FOODS` (rund 75 Lebensmittel, g Protein je 100 g). Jede Zeile lässt sich umstellen (Auswahl, −/+), unbekannte Lebensmittel wählst du aus der Tabelle, „+ Lebensmittel von Hand“ geht auch ohne Foto. Erkennt HealthLog eine deiner Vorlagen (z. B. Skyr → Skyr-Bowl), bietet es sie an. Eingetragen wird erst nach „Eintragen“.
- Das Foto wird nicht gespeichert: Die Kamera schreibt über den eigenen Provider `MealPhoto` (ohne Kamera-Berechtigung) in eine Cache-Datei, die nach dem Lesen gelöscht wird; verkleinert auf 1024 px, EXIF-Drehung berücksichtigt.
- Technik: `HlAi.java` (Kopie von Fundus `FundusAi.java`, Rückruf `window.hlAi`), `MealPhoto.java`, Brücke `aiStatus/aiDownload/aiPrompt/photoPick/takePhoto`; Build mit AndroidX, minSdk 26 und `com.google.mlkit:genai-prompt`. Browser-Test mit `window.HL_FAKE_PHOTO` (Base64) und `window.HL_FAKE_NANO` (Antworttext).

## 1.8 (code 14) – 2026-12-05

- **Prognose „Morgen früh“:** ab 18 Uhr sagt HealthLog HRV, Readiness und Schlafdauer der kommenden Nacht voraus, mit Spanne (so weit lag sie in 2 von 3 Nächten). Gelernt nur aus den eigenen Tagen: Abweichung vom eigenen 14-Tage-Schnitt, erklärt durch die letzte Nacht, freie Folgetage (Fr/Sa) und die Hebel des Abends (gedämpfte Regression, `fcFit`). Ein Hebel zählt erst ab 6 Tagen mit und 6 ohne; bis dahin „lernt noch“.
- „Was heute Abend noch hilft“: offene Hebel (Alkohol, Atemübung, Meditation, Bett vor 23:30, späte Mahlzeit, Kaffee ab 14 Uhr, abends arbeiten, Handy draußen, Stress-Übung) mit ihrer Wirkung auf alle drei Werte; nur wenn die Wirkung spürbar ist und in die sinnvolle Richtung zeigt. Training wird nur eingerechnet.
- Morgens: „Prognose von gestern Abend“ gegen die Oura-Werte (✓ in der Spanne). „Was hilft?“: „Wie gut trifft die Prognose?“ – Rückblick auf 30 Nächte, jede nur aus den Tagen davor vorhergesagt, gegen den bloßen 14-Tage-Schnitt.
- Tagesbericht: Block `PROGNOSE` (Abgleich der letzten Nacht, Prognose für morgen). Abend-Prognosen liegen 60 Tage unter `healthlog.forecast.v1` und sind im Backup.

## 1.7 (code 13) – 2026-12-04

- **Verlauf für Fundus** (Gedächtnis über alle Apps): `historyJson` bündelt je Tag den HealthLog-Text, Oura, die flache Zeile aus `rowsAll` (auch aus dem dauerhaften Archiv) und die Lieferungen der anderen Apps der letzten 14 Tage, jeweils ohne JSON-Blöcke. Die Web-App schreibt das nach jeder Änderung (1,5 s verzögert) per `publishHistory` in eine Datei; `HealthOsInbox` liefert sie unter `.../history` (eine Zeile je Tag, `selectionArgs[0]` = erstes Datum), nur an Apps mit Daniels Signatur.

## 1.6.5 (code 12) – 2026-12-04

- Fix-Versuch „Token is not authorized access daily scope“: Authorize-URL jetzt exakt wie in Ouras Beispielen (scope mit „+“ statt %20) plus PKCE (S256, code_verifier beim Tausch).
- Freigegebene Bereiche (scope aus der Token-Antwort) werden gespeichert und in der Oura-Karte angezeigt; bei Scope-Fehlern ein Hinweis, alle Bereiche anzuhaken.

## 1.6.4 (code 11) – 2026-12-04

- Diagnose: „Bitte neu bei Oura anmelden“ nennt Endpunkt, HTTP-Status und Ouras Fehlergrund sowie das Ergebnis des Token-Erneuerns (Release-Build hat keine Logzeilen).

## 1.6.3 (code 10) – 2026-12-04

- „Token-Tausch fehlgeschlagen“ nennt jetzt HTTP-Status und Ouras Fehlercode (error/error_description, z. B. invalid_client), nie Antworttext oder Secret.

## 1.6.2 (code 9) – 2026-12-04

- Fix: Der Link „Zurück zu HealthLog“ nach der Oura-Anmeldung führte in Chrome zum Play Store („Nicht gefunden“), weil Chrome nur Activities mit BROWSABLE öffnet. Jetzt eigener Deep Link healthlog://oura (VIEW/BROWSABLE-Filter an MainActivity, singleTop holt die laufende App nach vorn).

## 1.6.1 (code 8) – 2026-12-04

- Fix: Beim Zurückkommen in die App (z. B. nach dem Kopieren der Oura-Client-Daten) sprang die Seite nach oben und die Felder Client-ID/Secret waren leer. Jetzt bleibt die Position, offene Eingaben werden beim Wechsel gesichert (blur), die Oura-Felder als Entwurf gehalten.
- Oura-Hinweis nennt das neue Entwicklerportal developer.ouraring.com/applications (das alte cloud.ouraring.com-Portal ist stillgelegt).
- OuraClient sendet ausdrücklich einen User-Agent (von Oura verlangt).

## 1.6 (code 7) – 2026-12-04

- **Oura automatisch:** HealthLog holt die Oura-Werte selbst (`android-src/OuraClient.java`, OAuth2 mit Daniels eigener Oura-App, Redirect `http://localhost:3000/callback`, HealthLog lauscht dafür kurz auf 127.0.0.1:3000). Einziger Netzzugriff der App (INTERNET-Berechtigung, nur cloud/api.ouraring.com); Tokens nur in SharedPreferences. Abruf beim Öffnen, höchstens alle 2 h, beim ersten Mal 120 Tage.
- **Kompakte Tageszeile** je Aufwach-Tag (`healthlog.oura.v1`) mit den Feldnamen des Analyzer, geteilte Nächte wie im Skill zusammengerechnet; neu: `bdi`, `nadir_anteil`, `teile`, `stress_hoch_min`.
- **Kennzahlen:** HRV-Normalband (ln-HRV der 60 Nächte davor ± 0,5 SD), 7-Tage-Schnitt, Tage darunter, Einbruch-Nacht (HRV < Band − 2 SD plus Puls +5 oder Temperatur ≥ +0,5), Temperatur zwei Nächte, gehäufte Atemaussetzer, Schlaf werktags (7 Tage), Social Jetlag (28 Tage). Nur Fakten.
- **Oura-Karte** auf der Startseite, **Oura** in den Einstellungen (Client-ID/Secret, Anmelden, Abrufen, Trennen).
- **Tagesbericht:** Block `OURA` mit `OURA-JSON` (inkl. `nachsync` der Schritte der letzten 7 Tage); der Debrief-Skill übernimmt ihn statt selbst abzurufen.
- **Was hilft?** mit Oura-Zielgrößen (HRV, Ruhepuls, Einschlafdauer, Effizienz, Schlafdauer, Readiness) und neuen Gewohnheiten „Letzte Mahlzeit ab 20 Uhr“ und „Ins Bett nach 23:30“. Backup enthält die Oura-Zeilen.
- Grundlage: Profi-Analyse der Oura-Historie (`../health-os-skills/oura-profi-analyse-2026-12-04.md`, nicht im Repo).

## 1.5 (code 6) – 2026-12-03

- **Sicherung aller Apps** (Upgrade 5): Einstellungen → „Sicherung aller Apps“. Jede App mit dem neuen apk-builder-Template schickt einmal am Tag beim Öffnen still ihren Datenstand hierher (`AppBackup.java` im Template → Provider `.../backup/<paket>`, nur Daniels Signatur, jede App nur ihre eigene). Übersicht mit Stand und Größe je App.
- **Einspielen**: merkt die App vor, beendet sie im Hintergrund (KILL_BACKGROUND_PROCESSES) und öffnet sie; sie spielt die Sicherung beim Start vor dem WebView ein. Der alte Stand bleibt als `app_webview.vor-wiederherstellung` liegen.
- **Als Datei**: alles in `apps-sicherung-JJJJ-MM-TT.zip` (je App eine ZIP plus `sicherung.json`), Datei wieder einlesen (neues Handy). **Täglich automatisch** in einen gewählten Ordner, die drei neuesten bleiben.
- `android-src/BackupHub.java`, Brücke `backupList`/`backupRestore`/`backupCancel`/`backupExport`/`backupImport`/`backupFolder`/`backupAuto`, Web `VIEWS.backup`, Test mit `window.HL_FAKE_BK`.

## 1.4 (code 5) – 2026-12-03

- **Routinen** (Upgrade 4): Karte „Routinen“ auf der Startseite mit Morgen- und Abendroutine. HealthLog öffnet die Apps der Reihe nach (im eigenen Task, „Zurück“ auf der Startseite der App führt hierher zurück). Hat die App seit dem Start der Routine an den Tagesbericht geliefert, ist der Schritt erledigt und die nächste startet nach 4 s (Halt möglich); sonst fragt HealthLog „Erledigt?“.
- Schritte: alle eigenen Apps plus „HealthLog: Tag eintragen“ (Leiste unten führt zurück) und „Tagesbericht“ (kopiert ihn und öffnet die Claude-App). Vorschlag Morgen: Körper-Labor, Breathe Well, Routinen-Coach, Lichtblick, Tag eintragen; Abend: Lichtblick, Reha-Coach, Tag eintragen, Tagesbericht, Klangraum. „Ablauf bearbeiten“: Name, Reihenfolge, Schritte. Routinen sind im Backup.
- Brücke `appsInstalled`, `launchApp` (nur com.daniel.* und die Claude-App), `<queries>` im Manifest. Web: `RT_APPS`, `rtSteps`, `rtNext`, `rtGo`, `rtCheckReturn`, `rtBar`; Test mit `window.HL_FAKE_LAUNCH`.

## 1.3 (code 4) – 2026-12-03

- **Sprachbefehle aus Fundus:** Der Briefkasten nimmt unter `content://com.daniel.healthlog.inbox/cmd` Befehle an (Protein, Haken, Stress/Energie/Gewicht/Me-Time/Ellbogen, Training, Arbeitsende/Kaffee), nur von Apps mit Daniels Signatur. HealthLog wendet sie beim Sichtbarwerden an (`applyCommands`/`applyCmd`, Wertebereiche geprüft).
- **Stand freigeben:** `publishStatus` legt nach jedem Speichern den Tagesstand ab (Protein, Haken, Werte, offene Punkte, Vorlagen, Experiment – ohne Notiz); `query …/status` liefert ihn samt ausstehender Befehle und den Lieferungen der letzten 7 Tage.

## 1.2 (code 3) – 2026-12-03

- **Was hilft?** (neue Seite, Knopf unten): vergleicht Tage mit und ohne eine Gewohnheit (Atmung, Alkohol, Training, Reha, Lichtblick, Stress-Übung, Kaffee spät …) bei Energie, Stress, Morgen-HRV und -Puls (Körper-Labor), Lichtblick-Stimmung und Ellbogen. Morgenwerte zählen zum Vortag. Mindestens 4 Tage je Seite; nur Zahlen, keine Empfehlung.
- **Experimente:** starten (Name, 7–28 Tage, optional Vorschlag-Block aus dem Wochencheck einfügen), täglich „Experiment umgesetzt“ abhaken, Karte auf der Startseite, Bilanz gegen die gleich lange Zeit davor als Text `EXPERIMENT-BILANZ` + JSON für den Health-OS-Chat (Oura ergänzt Claude).
- **Archiv:** Zahlen aus den Lieferungen der anderen Apps (JSON-Blöcke, Sorgenkompass aus dem Text) bleiben dauerhaft in `healthlog.metrics.v1` (der Briefkasten hält nur 14 Tage). Backup enthält Archiv und Experimente.
- Skills: Debrief kennt EXPERIMENT-BILANZ, Wochencheck gibt den Startblock aus.

## 1.1 (code 2) – 2026-12-02

- **Tagesbericht für Claude:** HealthLog ist die Sammelstelle. `HealthOsInbox.java` (ContentProvider `com.daniel.healthlog.inbox`, nur Apps mit derselben Signatur, 14 Tage) nimmt die Tagesexporte von Körper-Labor, Gym-Coach, Reha-Coach, Breathe Well, Sehkraft, Lichtblick und Sorgenkompass an. Neue Karte „Tagesbericht für Claude“: wer heute geliefert hat, ein Knopf kopiert alles als `HEALTHOS-TAG`-Text (`reportText`). Der Debrief-Skill verarbeitet jeden Block nach seinen bisherigen Regeln.
- `android-src/HealthOsBridge.java` ist das Original der Senderklasse für die anderen Apps.
- Selbsttest 24/24.

## 1.0 (code 1) – 2026-11-14

Erste Version.

- Tagesansicht: Protein mit Vorlagen und eigenen Mahlzeiten, Ja/Nein-Punkte,
  Gewicht, Stress, Energie, Me-Time, Arbeitsende, Koffein, Training (mit
  Padel-Dauer und -Format), Ellbogen, Notiz.
- Liste der offenen Pflichtpunkte, "Alle offenen auf nein".
- Export als Text mit JSON-Block für den Health-OS-Chat (Zwischenablage oder
  Teilen-Menü).
- Vortage ansehen und nachtragen, Verlauf der letzten 14 Tage.
- Einstellungen: Protein-Untergrenze, Vorlagen, Backup.

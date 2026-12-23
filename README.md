# HealthLog

Offline-Android-App: den Tag für Daniels Health OS mit einem Tap erfassen
(Mahlzeiten mit Protein, Ja/Nein-Punkte, Gewicht, Stress, Me-Time,
Arbeitsende, Training) und als Text an den Health-OS-Chat geben. Dort
übernimmt der Skill `health-os-debrief` die Werte in den Health OS Analyzer.

Die App hat (bis auf den Oura-Abruf seit 1.6) kein Netzwerk und keinen Zugriff auf den Analyzer. Der Weg ist
immer: in der App tippen → "Für Health-OS kopieren" → im Health-OS-Chat
einfügen.

APK: unter [Releases](https://github.com/guushansen-pixel/HealthLog-/releases) (signiert, je Version eine).
`build.ps1 -Release` legt sie lokal in `dist/`; der Ordner ist nicht im Repo.

## Felder

Die Feldnamen sind die des Tagesdokuments im Analyzer (Collection `tage`).

| Bereich | Felder | Pflicht für "Alles erfasst" |
|---|---|---|
| Protein | `mahlzeiten` [{zeit, was, protein_g}], daraus `protein_g`, `fastenende`, `letzte_mahlzeit` | mindestens eine Mahlzeit |
| Ja/Nein | `flohsamen`, `supps_ok`, `meditation_ok`, `reveri_ok`, `atmung_ok`, `lesen_ok`, `alkohol`, `abends_gearbeitet` | ja |
| Ja/Nein optional | `handy_draussen`, `experiment_ok` | nein |
| Messung | `schlaf_unvollstaendig` (Knopf „Ring saß locker“: Nacht vor diesem Tag zählt in keinem Trend) | nein |
| Werte | `gewicht`, `stress_n`, `me_time_min` | ja |
| Werte optional | `energie_n`, `ellbogen_n` | nein |
| Zeiten | `arbeitsende` | Mo–Fr |
| Zeiten optional | `koffein_zuletzt` | nein |
| Training | `training_typ` (Tag A, Tag B, 4x4, Padel, Ruhetag); bei Padel `padel_min`, `padel_format` | ja |
| Text | `notiz` | nein |

Ja/Nein-Punkte haben drei Zustände: offen (nicht im Export), ja, nein.
`lesen_ok` bedeutet "am Vorabend gelesen". Die Pflichtliste entspricht dem
Abschnitt "Lücken bestimmen" im Skill; Oura-Werte und Top-Sätze kennt die
App nicht.

## Exportformat

```
HEALTHLOG 2026-11-13 (Fr)
Protein: 123 g (Untergrenze 135)
Mahlzeiten: 12:15 Skyr-Bowl 83 g; 19:00 Döner 40 g
Ja: Flohsamen, Supps, Gestern Abend gelesen
Nein: Meditation, Reveri, Atmung, Alkohol, Abends gearbeitet
Gewicht 85.9 kg | Stress 3 | Me-Time 120 min
Arbeitsende 18:40
Training: Tag A
Offen: nichts

HEALTHLOG-JSON-START
{"datum":"2026-11-13","mahlzeiten":[…],"protein_g":123,…}
HEALTHLOG-JSON-ENDE
```

Zahlen mit Dezimalpunkt, nur gesetzte Felder. Das Format ist eine
Schnittstelle zum Skill `health-os-debrief` (Abschnitt "Tageserfassung:
HealthLog-App"): nicht ändern, ohne den Skill nachzuziehen.

## Datenmodell (localStorage)

- `healthlog.days.v1`: Objekt Datum → Tag (Felder wie oben, dazu `datum`)
- `healthlog.labor.v1` (seit 2.15): `werte` [{datum, k, v, name?, unit?}], k aus `LAB_KEYS` oder `x:<name>` für eigene Werte
- `healthlog.hc.v1` (seit 2.15): `days` Datum → {schritte, gewicht, fett_pct, ruhepuls, rr_sys, rr_dia, training [{typ, titel, start, ende, min, app}]}, `at`, `gaps`
- `healthlog.ouratief.v1` (seit 2.17): Datum → {s: Kurvenbeginn HH:MM, hr: [30-min-Mittel Puls], hrv: [30-min-Mittel HRV]} der Hauptnacht, 150 Tage; nicht im Backup (holt Oura neu). In `healthlog.oura.v1` je Tag neu: `nadir_h`, `nadir_zeit`, `hrv_anstieg`, `akt_hoch_min`, `akt_mittel_min`, `wo_min`, `wo_hart_min`, `wo_art`; `tief: 1` nach dem einmaligen 120-Tage-Nachholen
- `healthlog.settings.v1`: `ziel` (Protein-Untergrenze), `vorlagen`
  [{was, g}], `lastExport`, `schema`, `schlafBedarf` (seit 2.17, Standard 7,5 h)

Die Protein-Vorlagen im Seed sind eine Kopie aus dem Analyzer
(`einstellungen/protein`, Stand 14.11.2026) und greifen nur beim ersten
Start; danach pflegt Daniel sie in der App.

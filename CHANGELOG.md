# Changelog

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

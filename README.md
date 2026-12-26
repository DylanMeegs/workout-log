# Workout log

Simpele workout app voor op de telefoon. Werkt zonder internet en is te installeren via Chrome.

- `index.html`: de hele app. Trainingen staan in IndexedDB op het toestel, niet in deze repository.
- `koppeling.gs`: script voor Google Apps Script dat een back-up en een CSV-export in je eigen Google Drive zet.
- `android/`: kleine Android-app om de web-app heen, voor de aftellende melding en zachtere muziek. Zie `android/bouw.sh`; het ondertekende bestand is `app/workout-log.apk`.
- `sw.js`: bewaart de app offline. Verander `VERSION` bij elke wijziging, anders krijgt niemand de nieuwe versie.

Lettertypen: Sora en DM Sans (SIL Open Font License).

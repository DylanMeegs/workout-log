/**
 * Koppeling tussen de workout app en je eigen Google Drive.
 * De app stuurt na elke training een back-up en een export (CSV) naar deze mappen.
 * Hij geeft ook het herstel van vandaag door, als het health dashboard dat in Drive heeft gezet.
 * De link die je bij het implementeren krijgt is geheim: wie hem heeft, kan je trainingen lezen.
 */
const APP = 'Workout app';
const EXPORTS = 'Workout log exports';
const VERSIE = 2;

function doGet() {
  return answer({ ok: true });
}

function doPost(e) {
  const lock = LockService.getScriptLock();
  try {
    lock.waitLock(20000);
    const m = JSON.parse(e.postData.contents);
    if (m.action === 'load') {
      return answer({ ok: true, historie: newest('workout-app-historie'), overzetten: newest('workout-app-overzetten'), backup: newest('workout-app-backup') });
    }
    if (m.action === 'stand') {
      return answer({ ok: true, backup: newest('workout-app-backup'), overzetten: newest('workout-app-overzetten') });
    }
    if (m.action === 'save') {
      JSON.parse(m.backup);
      const dir = folder(APP), old = find(dir, 'workout-app-backup.json');
      // Is de nieuwe back-up veel kleiner, bewaar dan eerst de oude.
      if (old && m.backup.length < old.getSize() * 0.8) {
        old.makeCopy('oude-back-up-' + new Date().toISOString().slice(0, 16).replace(':', '') + '.json', dir);
      }
      write(dir, 'workout-app-backup.json', m.backup, 'application/json');
      if (m.csv) write(folder(EXPORTS), 'workoutlog-app.csv', m.csv, 'text/csv');
      return answer({ ok: true });
    }
    if (m.action === 'herstel') {
      return answer({ ok: true, versie: VERSIE, herstel: latest('herstel.json') });
    }
    return answer({ ok: false, error: 'onbekende actie' });
  } catch (err) {
    return answer({ ok: false, error: String(err && err.message || err) });
  } finally {
    lock.releaseLock();
  }
}

function folder(name) {
  const it = DriveApp.getFoldersByName(name);
  while (it.hasNext()) {
    const f = it.next();
    if (!f.isTrashed()) return f;
  }
  return DriveApp.createFolder(name);
}
function find(dir, name) {
  const it = dir.getFilesByName(name);
  while (it.hasNext()) {
    const f = it.next();
    if (!f.isTrashed()) return f;
  }
  return null;
}
function write(dir, name, text, type) {
  const f = find(dir, name);
  if (f) f.setContent(text); else dir.createFile(name, text, type);
}
function newest(prefix) {
  const it = folder(APP).getFiles();
  let best = null;
  while (it.hasNext()) {
    const f = it.next();
    if (!f.isTrashed() && f.getName().indexOf(prefix) === 0 && (!best || f.getLastUpdated() > best.getLastUpdated())) best = f;
  }
  return best ? best.getBlob().getDataAsString('UTF-8') : null;
}
/* Nieuwste bestand met precies deze naam, in welke map dan ook. */
function latest(name) {
  const it = DriveApp.getFilesByName(name);
  let best = null;
  while (it.hasNext()) {
    const f = it.next();
    if (!f.isTrashed() && (!best || f.getLastUpdated() > best.getLastUpdated())) best = f;
  }
  return best ? best.getBlob().getDataAsString('UTF-8') : null;
}
function answer(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}

/* Kies deze functie en klik op Uitvoeren als Google om toestemming moet vragen. */
function toestemming() {
  folder(APP);
}

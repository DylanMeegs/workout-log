// Test de app op een emulator: melding, muziek zachter, stoppen, terugknop, koppeling en offline openen.
import { execFileSync, spawn } from 'node:child_process';
import { writeFileSync, mkdirSync } from 'node:fs';
const OUT = process.argv[2]; mkdirSync(OUT, { recursive: true });
const adb = (...a) => execFileSync('adb', a, { maxBuffer: 1 << 28 }).toString();
const sh = c => adb('shell', c), wait = ms => new Promise(r => setTimeout(r, ms));
const shot = n => writeFileSync(`${OUT}/${n}.png`, execFileSync('adb', ['exec-out', 'screencap', '-p'], { maxBuffer: 1 << 28 }));
let bad = 0; const lines = [];
const say = t => { console.log(t); lines.push(t); };
const ok = (n, v, x = '') => { if (!v) bad++; say(`${v ? 'ok  ' : 'FAIL'} ${n} ${x}`); };
const APP = 'nl.workoutlog.app';
let ws, id = 0; const open = new Map();
async function attach() {
  for (let i = 0; i < 60; i++) {
    try {
      const pid = sh(`pidof ${APP}`).trim();
      adb('forward', 'tcp:9333', `localabstract:webview_devtools_remote_${pid}`);
      const l = await (await fetch('http://127.0.0.1:9333/json')).json(), t = l.find(x => x.type === 'page' && x.url.startsWith('http'));
      if (t) {
        ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise((r, j) => { ws.onopen = r; ws.onerror = j; });
        ws.onmessage = m => { const o = JSON.parse(m.data); open.get(o.id)?.(o); };
        for (let k = 0; k < 40; k++) { if (await js("!!document.querySelector('#nav button')")) return; await wait(500); }
      }
    } catch {}
    await wait(1000);
  }
  throw Error('geen verbinding met de pagina');
}
const js = async e => {
  const n = ++id, p = new Promise(r => open.set(n, r));
  ws.send(JSON.stringify({ id: n, method: 'Runtime.evaluate', params: { expression: e, awaitPromise: true, returnByValue: true, userGesture: true } }));
  const o = await Promise.race([p, wait(15000).then(() => ({ result: { result: { value: 'TIMEOUT' } } }))]); return o.result?.result?.value;
};
const tap = async s => { await js(`document.querySelector(${JSON.stringify(s)}).click()`); await wait(400); };
const fill = async (s, v) => { await js(`{const e=document.querySelector(${JSON.stringify(s)});e.focus();e.value=${JSON.stringify(v)};e.dispatchEvent(new Event('input',{bubbles:true}))}`); await wait(200); };
const note = () => { const t = sh('dumpsys notification --noredact'); return t.split(/NotificationRecord\(/).slice(1).find(x => x.includes(`pkg=${APP}`)) || ''; };
const launch = () => sh(`am start -W -n ${APP}/.MainActivity`);
const front = () => /topResumedActivity.*nl\.workoutlog\.app/.test(sh('dumpsys activity activities'));
const log = () => adb('logcat', '-d', '-v', 'epoch', '-s', 'Rusttimer:*', 'Testmuziek:*', 'AndroidRuntime:E');
const rest = s => tap('#rest [data-a=tPick]').then(() => js(`document.querySelector('#wm').scrollTop=0;document.querySelector('#ws').scrollTop=${s}*44`)).then(() => wait(500)).then(() => tap('[data-a=wOk]'));
const end = () => js("JSON.parse(localStorage['workoutlog.timer']||'{}').end||0");
// Wacht tot iets klopt; sluit intussen vastgelopen onderdelen van de emulator zelf, zoals de launcher.
const until = async f => { for (let i = 0; i < 20; i++) { if (await f()) return true; await wait(400); } return false; };
const back = async () => {
  await js('document.activeElement.blur()'); await wait(700);
  const hung = sh('dumpsys window windows').match(/Application Not Responding: ([\w.]+)/)?.[1]; if (hung && hung !== APP) { sh(`am force-stop ${hung}`); await wait(1500); }
  sh('input keyevent 4'); await wait(1500);
  say('     na terug: ' + (front() ? 'app vooraan' : 'app weg') + ', ' + await js("JSON.stringify([history.length,history.state,document.querySelector('#dlg').open,document.querySelector('#view').innerText.slice(0,30)])") + ' ' + (sh('dumpsys window').match(/mCurrentFocus=.*/) || ''));
};
try {
  adb('logcat', '-c'); sh('settings put global hide_error_dialogs 1');
  say('Android ' + sh('getprop ro.build.version.release').trim());
  if (+sh('getprop ro.build.version.sdk') >= 33) sh(`pm grant ${APP} android.permission.POST_NOTIFICATIONS`);
  sh('am start -W -n test.muziek/.Start'); await wait(2000);
  launch(); await attach(); await wait(1500);
  ok('app opent', await js("!!window.Android&&/Begin met je eerste routine/.test(document.body.innerText)")); shot('1-home');
  await tap('[data-a=newRoutine]'); await fill('#rname', 'Push'); await tap('[data-a=pick]'); await fill('#q', 'Bench Press'); await tap('[data-a=chooseLib]');
  await tap('[data-a=start]'); await rest(20);
  await fill('#s0kg', '60'); await fill('#s0reps', '8'); await wait(1500);
  const e = await end(); ok('timer start na een set', e > Date.now());
  let n = note(); ok('melding telt af', /chronometerCountDown=Boolean \(true\)/i.test(n) && /showChronometer=Boolean \(true\)/i.test(n) && n.includes('Rust'));
  ok('melding noemt volgende set', /Straks: Bench Press, set 2/.test(n));
  sh('cmd statusbar expand-notifications'); await wait(1500); shot('2-melding'); sh('cmd statusbar collapse'); await wait(500);
  const fade0 = sh('dumpsys audio');
  sh('input keyevent 223'); await wait(1000); ok('scherm uit', /mWakefulness=(Asleep|Dozing)/.test(sh('dumpsys power')));
  const dev = () => +sh('date +%s%3N'); const target = await end();
  while (dev() < target + 800) await wait(150);
  const during = sh('dumpsys audio'); await wait(5000); const after = sh('dumpsys audio'), L = log();
  const done = +(L.match(/(\d+\.\d+).*Rusttimer.*: klaar/)?.[1] || 0) * 1000;
  ok('op tijd klaar met scherm uit', done && Math.abs(done - target) < 700, `verschil ${Math.round(done - target)} ms`);
  ok('voorrang voor geluid gekregen', /voorrang voor geluid: ja/.test(L)); ok('muziek terug', /muziek terug/.test(L));
  writeFileSync(`${OUT}/audio.txt`, during); writeFileSync(`${OUT}/log-rust.txt`, adb('logcat', '-d', '-t', '4000'));
  const stack = x => x.slice(x.indexOf('Audio Focus stack'), x.indexOf('Audio Focus stack') + 1500);
  const duck = x => /ducked players piids:\s*(uid:\s*\d+\s*piids:)?\s*\d+/i.test(x.replace(/piids:\s*\n\s*\n/g, 'piids: -\n'));
  ok('muziek stond zachter en speelde door', duck(during) && !duck(after) && !/Testmuziek.*focus -[12]/.test(L), `gedempt: ${duck(during)}, ervoor: ${duck(fade0)}, erna: ${duck(after)}`);
  ok('erna geen voorrang meer', !stack(after).includes('MAY_DUCK'));
  n = note(); ok('melding zegt klaar', n.includes('Rust voorbij'));
  sh('input keyevent 224'); sh('wm dismiss-keyguard'); await wait(1500); sh('cmd statusbar expand-notifications'); await wait(1200); shot('3-klaar'); sh('cmd statusbar collapse');
  launch(); await wait(1000); ok('pagina staat op 0:00', await js("document.querySelector('#rest .time').textContent") === '0:00'); shot('4-app');
  await tap('[data-a=tPlay]'); await wait(700); ok('opnieuw starten', /chronometerCountDown/i.test(note()));
  await tap('[data-a=tReset]'); await wait(1000); ok('terugspoelen haalt melding weg', !note());
  await wait(500); adb('logcat', '-c'); await wait(21000); ok('daarna gaat hij niet meer af', !/: klaar/.test(log()));
  await tap('[data-a=tPlay]'); await wait(800); const e2 = await end();
  sh(`am startservice -n ${APP}/.TimerService -a plus`); await wait(1000); ok('+30 seconden in de melding', Math.abs(await end() - e2 - 30000) < 5);
  sh(`am startservice -n ${APP}/.TimerService -a cancel`); await wait(1000); ok('stoppen in de melding', await end() === 0 && !note());
  await back(); ok('terug: eerst naar home', await until(() => js("!!document.querySelector('.go [data-a=resume]')")) && front());
  await back(); ok('nog eens terug: app weg', await until(() => !front()));
  sh(`am start -W -a android.intent.action.VIEW -d 'workoutlog://koppel?u=https%3A%2F%2Fevil.example%2Fexec'`); await wait(1500); ok('vreemde link geweigerd', !await js("document.querySelector('#dlg').open"));
  sh(`am start -W -a android.intent.action.VIEW -d 'workoutlog://koppel?u=https%3A%2F%2Fscript.google.com%2Fmacros%2Fs%2FAKtest_1-x%2Fexec'`); await wait(1500);
  ok('koppeling vraagt bevestiging', /hierheen halen/.test(await js("document.querySelector('#sheet').innerText"))); shot('5-koppel'); await back(); ok('terug sluit het paneel', await until(async () => !await js("document.querySelector('#dlg').open")) && front());
  await tap('[data-a=settings]'); await js("document.querySelector('[data-k=duck]').scrollIntoView({block:'center'})"); await wait(400); shot('6-instellingen'); ok('keuze voor zachtere muziek', await js("document.querySelector('[data-k=duck]').checked"));
  await wait(1500); adb('reverse', '--remove-all'); sh(`am force-stop ${APP}`); await wait(1000); launch(); await attach(); await wait(1500);
  ok('opent zonder verbinding, training bewaard', await js("!!document.querySelector('[data-a=resume]')")); shot('7-offline');
  sh('cmd uimode night yes'); await wait(2500); shot('8-donker');
  ok('geen crash', !/FATAL EXCEPTION/.test(log()));
} catch (e) { ok('test afgemaakt', false, e.stack); shot('stuk'); }
writeFileSync(`${OUT}/log.txt`, log()); writeFileSync(`${OUT}/uitslag.txt`, lines.join('\n') + '\n');
process.exit(bad ? 1 : 0);

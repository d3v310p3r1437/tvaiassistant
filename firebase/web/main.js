// Phone page served from Firebase Hosting (HTTPS), so the phone's microphone works and the phone can
// reach the TV from any network. Messages go through Realtime Database; database.rules.json decides
// who may read and write what.
import { initializeApp } from 'firebase/app';
import { getAuth, signInAnonymously, onAuthStateChanged } from 'firebase/auth';
import {
  getDatabase, ref, set, get, update, remove, push, onValue, query, limitToLast, serverTimestamp
} from 'firebase/database';
import { parsePairingHash, deviceName, buildClip, MAX_SECONDS } from './core.js';

const STORE = 'tvassistant.relay';
const $ = (id) => document.getElementById(id);
let db = null;
let uid = null;
let tv = null;
let unsubscribers = [];

function setStatus(text) { $('status').textContent = text; }

function show(paired) {
  $('paired').hidden = !paired;
  $('unpaired').hidden = paired;
}

function load() {
  try { return JSON.parse(localStorage.getItem(STORE) || 'null'); } catch { return null; }
}

function save(value) {
  if (value) localStorage.setItem(STORE, JSON.stringify(value));
  else localStorage.removeItem(STORE);
}

async function firebaseConfig() {
  const res = await fetch('/__/firebase/init.json', { cache: 'no-store' });
  if (!res.ok) throw new Error('no config');
  return res.json();
}

function currentUser(auth) {
  return new Promise((resolve) => {
    const stop = onAuthStateChanged(auth, (user) => { stop(); resolve(user); });
  });
}

async function start() {
  const pairing = parsePairingHash(location.hash);
  // The one-time code must not stay in the address bar or the browser history.
  if (location.hash) history.replaceState(null, '', location.pathname);

  let config;
  try {
    config = await firebaseConfig();
  } catch {
    setStatus('Firebase тохиргоо олдсонгүй. README-ийн "Интернэтээр холбох" хэсгийг үзнэ үү.');
    return;
  }
  const saved = load();
  const databaseURL = config.databaseURL || (pairing && pairing.db) || (saved && saved.db);
  if (!databaseURL) {
    setStatus('Realtime Database олдсонгүй. ТВ дээрх QR-ыг дахин уншуулна уу.');
    return;
  }
  const app = initializeApp({ ...config, databaseURL });
  const auth = getAuth(app);
  try {
    const user = (await currentUser(auth)) || (await signInAnonymously(auth)).user;
    uid = user.uid;
  } catch {
    setStatus('Нэвтэрч чадсангүй. Firebase-д Anonymous нэвтрэлт асаалттай эсэхийг шалгана уу.');
    return;
  }
  db = getDatabase(app);

  if (pairing) await pair(pairing, databaseURL);

  const current = load();
  if (!current) {
    show(false);
    setStatus('Холбогдоогүй байна.');
    return;
  }
  connect(current.tv);
}

async function pair(pairing, databaseURL) {
  const memberRef = ref(db, `relay/tvs/${pairing.tv}/members/${uid}`);
  try {
    await set(memberRef, { code: pairing.code, name: deviceName(navigator.userAgent), pairedAt: serverTimestamp() });
    save({ tv: pairing.tv, db: databaseURL });
  } catch {
    // Already paired from this phone? Then the old pairing still works.
    let already = false;
    try { already = (await get(memberRef)).exists(); } catch { /* not a member */ }
    if (already) save({ tv: pairing.tv, db: databaseURL });
    else setStatus('Код хүчингүй эсвэл хугацаа нь дууссан. ТВ дээр "Шинэ код гаргах"-ыг дараад дахин уншуулна уу.');
  }
}

function connect(tvId) {
  tv = tvId;
  unsubscribers.forEach((stop) => stop());
  unsubscribers = [];
  show(true);
  setStatus('ТВ-тэй холбогдож байна...');

  unsubscribers.push(onValue(ref(db, `relay/tvs/${tv}/members/${uid}`), (snap) => {
    if (!snap.exists()) forget('Энэ утас ТВ-ээс салгагдсан байна.');
  }, () => forget('Энэ утас ТВ-ээс салгагдсан байна.')));

  unsubscribers.push(onValue(ref(db, `relay/tvs/${tv}/online`), (snap) => {
    setStatus(snap.val() === true
      ? 'ТВ-тэй холбогдсон'
      : 'ТВ дээр туслах нээлттэй биш байна. Илгээсэн тушаал ТВ дээр туслахыг нээхэд гүйцэтгэгдэнэ (2 минутаас хуучин бол хаягдана).');
  }, () => {}));

  unsubscribers.push(onValue(query(ref(db, `relay/tvs/${tv}/outbox`), limitToLast(30)), (snap) => {
    const log = $('log');
    log.replaceChildren();
    snap.forEach((child) => {
      const item = child.val() || {};
      const li = document.createElement('li');
      li.className = item.fromUser ? 'user' : 'tv';
      li.textContent = String(item.text || ''); // never innerHTML: text comes from the TV and the AI
      log.appendChild(li);
    });
    if (log.lastChild) log.lastChild.scrollIntoView({ block: 'end' });
  }, () => {}));
}

function forget(message) {
  unsubscribers.forEach((stop) => stop());
  unsubscribers = [];
  save(null);
  tv = null;
  show(false);
  setStatus(message);
}

async function send(type, fields) {
  if (!tv) return false;
  const key = push(ref(db, `relay/tvs/${tv}/inbox`)).key;
  try {
    await update(ref(db, `relay/tvs/${tv}`), {
      [`inbox/${key}`]: { from: uid, type, ...fields, createdAt: serverTimestamp() },
      [`rate/${uid}`]: serverTimestamp()
    });
    return true;
  } catch {
    setStatus('Илгээж чадсангүй. Секунд хүлээгээд дахин оролдоно уу.');
    return false;
  }
}

// ---------------------------------------------------------------- microphone

let rec = null;

async function startRecording() {
  if (!navigator.mediaDevices || !window.AudioWorkletNode) {
    setStatus('Энэ хөтөч микрофон бичихийг дэмжихгүй байна.');
    return;
  }
  let stream;
  try {
    stream = await navigator.mediaDevices.getUserMedia({
      audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true, autoGainControl: true }
    });
  } catch {
    setStatus('Микрофоны зөвшөөрөл өгөөгүй байна.');
    return;
  }
  const ctx = new AudioContext();
  await ctx.audioWorklet.addModule('/recorder-worklet.js');
  const source = ctx.createMediaStreamSource(stream);
  const node = new AudioWorkletNode(ctx, 'recorder');
  const chunks = [];
  node.port.onmessage = (e) => chunks.push(e.data);
  source.connect(node);
  node.connect(ctx.destination); // the worklet outputs silence; this keeps it running
  rec = { stream, ctx, chunks, timer: setTimeout(() => stopRecording(), MAX_SECONDS * 1000) };
  $('mic').textContent = 'Ярьж байна... Дуусаад дахин дарна уу';
  $('mic').classList.add('on');
}

async function stopRecording() {
  if (!rec) return;
  const { stream, ctx, chunks, timer } = rec;
  rec = null;
  clearTimeout(timer);
  stream.getTracks().forEach((t) => t.stop());
  const rate = ctx.sampleRate;
  await ctx.close();
  $('mic').textContent = 'Утасны микрофоноор хэлэх';
  $('mic').classList.remove('on');
  const clip = buildClip(chunks, rate);
  if (!clip) {
    setStatus('Яриа сонсогдсонгүй. Дахин оролдоно уу.');
    return;
  }
  if (await send('audio', { audio: clip })) setStatus('Яриаг ТВ рүү илгээлээ.');
}

// ---------------------------------------------------------------- controls

document.querySelectorAll('[data-key]').forEach((button) => {
  button.addEventListener('click', () => send('key', { value: button.dataset.key }));
});

$('mic').addEventListener('click', () => (rec ? stopRecording() : startRecording()));

$('textForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const text = $('text').value.trim();
  if (text && (await send('text', { value: text.slice(0, 500) }))) $('text').value = '';
});

$('linkForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const link = $('link').value.trim();
  if (link && (await send('link', { value: link.slice(0, 500) }))) $('link').value = '';
});

$('forget').addEventListener('click', async () => {
  if (!tv) return;
  try { await remove(ref(db, `relay/tvs/${tv}/members/${uid}`)); } catch { /* already removed */ }
  forget('Энэ утсыг ТВ-ээс салгалаа.');
});

start();

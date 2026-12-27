// Pure helpers for the phone page: no DOM, no Firebase, so they run under `node --test`.

export const TARGET_RATE = 16000;
export const MAX_SECONDS = 20;
// Base64 of a 20 s, 16 kHz, 16-bit mono WAV is about 854 000 characters; the rules allow 900 000.
export const MAX_AUDIO_BASE64 = 900000;

const ID = /^[A-Za-z0-9_-]{22,64}$/;
// Realtime Database hosts: <name>.firebaseio.com or <name>.<region>.firebasedatabase.app
const DB_URL = /^https:\/\/[a-z0-9-]+(\.[a-z0-9-]+)?\.(firebaseio\.com|firebasedatabase\.app)\/?$/;

export function isValidId(value) {
  return typeof value === 'string' && ID.test(value);
}

export function isValidDbUrl(value) {
  return typeof value === 'string' && DB_URL.test(value);
}

/** Reads "#tv=...&c=...&db=..." from the QR link. Returns null unless every part is well formed. */
export function parsePairingHash(hash) {
  const params = new URLSearchParams(String(hash || '').replace(/^#/, ''));
  const tv = params.get('tv');
  const code = params.get('c');
  const db = params.get('db');
  if (!isValidId(tv) || !isValidId(code)) return null;
  if (db !== null && !isValidDbUrl(db)) return null;
  return { tv, code, db: db ? db.replace(/\/$/, '') : null };
}

/** A short, harmless name for this phone, shown on the TV. */
export function deviceName(userAgent) {
  const ua = String(userAgent || '');
  const m = ua.match(/;\s*([^;)]+)\s+Build\//);
  let name = 'Утас';
  if (m) name = m[1].trim();
  else if (/iPhone/.test(ua)) name = 'iPhone';
  else if (/iPad/.test(ua)) name = 'iPad';
  else if (/Android/.test(ua)) name = 'Android утас';
  name = name.replace(/[\u0000-\u001f\u007f]/g, '').slice(0, 40);
  return name || 'Утас';
}

/** Averages input samples down to the target rate (input rate must be at least the target). */
export function downsample(input, inputRate, outputRate = TARGET_RATE) {
  if (inputRate === outputRate) return Float32Array.from(input);
  if (inputRate < outputRate) throw new Error('input rate below target');
  const ratio = inputRate / outputRate;
  const length = Math.floor(input.length / ratio);
  const out = new Float32Array(length);
  for (let i = 0; i < length; i++) {
    const start = Math.floor(i * ratio);
    const end = Math.min(input.length, Math.floor((i + 1) * ratio));
    let sum = 0;
    for (let j = start; j < end; j++) sum += input[j];
    out[i] = end > start ? sum / (end - start) : 0;
  }
  return out;
}

/** 16-bit PCM mono WAV. */
export function encodeWav(samples, sampleRate = TARGET_RATE) {
  const bytes = new Uint8Array(44 + samples.length * 2);
  const view = new DataView(bytes.buffer);
  const ascii = (offset, text) => { for (let i = 0; i < text.length; i++) bytes[offset + i] = text.charCodeAt(i); };
  ascii(0, 'RIFF');
  view.setUint32(4, 36 + samples.length * 2, true);
  ascii(8, 'WAVE');
  ascii(12, 'fmt ');
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true); // PCM
  view.setUint16(22, 1, true); // mono
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  ascii(36, 'data');
  view.setUint32(40, samples.length * 2, true);
  for (let i = 0; i < samples.length; i++) {
    const s = Math.max(-1, Math.min(1, samples[i]));
    view.setInt16(44 + i * 2, s < 0 ? s * 0x8000 : s * 0x7fff, true);
  }
  return bytes;
}

export function toBase64(bytes) {
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

/** Joins recorded chunks, keeps at most MAX_SECONDS, and returns base64 WAV (or null when silent/empty). */
export function buildClip(chunks, inputRate) {
  const total = chunks.reduce((n, c) => n + c.length, 0);
  if (total === 0) return null;
  const joined = new Float32Array(Math.min(total, inputRate * MAX_SECONDS));
  let offset = 0;
  for (const c of chunks) {
    if (offset >= joined.length) break;
    const take = Math.min(c.length, joined.length - offset);
    joined.set(c.subarray(0, take), offset);
    offset += take;
  }
  const pcm = downsample(joined, inputRate);
  let peak = 0;
  for (let i = 0; i < pcm.length; i++) peak = Math.max(peak, Math.abs(pcm[i]));
  if (peak < 0.01) return null;
  const b64 = toBase64(encodeWav(pcm));
  return b64.length <= MAX_AUDIO_BASE64 ? b64 : null;
}

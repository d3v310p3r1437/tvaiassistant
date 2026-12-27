import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  parsePairingHash, isValidDbUrl, deviceName, downsample, encodeWav, buildClip, MAX_SECONDS, MAX_AUDIO_BASE64
} from '../web/core.js';

const ID = 'A'.repeat(22);

test('pairing hash needs a well formed tv id and code', () => {
  assert.deepEqual(parsePairingHash(`#tv=${ID}&c=${ID}`), { tv: ID, code: ID, db: null });
  assert.equal(parsePairingHash(`#tv=short&c=${ID}`), null);
  assert.equal(parsePairingHash(`#tv=${ID}&c=bad<script>${ID}`), null);
  assert.equal(parsePairingHash(''), null);
});

test('pairing hash accepts only Realtime Database hosts', () => {
  const ok = parsePairingHash(`#tv=${ID}&c=${ID}&db=${encodeURIComponent('https://demo-default-rtdb.asia-southeast1.firebasedatabase.app/')}`);
  assert.equal(ok.db, 'https://demo-default-rtdb.asia-southeast1.firebasedatabase.app');
  assert.equal(parsePairingHash(`#tv=${ID}&c=${ID}&db=${encodeURIComponent('https://evil.example.com')}`), null);
  assert.ok(isValidDbUrl('https://demo-default-rtdb.firebaseio.com'));
  assert.ok(!isValidDbUrl('http://demo-default-rtdb.firebaseio.com'));
  assert.ok(!isValidDbUrl('https://demo.firebaseio.com.evil.com'));
});

test('device name is short and plain', () => {
  assert.equal(deviceName('Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A)'), 'Pixel 8');
  assert.equal(deviceName('Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)'), 'iPhone');
  assert.equal(deviceName(''), 'Утас');
  assert.ok(deviceName(`(Linux; Android 14; ${'X'.repeat(80)} Build/1)`).length <= 40);
});

test('downsample averages 48 kHz to 16 kHz', () => {
  const out = downsample(Float32Array.from([0.3, 0.3, 0.3, -0.6, -0.6, -0.6]), 48000);
  assert.equal(out.length, 2);
  assert.ok(Math.abs(out[0] - 0.3) < 1e-6 && Math.abs(out[1] + 0.6) < 1e-6);
});

test('wav header is 16-bit mono PCM', () => {
  const wav = encodeWav(Float32Array.from([0, 1, -1]), 16000);
  const v = new DataView(wav.buffer);
  assert.equal(String.fromCharCode(...wav.subarray(0, 4)), 'RIFF');
  assert.equal(v.getUint16(22, true), 1);
  assert.equal(v.getUint32(24, true), 16000);
  assert.equal(v.getUint16(34, true), 16);
  assert.equal(v.getUint32(40, true), 6);
  assert.equal(v.getInt16(46, true), 32767);
  assert.equal(v.getInt16(48, true), -32768);
});

test('silent or empty recordings are not sent', () => {
  assert.equal(buildClip([], 48000), null);
  assert.equal(buildClip([new Float32Array(48000)], 48000), null);
});

test('a long recording is cut to the limit and fits the rules', () => {
  const second = new Float32Array(48000).map((_, i) => Math.sin(i / 10) * 0.5);
  const clip = buildClip(Array(MAX_SECONDS + 5).fill(second), 48000);
  assert.ok(clip && clip.length <= MAX_AUDIO_BASE64);
  const bytes = Buffer.from(clip, 'base64');
  assert.equal(bytes.readUInt32LE(40), MAX_SECONDS * 16000 * 2);
});

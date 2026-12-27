// Runs against the Realtime Database emulator: npm run test:rules
import { readFileSync } from 'node:fs';
import { after, before, beforeEach, test } from 'node:test';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';

const TV = 'tvtvtvtvtvtvtvtvtvtvtv01';
const CODE = 'codecodecodecodecode0001';
const TS = { '.sv': 'timestamp' };
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-tvassistant',
    database: { rules: readFileSync(new URL('../database.rules.json', import.meta.url), 'utf8') }
  });
});
after(async () => env && env.cleanup());

const db = (uid) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).database();
const path = (p) => `relay/tvs/${TV}/${p}`;

async function seed({ expiresAt = Date.now() + 300000, members = [] } = {}) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const data = { owner: 'tv', pairing: { code: CODE, expiresAt } };
    data.members = Object.fromEntries(members.map((m) => [m, { code: CODE, name: 'Утас', pairedAt: 1 }]));
    await ctx.database().ref(`relay/tvs/${TV}`).set(data);
  });
}

const join = (uid, code = CODE) => db(uid).ref(path(`members/${uid}`)).set({ code, name: 'Pixel', pairedAt: TS });

function message(uid, fields, key = `m${Math.random().toString(36).slice(2)}`) {
  return db(uid).ref(`relay/tvs/${TV}`).update({
    [`inbox/${key}`]: { from: uid, createdAt: TS, ...fields },
    [`rate/${uid}`]: TS
  });
}

beforeEach(async () => env.clearDatabase());

test('a TV claims its id once, and only with a well formed id', async () => {
  await assertSucceeds(db('tv').ref(path('owner')).set('tv'));
  await assertFails(db('other').ref(path('owner')).set('other'));
  await assertFails(db('tv').ref(path('owner')).set('tv2'));
  await assertFails(db('x').ref('relay/tvs/short/owner').set('x'));
  await assertFails(db(null).ref('relay/tvs/tvtvtvtvtvtvtvtvtvtvtv02/owner').set('anyone'));
});

test('only the TV reads and writes the pairing code', async () => {
  await seed();
  await assertSucceeds(db('tv').ref(path('pairing')).set({ code: CODE, expiresAt: Date.now() + 60000 }));
  await assertFails(db('tv').ref(path('pairing')).set({ code: CODE, expiresAt: Date.now() + 3600000 }));
  await assertFails(db('phone').ref(path('pairing')).once('value'));
  await assertFails(db('phone').ref(path('pairing')).set({ code: CODE, expiresAt: Date.now() + 60000 }));
});

test('a phone joins only with the current, unexpired code', async () => {
  await seed();
  await assertFails(join('phone', 'wrongwrongwrongwrongwrong'));
  await assertSucceeds(join('phone'));
  await assertFails(join('phone')); // cannot rewrite its membership
  await assertFails(db('phone').ref(path('members/other')).set({ code: CODE, name: 'x', pairedAt: TS }));
  await env.clearDatabase();
  await seed({ expiresAt: Date.now() - 1000 });
  await assertFails(join('late'));
});

test('a phone sees its own membership but not the list or other parts', async () => {
  await seed({ members: ['phone'] });
  await assertSucceeds(db('phone').ref(path('members/phone')).once('value'));
  await assertFails(db('phone').ref(path('members')).once('value'));
  await assertFails(db('phone').ref(path('inbox')).once('value'));
  await assertSucceeds(db('tv').ref(path('members')).once('value'));
});

test('members send well formed messages, one per second', async () => {
  await seed({ members: ['phone'] });
  await assertSucceeds(message('phone', { type: 'text', value: 'дууг 30 болго' }));
  await assertFails(message('phone', { type: 'key', value: 'MUTE' })); // too soon
  await new Promise((r) => setTimeout(r, 1100));
  await assertSucceeds(message('phone', { type: 'key', value: 'MUTE' }));
});

test('messages without the rate stamp, from someone else or malformed are refused', async () => {
  await seed({ members: ['phone'] });
  await assertFails(db('phone').ref(path('inbox/a')).set({ from: 'phone', type: 'text', value: 'x', createdAt: TS }));
  await assertFails(message('phone', { from: 'tv', type: 'text', value: 'x' }));
  await assertFails(message('phone', { type: 'shell', value: 'x' }));
  await assertFails(message('phone', { type: 'text', value: 'x'.repeat(501) }));
  await assertFails(message('phone', { type: 'text', value: 'x', extra: true }));
  await assertFails(message('phone', { type: 'audio', value: 'x' }));
  await assertFails(message('phone', { type: 'text', audio: 'AAAA' }));
  await assertFails(message('phone', { type: 'audio', audio: 'A'.repeat(900001) }));
});

test('a short audio clip is accepted', async () => {
  await seed({ members: ['phone'] });
  await assertSucceeds(message('phone', { type: 'audio', audio: 'UklGRg=='.repeat(1000) }));
});

test('strangers cannot send, and messages cannot be edited or deleted by phones', async () => {
  await seed({ members: ['phone'] });
  await assertFails(message('stranger', { type: 'text', value: 'x' }));
  await assertFails(message(null, { type: 'text', value: 'x' }));
  await assertSucceeds(message('phone', { type: 'text', value: 'x' }, 'k1'));
  await assertFails(db('phone').ref(path('inbox/k1')).remove());
  await assertSucceeds(db('tv').ref(path('inbox/k1')).remove());
});

test('the TV writes replies; members read them; strangers see nothing', async () => {
  await seed({ members: ['phone'] });
  await assertSucceeds(db('tv').ref(path('outbox/r1')).set({ fromUser: false, text: 'Сайн байна уу', createdAt: Date.now() }));
  await assertFails(db('phone').ref(path('outbox/r2')).set({ fromUser: false, text: 'fake', createdAt: Date.now() }));
  await assertSucceeds(db('phone').ref(path('outbox')).once('value'));
  await assertFails(db('stranger').ref(path('outbox')).once('value'));
  await assertSucceeds(db('phone').ref(path('online')).once('value'));
  await assertFails(db('phone').ref(path('online')).set(true));
});

test('the TV removes a phone, a phone can leave, and a removed phone cannot send', async () => {
  await seed({ members: ['phone', 'other'] });
  await assertSucceeds(db('tv').ref(path('members/other')).remove());
  await assertFails(message('other', { type: 'text', value: 'x' }));
  await assertFails(db('phone').ref(path('members/tv')).remove());
  await assertSucceeds(db('phone').ref(path('members/phone')).remove());
  await assertFails(message('phone', { type: 'text', value: 'x' }));
});

test('only the TV can wipe its node', async () => {
  await seed({ members: ['phone'] });
  await assertFails(db('phone').ref(`relay/tvs/${TV}`).remove());
  await assertSucceeds(db('tv').ref(`relay/tvs/${TV}`).remove());
});

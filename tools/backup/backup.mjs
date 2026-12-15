// Nightly backup of the whole Firestore database.
// Runs from GitHub Actions: reads every collection (and the collections inside documents), writes one JSON
// file, encrypts it with a passphrase, and leaves it in tools/backup/out for the workflow to upload.
// It also deletes live-game documents nobody has touched for a day.
//
// Secrets (GitHub repo settings): FIREBASE_SERVICE_ACCOUNT and BACKUP_PASSPHRASE (twenty characters or more).
// Not saved: codes and names, which hold the invite codes. Those only ever live in the Firebase console.

import { createCipheriv, createDecipheriv, randomBytes, scryptSync } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { gzipSync, gunzipSync } from 'node:zlib';

const here = dirname(fileURLToPath(import.meta.url));
const MAGIC = Buffer.from('TAIGABK1');
const SKIP = new Set(['codes', 'names']);

/** Firestore values that JSON cannot hold, written in a form the restore script can read back. */
export function toPlain(v) {
  if (v === null || v === undefined) return v ?? null;
  if (Array.isArray(v)) return v.map(toPlain);
  if (Buffer.isBuffer(v) || v instanceof Uint8Array) return { __bytes: Buffer.from(v).toString('base64') };
  if (typeof v === 'object') {
    if (typeof v.toMillis === 'function') return { __timestamp: v.toMillis() };
    if (typeof v.path === 'string' && typeof v.firestore === 'object') return { __ref: v.path };
    if (typeof v.latitude === 'number' && typeof v.longitude === 'number' && Object.keys(v).length <= 4) {
      return { __geo: [v.latitude, v.longitude] };
    }
    const out = {};
    for (const [k, x] of Object.entries(v)) out[k] = toPlain(x);
    return out;
  }
  return v;
}

export async function dumpCollection(col) {
  const out = {};
  const snap = await col.get();
  for (const doc of snap.docs) {
    const entry = { data: toPlain(doc.data()), collections: {} };
    for (const sub of await doc.ref.listCollections()) entry.collections[sub.id] = await dumpCollection(sub);
    out[doc.id] = entry;
  }
  return out;
}

export function encrypt(plain, passphrase) {
  const salt = randomBytes(16);
  const iv = randomBytes(12);
  const key = scryptSync(passphrase, salt, 32);
  const cipher = createCipheriv('aes-256-gcm', key, iv);
  const body = Buffer.concat([cipher.update(gzipSync(plain)), cipher.final()]);
  return Buffer.concat([MAGIC, salt, iv, cipher.getAuthTag(), body]);
}

export function decrypt(file, passphrase) {
  if (!file.subarray(0, 8).equals(MAGIC)) throw new Error('not a TAIGA backup file');
  const salt = file.subarray(8, 24);
  const iv = file.subarray(24, 36);
  const tag = file.subarray(36, 52);
  const key = scryptSync(passphrase, salt, 32);
  const decipher = createDecipheriv('aes-256-gcm', key, iv);
  decipher.setAuthTag(tag);
  return gunzipSync(Buffer.concat([decipher.update(file.subarray(52)), decipher.final()]));
}

async function main() {
  if (!process.env.FIREBASE_SERVICE_ACCOUNT || !process.env.BACKUP_PASSPHRASE) {
    console.log('FIREBASE_SERVICE_ACCOUNT or BACKUP_PASSPHRASE is not set: nothing to back up.');
    return;
  }
  if (process.env.BACKUP_PASSPHRASE.length < 20) throw new Error('BACKUP_PASSPHRASE is too short: use twenty characters or more');
  const { default: admin } = await import('firebase-admin');
  admin.initializeApp({ credential: admin.credential.cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT)) });
  const db = admin.firestore();

  const dump = { savedAt: new Date().toISOString(), collections: {} };
  let docs = 0;
  for (const col of await db.listCollections()) {
    if (SKIP.has(col.id)) continue;
    dump.collections[col.id] = await dumpCollection(col);
    docs += Object.keys(dump.collections[col.id]).length;
  }
  const day = dump.savedAt.slice(0, 10);
  mkdirSync(join(here, 'out'), { recursive: true });
  const file = join(here, 'out', `taiga-${day}.bak`);
  writeFileSync(file, encrypt(Buffer.from(JSON.stringify(dump)), process.env.BACKUP_PASSPHRASE));
  console.log(`Saved ${docs} top-level documents from ${Object.keys(dump.collections).length} collections to ${file}.`);

  // live-game documents are only meant to last as long as the game
  const old = await db.collection('live').where('updatedAt', '<', Date.now() - 24 * 3600 * 1000).get();
  for (const d of old.docs) await d.ref.delete();
  if (old.size) console.log(`Removed ${old.size} stale live-game documents.`);
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  main().catch((e) => {
    console.error(e);
    process.exit(1);
  });
}

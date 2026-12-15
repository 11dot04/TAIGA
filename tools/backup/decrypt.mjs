// Reads a backup file back into plain JSON.
// Usage: BACKUP_PASSPHRASE='...' node tools/backup/decrypt.mjs taiga-2026-12-15.bak > taiga.json
import { readFileSync } from 'node:fs';
import { decrypt } from './backup.mjs';

const file = process.argv[2];
if (!file || !process.env.BACKUP_PASSPHRASE) {
  console.error("Usage: BACKUP_PASSPHRASE='...' node tools/backup/decrypt.mjs <file.bak> > out.json");
  process.exit(1);
}
process.stdout.write(decrypt(readFileSync(file), process.env.BACKUP_PASSPHRASE));

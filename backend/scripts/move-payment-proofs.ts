import 'dotenv/config';
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, statSync } from 'node:fs';
import { basename, join } from 'node:path';
import { eq, isNotNull } from 'drizzle-orm';
import { db, pool } from '../src/drizzle/db.js';
import { payment } from '../src/drizzle/schema.js';

/**
 * One-off repair for proofs written before they moved out of the publicly
 * served upload folder: those rows stored a path (`uploads/payments/<file>`, or
 * even an absolute `http://localhost:4000/api/uploads/...` URL) instead of a
 * bare file name, and the authenticated proof route only resolves bare names.
 * Copies each referenced file from `uploads/payments/` to
 * `private-uploads/payments/` and rewrites the row to the bare file name. Safe
 * to re-run: rows that already hold a bare file name are skipped, and a file
 * that is already on disk in the target folder is still recorded in the row.
 */
const OLD_DIR = join(process.cwd(), 'uploads', 'payments');
const NEW_DIR = join(process.cwd(), 'private-uploads', 'payments');

function filesIdentical(a: string, b: string): boolean {
  if (statSync(a).size !== statSync(b).size) return false;
  return readFileSync(a).equals(readFileSync(b));
}

async function main() {
  mkdirSync(NEW_DIR, { recursive: true });

  const rows = await db
    .select({ id: payment.id, proofFileName: payment.proofFileName })
    .from(payment)
    .where(isNotNull(payment.proofFileName));

  let moved = 0;
  let alreadyBare = 0;
  let missing = 0;
  let conflicts = 0;

  for (const row of rows) {
    const stored = row.proofFileName ?? '';
    const filename = basename(stored);
    if (!filename || stored === filename) {
      alreadyBare += 1;
      if (!filename) continue;

      const source = join(OLD_DIR, filename);
      const target = join(NEW_DIR, filename);
      if (!existsSync(source)) {
        if (!existsSync(target)) {
          missing += 1;
          console.warn(
            `  payment ${row.id}: file missing from both folders (${filename}); row left untouched`,
          );
        }
        continue;
      }
      if (!existsSync(target)) {
        copyFileSync(source, target);
        moved += 1;
      } else if (!filesIdentical(source, target)) {
        conflicts += 1;
        console.warn(
          `  payment ${row.id}: ${target} already exists with different content; not overwriting`,
        );
      }
      continue;
    }

    const source = join(OLD_DIR, filename);
    const target = join(NEW_DIR, filename);

    if (existsSync(target)) {
      if (existsSync(source) && !filesIdentical(source, target)) {
        conflicts += 1;
        console.warn(
          `  payment ${row.id}: ${target} already exists with different content than ${source}; row left untouched`,
        );
        continue;
      }
    } else if (existsSync(source)) {
      copyFileSync(source, target);
      moved += 1;
    } else {
      missing += 1;
      console.warn(
        `  payment ${row.id}: file missing from both folders (${stored}); row left untouched`,
      );
      continue;
    }

    await db.update(payment).set({ proofFileName: filename }).where(eq(payment.id, row.id));
    console.log(`  payment ${row.id}: ${stored} -> ${filename}`);
  }

  // Move any leftover files the database no longer references, so a stray
  // proof never stays publicly servable under uploads/.
  const leftovers = existsSync(OLD_DIR)
    ? readdirSync(OLD_DIR, { withFileTypes: true })
        .filter((entry) => entry.isFile() && entry.name !== '.gitkeep')
        .map((entry) => entry.name)
    : [];
  for (const name of leftovers) {
    const source = join(OLD_DIR, name);
    const target = join(NEW_DIR, name);
    if (!existsSync(target)) {
      copyFileSync(source, target);
    } else if (!filesIdentical(source, target)) {
      conflicts += 1;
      console.warn(`  leftover ${name}: already exists in ${NEW_DIR} with different content`);
    }
  }

  console.log(
    `Done. ${moved} file(s) moved, ${alreadyBare} row(s) already bare names, ${missing} missing, ${conflicts} conflict(s).`,
  );
  console.log(
    `Old proofs stay in ${OLD_DIR} until deleted by hand — delete them after verifying, so nothing remains publicly served.`,
  );
}

main()
  .catch((e) => {
    console.error('❌ Error moving payment proofs:', e);
    process.exitCode = 1;
  })
  .finally(async () => {
    await pool.end();
  });

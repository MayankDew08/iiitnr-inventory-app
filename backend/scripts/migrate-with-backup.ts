import 'dotenv/config';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const BACKEND_DIR = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const BACKUPS_DIR = path.join(BACKEND_DIR, 'backups');

function urlForMigrations(rawUrl: string): string {
  try {
    const url = new URL(rawUrl);
    const isSupabasePooler = url.hostname.includes('supabase') && url.port === '6543';
    if (isSupabasePooler) {
      url.port = '5432';
      console.log('   (Using Supabase session port 5432 for schema/migrate steps)');
      return url.toString();
    }
  } catch {
    return rawUrl;
  }
  return rawUrl;
}

function run(command: string, args: string[], description: string, env = process.env): void {
  console.log(`\n▶ ${description}...`);
  try {
    execFileSync(command, args, {
      stdio: 'inherit',
      env: { ...env },
      cwd: BACKEND_DIR,
    });
  } catch (err) {
    const message = err instanceof Error ? err.message : String(err);
    console.error(`\n❌ ${description} failed: ${message}`);
    throw new Error(`${description} failed: ${message}`, { cause: err });
  }
}

function getRestoreFrom(argv: string[]): string | undefined {
  const prefix = '--restore-from=';
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === undefined) continue;
    if (arg === '--restore-from') {
      const value = argv[i + 1];
      if (!value) {
        throw new Error('❌ --restore-from requires a SQL file path');
      }
      return value;
    }
    if (arg.startsWith(prefix)) {
      const value = arg.slice(prefix.length);
      if (!value) {
        throw new Error('❌ --restore-from requires a SQL file path');
      }
      return value;
    }
  }
  return undefined;
}

function requireNonEmptyFile(filePath: string, label: string): void {
  let stats: fs.Stats;
  try {
    stats = fs.statSync(filePath);
  } catch {
    throw new Error(`❌ ${label} not found: ${filePath}`);
  }
  if (!stats.isFile() || stats.size === 0) {
    throw new Error(`❌ ${label} is empty or not a file: ${filePath}`);
  }
}

function main(): void {
  const url = process.env.DATABASE_URL;
  if (!url || (!url.startsWith('postgresql') && !url.startsWith('postgres://'))) {
    throw new Error('❌ DATABASE_URL must be set and point to a PostgreSQL database.');
  }

  const restoreFrom = getRestoreFrom(process.argv.slice(2));
  const restoreFile = restoreFrom
    ? path.isAbsolute(restoreFrom)
      ? restoreFrom
      : path.resolve(process.cwd(), restoreFrom)
    : null;
  if (restoreFile) {
    requireNonEmptyFile(restoreFile, 'Restore file');
  }

  fs.mkdirSync(BACKUPS_DIR, { recursive: true, mode: 0o700 });
  fs.chmodSync(BACKUPS_DIR, 0o700);

  const timestamp = new Date().toISOString().replace(/[:.]/g, '-');
  const backupFile = path.join(BACKUPS_DIR, `data_${timestamp}.sql`);
  const dataToRestore = restoreFile ?? backupFile;

  console.log('📦 Migrate with backup');
  console.log('   Restore from:', dataToRestore);

  if (!restoreFile) {
    const partialBackup = `${backupFile}.partial`;
    try {
      run(
        'pg_dump',
        [
          '--data-only',
          '--no-owner',
          '--no-acl',
          '--schema=public',
          '--exclude-table=public._prisma_migrations',
          '-f',
          partialBackup,
          url,
        ],
        'Backing up app data (pg_dump)',
      );
      requireNonEmptyFile(partialBackup, 'Backup file');
      fs.chmodSync(partialBackup, 0o600);
      fs.renameSync(partialBackup, backupFile);
      console.log(`   Backup file: ${backupFile}`);
    } finally {
      try {
        fs.unlinkSync(partialBackup);
      } catch {
        // Already renamed on success, or never created on failure.
      }
    }
  }

  const resetSql = [
    'DROP SCHEMA IF EXISTS public CASCADE',
    'DROP SCHEMA IF EXISTS drizzle CASCADE',
    'CREATE SCHEMA public',
    'GRANT ALL ON SCHEMA public TO public',
  ].join(';\n');
  const resetSqlFile = path.join(BACKUPS_DIR, `.reset_${timestamp}.sql`);
  fs.writeFileSync(resetSqlFile, resetSql, { encoding: 'utf8', mode: 0o600 });
  const migrationUrl = urlForMigrations(url);
  try {
    run(
      'psql',
      [migrationUrl, '-X', '-v', 'ON_ERROR_STOP=1', '--single-transaction', '-f', resetSqlFile],
      'Dropping and recreating public and drizzle schemas',
      { ...process.env, DATABASE_URL: migrationUrl },
    );
  } finally {
    try {
      fs.unlinkSync(resetSqlFile);
    } catch {
      // Best-effort cleanup of the temporary reset SQL file.
    }
  }

  run('bun', ['run', 'migrate'], 'Applying migrations (drizzle migrate)', {
    ...process.env,
    DATABASE_URL: migrationUrl,
  });

  run(
    'psql',
    [migrationUrl, '-X', '-v', 'ON_ERROR_STOP=1', '--single-transaction', '-f', dataToRestore],
    'Restoring data (psql)',
    { ...process.env, DATABASE_URL: migrationUrl },
  );

  console.log('\n✅ Done. Data backed up, migrations applied, data restored.');
}

main();

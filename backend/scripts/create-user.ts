import 'dotenv/config';
import { readFileSync } from 'node:fs';
import { eq } from 'drizzle-orm';
import { hash } from 'bcryptjs';
import { db, pool } from '../src/drizzle/db.js';
import { user } from '../src/drizzle/schema.js';
import { UserRole } from '../src/utils/enums.js';

function getArg(name: string): string | undefined {
  const prefix = `${name}=`;
  for (let i = 2; i < process.argv.length; i++) {
    const arg = process.argv[i];
    if (arg === undefined) continue;
    if (arg === name) {
      const value = process.argv[i + 1];
      if (value === undefined) {
        throw new Error(`${name} requires a value`);
      }
      return value;
    }
    if (arg.startsWith(prefix)) {
      return arg.slice(prefix.length);
    }
  }
  return undefined;
}

function getPassword(): string | undefined {
  if (process.argv.includes('--password-stdin')) {
    return readFileSync(0, 'utf8').replace(/\r?\n$/, '');
  }
  return getArg('--password') ?? process.env.CREATE_USER_PASSWORD;
}

async function main() {
  const email = getArg('--email')?.trim().toLowerCase();
  const password = getPassword();
  const name = getArg('--name')?.trim() || null;
  const roleRaw = getArg('--role')?.trim()?.toUpperCase();

  if (!email || !password || !roleRaw) {
    console.error(
      'Usage: bun create:user -- --email someone@example.com --password secret --role PENDING|STUDENT|FACULTY|LA|ADMIN [--name "Full Name"]\n' +
        '       (or provide the password via --password-stdin or CREATE_USER_PASSWORD)',
    );
    process.exitCode = 1;
    return;
  }

  if (password.length < 8 || password.length > 128) {
    console.error('Password must be between 8 and 128 characters.');
    process.exitCode = 1;
    return;
  }

  if (!Object.values(UserRole).includes(roleRaw as (typeof UserRole)[keyof typeof UserRole])) {
    console.error('Invalid --role. Must be one of:', Object.values(UserRole).join(', '));
    process.exitCode = 1;
    return;
  }

  try {
    const [existing] = await db.select().from(user).where(eq(user.email, email)).limit(1);

    if (existing) {
      console.error(`User already exists: ${email} (${existing.id})`);
      process.exitCode = 1;
      return;
    }

    const passwordHash = await hash(password, 12);
    const now = new Date().toISOString();

    const [created] = await db
      .insert(user)
      .values({
        id: crypto.randomUUID(),
        email,
        passwordHash,
        name,
        role: roleRaw as (typeof UserRole)[keyof typeof UserRole],
        createdAt: now,
        updatedAt: now,
      })
      .returning({
        id: user.id,
        email: user.email,
        name: user.name,
        role: user.role,
        createdAt: user.createdAt,
      });

    if (created) {
      console.log('✅ Created user:');
      console.log(JSON.stringify(created, null, 2));
    }
  } finally {
    await pool.end();
  }
}

main().catch((e) => {
  console.error('❌ Error creating user:', e);
  process.exitCode = 1;
});

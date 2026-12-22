import 'dotenv/config';
import { randomBytes } from 'node:crypto';
import { hash } from 'bcryptjs';
import { eq } from 'drizzle-orm';
import { pool, db } from '../src/drizzle/db.js';
import { user } from '../src/drizzle/schema.js';
import { UserRole } from '../src/utils/enums.js';

function isPlaceholderPassword(password: string): boolean {
  const normalized = password.trim().toLowerCase();
  return normalized === 'change_me' || normalized === 'change-me' || normalized === 'changeme';
}

async function main() {
  const adminEmail = (process.env.ADMIN_EMAIL?.trim() || 'admin@test.com').toLowerCase();
  const configuredPassword = process.env.ADMIN_PASSWORD;
  const adminName = process.env.ADMIN_NAME?.trim() || 'Test Admin';

  if (configuredPassword) {
    if (isPlaceholderPassword(configuredPassword)) {
      throw new Error(
        'ADMIN_PASSWORD must not use the placeholder value from .env.example; set a real password.',
      );
    }
    if (configuredPassword.length < 8 || configuredPassword.length > 128) {
      throw new Error('ADMIN_PASSWORD must be between 8 and 128 characters.');
    }
  }

  const adminPassword = configuredPassword || randomBytes(16).toString('base64url');

  console.log('🌱 Seeding database...');

  const [existingAdmin] = await db.select().from(user).where(eq(user.email, adminEmail)).limit(1);

  if (existingAdmin) {
    console.log(`⚠️  Admin user with email ${adminEmail} already exists. Skipping...`);
    return;
  }

  const passwordHash = await hash(adminPassword, 12);
  const now = new Date().toISOString();

  const [admin] = await db
    .insert(user)
    .values({
      id: crypto.randomUUID(),
      email: adminEmail,
      passwordHash,
      name: adminName,
      role: UserRole.ADMIN,
      createdAt: now,
      updatedAt: now,
    })
    .returning();

  if (admin) {
    console.log('✅ Test admin account created successfully!');
    console.log(`   Email: ${adminEmail}`);
    console.log(`   Password: ${adminPassword}`);
    console.log(`   Role: ${admin.role}`);
    console.log(`   ID: ${admin.id}`);
  }
}

main()
  .catch((e) => {
    console.error('❌ Error seeding database:', e);
    process.exitCode = 1;
  })
  .finally(async () => {
    await pool.end();
  });

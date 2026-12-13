import 'dotenv/config';
import { pool } from '../src/drizzle/db.js';
import { isDemoMode } from '../src/demo/config.js';
import { ensureDemoData, getDemoStatus, resetDemoData } from '../src/demo/reset.js';

const force = process.argv.includes('--force');

if (!isDemoMode()) {
  console.error('❌ DEMO_MODE=true is required to seed the demo database');
  process.exitCode = 1;
} else {
  try {
    const state = force ? await resetDemoData() : await ensureDemoData();
    const status = await getDemoStatus();
    console.log(
      force ? '🌱 Demo data reset.' : state ? '🌱 Demo data ready.' : '⚠️  Demo data not seeded.',
    );
    if (status.nextResetAt) console.log(`   Next reset: ${status.nextResetAt}`);
    console.log('   Accounts:');
    for (const role of status.roles) {
      console.log(`   - ${role.role.padEnd(7)} ${role.email}`);
    }
    console.log('   Password for every account: demo1234');
  } catch (err) {
    console.error('❌ Error seeding demo data:', err);
    process.exitCode = 1;
  } finally {
    await pool.end();
  }
}

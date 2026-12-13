import type { Dirent } from 'node:fs';
import { readdir, rm } from 'node:fs/promises';
import { join } from 'node:path';
import { sql } from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import {
  auditLog,
  component,
  demoState,
  notification,
  request,
  requestItem,
  user,
  userLab,
} from '../drizzle/schema.js';
import type { InferSelectModel } from 'drizzle-orm';
import {
  DEMO_READY_REQUEST_ID,
  DEMO_SEED_VERSION,
  DEMO_USER_SPECS,
  demoResetIntervalHours,
  isDemoMode,
} from './config.js';
import { buildDemoSeed } from './seed-data.js';

export type DemoStateRow = InferSelectModel<typeof demoState>;

const HOUR_MS = 60 * 60 * 1000;
const DEMO_STATE_ID = 'singleton';

// TRUNCATE (rather than DELETE) keeps the reset atomic against in-flight
// requests, drops visitor-created rows in one go, and bypasses row-level audit
// guards. A future TRUNCATE trigger would still fire and make the reset fail
// loudly, which is what we want.
const DEMO_TABLES = [
  '"PaymentAllocation"',
  '"Payment"',
  '"RequestEmail"',
  '"Notification"',
  '"AuditLog"',
  '"RequestItem"',
  '"Request"',
  '"Component"',
  '"user_lab"',
  '"User"',
  '"DemoState"',
].join(', ');

export interface DemoStatus {
  enabled: boolean;
  seeded: boolean;
  resetIntervalHours: number;
  nextResetAt: string | null;
  secondsUntilReset: number | null;
  seedVersion: number;
  roles: { role: string; name: string; email: string }[];
  readyRequestId: string;
}

export function demoStatusFromState(state: DemoStateRow | undefined): DemoStatus {
  const now = Date.now();
  const nextResetMs = state ? new Date(state.nextResetAt).getTime() : null;
  return {
    enabled: true,
    seeded: Boolean(state),
    resetIntervalHours: demoResetIntervalHours(),
    nextResetAt: state?.nextResetAt ?? null,
    secondsUntilReset:
      nextResetMs == null || !Number.isFinite(nextResetMs)
        ? null
        : Math.max(0, Math.ceil((nextResetMs - now) / 1000)),
    seedVersion: state?.seedVersion ?? DEMO_SEED_VERSION,
    roles: DEMO_USER_SPECS.map((spec) => ({
      role: spec.role,
      name: spec.name,
      email: spec.email,
    })),
    readyRequestId: DEMO_READY_REQUEST_ID,
  };
}

export async function getDemoState(): Promise<DemoStateRow | undefined> {
  const [state] = await db.select().from(demoState).limit(1);
  return state;
}

export async function getDemoStatus(): Promise<DemoStatus> {
  return demoStatusFromState(await getDemoState());
}

/**
 * Seeds a fresh demo database or refreshes an expired one. Entry points call
 * this instead of a forced reset so restarting a container does not wipe an
 * in-progress demo before its 12-hour window ends.
 */
export async function ensureDemoData(): Promise<DemoStateRow | null> {
  if (!isDemoMode()) return null;

  const state = await getDemoState();
  if (!state) return resetDemoData();
  if (state.seedVersion !== DEMO_SEED_VERSION) return resetDemoData();
  if (new Date(state.nextResetAt).getTime() <= Date.now()) return resetDemoData();
  return state;
}

/**
 * Replaces every business row with the deterministic baseline. Only call this
 * when DEMO_MODE is enabled and the database is dedicated to the demo.
 */
export async function resetDemoData(
  options: { uploadRoots?: string[] } = {},
): Promise<DemoStateRow> {
  if (!isDemoMode()) {
    throw new Error('refusing to reset demo data when DEMO_MODE is not enabled');
  }

  const now = new Date();
  const seeds = buildDemoSeed(now);
  const lastResetAt = now.toISOString();
  const nextResetAt = new Date(now.getTime() + demoResetIntervalHours() * HOUR_MS).toISOString();
  const [previous] = await db.select({ resetCount: demoState.resetCount }).from(demoState).limit(1);

  await db.transaction(async (tx) => {
    await tx.execute(sql.raw(`TRUNCATE TABLE ${DEMO_TABLES} RESTART IDENTITY CASCADE`));

    await tx.insert(user).values(seeds.users);
    if (seeds.userLabs.length > 0) await tx.insert(userLab).values(seeds.userLabs);
    await tx.insert(component).values(seeds.components);
    await tx.insert(request).values(seeds.requests);
    await tx.insert(requestItem).values(seeds.requestItems);
    if (seeds.notifications.length > 0) {
      await tx.insert(notification).values(seeds.notifications);
    }
    if (seeds.auditLogs.length > 0) await tx.insert(auditLog).values(seeds.auditLogs);

    await tx.insert(demoState).values({
      id: DEMO_STATE_ID,
      lastResetAt,
      nextResetAt,
      seedVersion: DEMO_SEED_VERSION,
      resetCount: (previous?.resetCount ?? 0) + 1,
      updatedAt: lastResetAt,
    });
  });

  // Files live outside the database, so the truncate does not reach them.
  // Skipped by default under NODE_ENV=test so test runs never delete a
  // developer's local uploads; tests pass explicit temp roots instead.
  if (options.uploadRoots || process.env.NODE_ENV !== 'test') {
    try {
      const removed = await clearDemoUploads(options.uploadRoots);
      if (removed > 0) console.log(`[demo] removed ${removed} visitor-uploaded file(s)`);
    } catch (err) {
      console.error('[demo] failed to clean uploaded files', err);
    }
  }

  console.log(`[demo] seeded baseline ${DEMO_SEED_VERSION}; next reset at ${nextResetAt}`);
  return {
    id: DEMO_STATE_ID,
    lastResetAt,
    nextResetAt,
    seedVersion: DEMO_SEED_VERSION,
    resetCount: (previous?.resetCount ?? 0) + 1,
    updatedAt: lastResetAt,
  };
}

const KEEP_FILES = new Set(['.gitkeep']);

export function demoUploadRoots(): string[] {
  return [join(process.cwd(), 'uploads'), join(process.cwd(), 'private-uploads')];
}

/**
 * Deletes every file below each root except `.gitkeep`, keeping the directory
 * tree intact. Missing roots are ignored. Returns the number of files removed.
 */
export async function clearDemoUploads(roots: string[] = demoUploadRoots()): Promise<number> {
  let removed = 0;

  const walk = async (dir: string): Promise<void> => {
    let entries: Dirent[];
    try {
      entries = await readdir(dir, { withFileTypes: true });
    } catch (err) {
      const code = (err as NodeJS.ErrnoException).code;
      if (code === 'ENOENT' || code === 'ENOTDIR') return;
      throw err;
    }
    for (const entry of entries) {
      const full = join(dir, entry.name);
      if (entry.isDirectory()) {
        await walk(full);
      } else if (!KEEP_FILES.has(entry.name)) {
        await rm(full, { force: true });
        removed += 1;
      }
    }
  };

  for (const root of roots) await walk(root);
  return removed;
}

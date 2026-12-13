import { createHash, timingSafeEqual } from 'node:crypto';
import { Location, UserRole } from '../utils/enums.js';
import type { LocationValue, UserRoleValue } from '../utils/enums.js';

/**
 * Ephemeral demo mode is opt-in and must only ever point at a dedicated
 * database: a reset truncates every business table. Keeping the gate in one
 * place makes it obvious that no demo route or seed runs when it is off.
 */
export function isDemoMode(): boolean {
  return ['1', 'true', 'yes'].includes((process.env.DEMO_MODE ?? '').trim().toLowerCase());
}

export const DEMO_SEED_VERSION = 1;
export const DEMO_PASSWORD = 'demo1234';
export const DEMO_EMAIL_DOMAIN = 'demo.iiitnr.invalid';

/** Cost-12 bcrypt hash of DEMO_PASSWORD, fixed so resets stay deterministic. */
export const DEMO_PASSWORD_HASH = '$2b$12$XhZWADz/03HZ6RWuCFf24ex4k.W53/2CsaAkObAZ/GgC3fmNoonb6';

export interface DemoUserSpec {
  id: string;
  email: string;
  name: string;
  role: UserRoleValue;
  labs: LocationValue[];
}

export const DEMO_USER_SPECS: readonly DemoUserSpec[] = [
  {
    id: 'demo-user-student',
    email: `student@${DEMO_EMAIL_DOMAIN}`,
    name: 'Demo Student',
    role: UserRole.STUDENT,
    labs: [],
  },
  {
    id: 'demo-user-la',
    email: `la@${DEMO_EMAIL_DOMAIN}`,
    name: 'Demo Lab Assistant',
    role: UserRole.LA,
    labs: [Location.IoT_Lab, Location.Robo_Lab],
  },
  {
    id: 'demo-user-faculty',
    email: `faculty@${DEMO_EMAIL_DOMAIN}`,
    name: 'Demo Faculty',
    role: UserRole.FACULTY,
    labs: [],
  },
  {
    id: 'demo-user-admin',
    email: `admin@${DEMO_EMAIL_DOMAIN}`,
    name: 'Demo Admin',
    role: UserRole.ADMIN,
    labs: [],
  },
  {
    id: 'demo-user-pending',
    email: `pending@${DEMO_EMAIL_DOMAIN}`,
    name: 'Demo Pending',
    role: UserRole.PENDING,
    labs: [],
  },
] as const;

export const DEMO_ROLES: readonly UserRoleValue[] = DEMO_USER_SPECS.map((spec) => spec.role);

export const DEMO_READY_REQUEST_ID = 'demo-request-approved-iot';

export function demoUserForRole(role: UserRoleValue): DemoUserSpec | undefined {
  return DEMO_USER_SPECS.find((spec) => spec.role === role);
}

export function isDemoSeededEmail(email: string | null | undefined): boolean {
  if (!email) return false;
  return email.trim().toLowerCase().endsWith(`@${DEMO_EMAIL_DOMAIN}`);
}

export function isDemoSeededUser(user: { id?: string | null; email?: string | null }): boolean {
  if (user.id && DEMO_USER_SPECS.some((spec) => spec.id === user.id)) return true;
  return isDemoSeededEmail(user.email);
}

export function demoResetIntervalHours(): number {
  const raw = process.env.DEMO_RESET_INTERVAL_HOURS?.trim();
  if (!raw) return 12;

  const parsed = Number(raw);
  if (!Number.isFinite(parsed) || parsed < 1 || parsed > 720) return 12;
  return Math.round(parsed);
}

export function demoResetToken(): string {
  return (process.env.DEMO_RESET_TOKEN ?? '').trim();
}

export function isDemoResetTokenConfigured(): boolean {
  return demoResetToken().length > 0;
}

function digest(value: string): Buffer {
  return createHash('sha256').update(value).digest();
}

export function matchesDemoResetToken(candidate: string | undefined): boolean {
  const expected = demoResetToken();
  if (!expected || !candidate) return false;
  return timingSafeEqual(digest(expected), digest(candidate));
}

import './test-setup.js';

import { afterAll, beforeAll, describe, expect, test } from 'bun:test';
import assert from 'node:assert/strict';
import { mkdir, mkdtemp, readdir, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { sql } from 'drizzle-orm';
import { buildApp } from '../src/app.js';
import { db } from '../src/drizzle/db.js';
import {
  auditLog,
  component,
  notification,
  request,
  requestItem,
  user,
} from '../src/drizzle/schema.js';
import { isMailEnabled } from '../src/services/MailService.js';
import {
  DEMO_PASSWORD,
  DEMO_READY_REQUEST_ID,
  DEMO_SEED_VERSION,
  DEMO_USER_SPECS,
} from '../src/demo/config.js';
import { resetDemoData } from '../src/demo/reset.js';
import { UserRole } from '../src/utils/enums.js';

const DEMO_RESET_TOKEN = 'test-demo-reset-token';

let disabledApp: Awaited<ReturnType<typeof buildApp>>;
let enabledApp: Awaited<ReturnType<typeof buildApp>>;
const originalEnv = {
  DEMO_MODE: process.env.DEMO_MODE,
  DEMO_RESET_TOKEN: process.env.DEMO_RESET_TOKEN,
  MAIL_ENABLED: process.env.MAIL_ENABLED,
  DEMO_RESET_INTERVAL_HOURS: process.env.DEMO_RESET_INTERVAL_HOURS,
};

interface DemoSnapshot {
  users: { id: string; email: string; role: string }[];
  components: {
    id: string;
    name: string;
    totalQuantity: number;
    availableQuantity: number;
    category: string | null;
    location: string;
  }[];
  requests: {
    id: string;
    userId: string;
    status: string;
    projectTitle: string;
    lab: string | null;
  }[];
  requestItems: {
    requestId: string;
    componentId: string;
    quantity: number;
    fulfilledQuantity: number;
    returnedQuantity: number;
    consumedQuantity: number;
    lostQuantity: number;
  }[];
  notificationCount: number;
  auditCount: number;
}

async function snapshotDemoData(): Promise<DemoSnapshot> {
  const users = await db
    .select({ id: user.id, email: user.email, role: user.role })
    .from(user)
    .orderBy(user.email);
  const components = await db
    .select({
      id: component.id,
      name: component.name,
      totalQuantity: component.totalQuantity,
      availableQuantity: component.availableQuantity,
      category: component.category,
      location: component.location,
    })
    .from(component)
    .orderBy(component.id);
  const requests = await db
    .select({
      id: request.id,
      userId: request.userId,
      status: request.status,
      projectTitle: request.projectTitle,
      lab: request.lab,
    })
    .from(request)
    .orderBy(request.id);
  const requestItems = await db
    .select({
      requestId: requestItem.requestId,
      componentId: requestItem.componentId,
      quantity: requestItem.quantity,
      fulfilledQuantity: requestItem.fulfilledQuantity,
      returnedQuantity: requestItem.returnedQuantity,
      consumedQuantity: requestItem.consumedQuantity,
      lostQuantity: requestItem.lostQuantity,
    })
    .from(requestItem)
    .orderBy(requestItem.id);

  const [notificationCounts] = await db
    .select({ count: sql<number>`count(*)::int` })
    .from(notification);
  const [auditCounts] = await db.select({ count: sql<number>`count(*)::int` }).from(auditLog);
  return {
    users,
    components,
    requests,
    requestItems,
    notificationCount: notificationCounts?.count ?? 0,
    auditCount: auditCounts?.count ?? 0,
  };
}

async function truncateAllDemoTables(): Promise<void> {
  await db.execute(
    sql.raw(
      'TRUNCATE TABLE "PaymentAllocation", "Payment", "RequestEmail", "Notification", "AuditLog", "RequestItem", "Request", "Component", "user_lab", "User", "DemoState" RESTART IDENTITY CASCADE',
    ),
  );
}

beforeAll(async () => {
  process.env.DEMO_MODE = 'false';
  disabledApp = await buildApp();

  process.env.DEMO_MODE = 'true';
  process.env.DEMO_RESET_TOKEN = DEMO_RESET_TOKEN;
  process.env.DEMO_RESET_INTERVAL_HOURS = '12';
  await resetDemoData();
  enabledApp = await buildApp();
});

afterAll(async () => {
  await disabledApp?.close();
  await enabledApp?.close();
  await truncateAllDemoTables();
  process.env.DEMO_MODE = originalEnv.DEMO_MODE;
  process.env.DEMO_RESET_TOKEN = originalEnv.DEMO_RESET_TOKEN;
  process.env.MAIL_ENABLED = originalEnv.MAIL_ENABLED;
  process.env.DEMO_RESET_INTERVAL_HOURS = originalEnv.DEMO_RESET_INTERVAL_HOURS;
});

describe('DEMO_MODE=false', () => {
  test('demo routes are absent', async () => {
    for (const url of ['/demo/status', '/demo/login', '/demo/reset']) {
      const response = await disabledApp.inject({
        method: url === '/demo/login' ? 'POST' : 'GET',
        url,
      });
      expect(response.statusCode).toBe(404);
    }
  });

  test('MAIL_ENABLED alone still enables mail outside demo mode', () => {
    const demoMode = process.env.DEMO_MODE;
    process.env.DEMO_MODE = 'false';
    process.env.MAIL_ENABLED = 'true';
    expect(isMailEnabled()).toBe(true);
    process.env.MAIL_ENABLED = originalEnv.MAIL_ENABLED;
    process.env.DEMO_MODE = demoMode;
  });
});

describe('DEMO_MODE=true', () => {
  test('status exposes the seeded roles and schedule', async () => {
    const response = await enabledApp.inject({ method: 'GET', url: '/demo/status' });
    expect(response.statusCode).toBe(200);
    const body = response.json() as {
      enabled: boolean;
      seeded: boolean;
      resetIntervalHours: number;
      secondsUntilReset: number;
      seedVersion: number;
      roles: { role: string; email: string }[];
      readyRequestId: string;
    };
    expect(body.enabled).toBe(true);
    expect(body.seeded).toBe(true);
    expect(body.resetIntervalHours).toBe(12);
    expect(body.secondsUntilReset).toBeGreaterThan(11 * 60 * 60);
    expect(body.seedVersion).toBe(DEMO_SEED_VERSION);
    expect(body.roles.map((role) => role.role).sort()).toEqual(
      DEMO_USER_SPECS.map((spec) => spec.role).sort(),
    );
    expect(body.readyRequestId).toBe(DEMO_READY_REQUEST_ID);
  });

  test('every role receives a valid JWT with the expected RBAC', async () => {
    const tokens = new Map<string, string>();

    for (const spec of DEMO_USER_SPECS) {
      const response = await enabledApp.inject({
        method: 'POST',
        url: '/demo/login',
        payload: { role: spec.role },
      });
      expect(response.statusCode).toBe(200);
      const body = response.json() as {
        token: string;
        user: { id: string; email: string; role: string; labs: string[] };
      };
      expect(body.user.id).toBe(spec.id);
      expect(body.user.email).toBe(spec.email);
      expect(body.user.role).toBe(spec.role);
      if (spec.role === UserRole.LA) {
        expect(body.user.labs).toContain('IoT_Lab');
        expect(body.user.labs).toContain('Robo_Lab');
      }
      const payload = enabledApp.jwt.verify<{ sub: string; role: string }>(body.token);
      expect(payload.sub).toBe(spec.id);
      expect(payload.role).toBe(spec.role);
      tokens.set(spec.role, body.token);
    }

    const adminUsers = await enabledApp.inject({
      method: 'GET',
      url: '/admin/users',
      headers: { authorization: `Bearer ${tokens.get(UserRole.ADMIN)}` },
    });
    expect(adminUsers.statusCode).toBe(200);

    const studentUsers = await enabledApp.inject({
      method: 'GET',
      url: '/admin/users',
      headers: { authorization: `Bearer ${tokens.get(UserRole.STUDENT)}` },
    });
    expect(studentUsers.statusCode).toBe(403);

    const laComponent = await enabledApp.inject({
      method: 'POST',
      url: '/components',
      headers: { authorization: `Bearer ${tokens.get(UserRole.LA)}` },
      payload: {
        name: `LA test component ${crypto.randomUUID()}`,
        totalQuantity: 2,
        location: 'IoT_Lab',
      },
    });
    expect(laComponent.statusCode).toBe(201);

    const laAdmin = await enabledApp.inject({
      method: 'GET',
      url: '/admin/users',
      headers: { authorization: `Bearer ${tokens.get(UserRole.LA)}` },
    });
    expect(laAdmin.statusCode).toBe(403);

    const pendingProtected = await enabledApp.inject({
      method: 'GET',
      url: '/requests',
      headers: { authorization: `Bearer ${tokens.get(UserRole.PENDING)}` },
    });
    expect(pendingProtected.statusCode).toBe(403);

    const pendingMe = await enabledApp.inject({
      method: 'GET',
      url: '/auth/me',
      headers: { authorization: `Bearer ${tokens.get(UserRole.PENDING)}` },
    });
    expect(pendingMe.statusCode).toBe(200);
    expect((pendingMe.json() as { user: { role: string } }).user.role).toBe(UserRole.PENDING);
  });

  test('the seeded approved request is visible and fulfillable by the demo LA', async () => {
    const login = await enabledApp.inject({
      method: 'POST',
      url: '/demo/login',
      payload: { role: UserRole.LA },
    });
    const token = (login.json() as { token: string }).token;
    const lookup = await enabledApp.inject({
      method: 'GET',
      url: `/requests/${DEMO_READY_REQUEST_ID}`,
      headers: { authorization: `Bearer ${token}` },
    });
    expect(lookup.statusCode).toBe(200);
    const body = lookup.json() as { request: { status: string; lab: string } };
    expect(body.request.status).toBe('APPROVED');
    expect(body.request.lab).toBe('IoT_Lab');
  });

  test('demo account roles cannot be stripped', async () => {
    const admin = await enabledApp.inject({
      method: 'POST',
      url: '/demo/login',
      payload: { role: UserRole.ADMIN },
    });
    const adminToken = (admin.json() as { token: string }).token;

    const demote = await enabledApp.inject({
      method: 'PATCH',
      url: '/admin/users/demo-user-student',
      headers: { authorization: `Bearer ${adminToken}` },
      payload: { role: UserRole.PENDING },
    });
    expect(demote.statusCode).toBe(400);
    expect((demote.json() as { error: string }).error).toContain('demo account roles');

    const rename = await enabledApp.inject({
      method: 'PATCH',
      url: '/admin/users/demo-user-student',
      headers: { authorization: `Bearer ${adminToken}` },
      payload: { name: 'Demo Student Renamed' },
    });
    expect(rename.statusCode).toBe(200);
  });

  test('reset restores the exact baseline seed', async () => {
    await resetDemoData();
    const baseline = await snapshotDemoData();

    await enabledApp.inject({
      method: 'POST',
      url: '/components',
      headers: {
        authorization: `Bearer ${await (async () => {
          const login = await enabledApp.inject({
            method: 'POST',
            url: '/demo/login',
            payload: { role: UserRole.ADMIN },
          });
          return (login.json() as { token: string }).token;
        })()}`,
      },
      payload: { name: 'Mutated component', totalQuantity: 99 },
    });

    const unauthorized = await enabledApp.inject({
      method: 'POST',
      url: '/demo/reset',
      headers: { 'x-demo-reset-token': 'wrong' },
    });
    expect(unauthorized.statusCode).toBe(401);

    const reset = await enabledApp.inject({
      method: 'POST',
      url: '/demo/reset',
      headers: { 'x-demo-reset-token': DEMO_RESET_TOKEN },
    });
    expect(reset.statusCode).toBe(200);

    const afterReset = await snapshotDemoData();
    assert.deepStrictEqual(afterReset, baseline);

    const status = await enabledApp.inject({ method: 'GET', url: '/demo/status' });
    const statusBody = status.json() as { secondsUntilReset: number; seedVersion: number };
    expect(statusBody.secondsUntilReset).toBeGreaterThan(11 * 60 * 60);
    expect(statusBody.seedVersion).toBe(DEMO_SEED_VERSION);
  });

  test('demo mode suppresses mail even when MAIL_ENABLED=true', () => {
    process.env.MAIL_ENABLED = 'true';
    expect(isMailEnabled()).toBe(false);
    process.env.MAIL_ENABLED = originalEnv.MAIL_ENABLED;
  });

  test('demo password accounts are deterministic', async () => {
    const response = await enabledApp.inject({
      method: 'POST',
      url: '/auth/login',
      payload: { email: `student@demo.iiitnr.invalid`, password: DEMO_PASSWORD },
    });
    expect(response.statusCode).toBe(200);
    expect((response.json() as { user: { role: string } }).user.role).toBe(UserRole.STUDENT);
  });
});

describe('demo identities when DEMO_MODE is turned off', () => {
  test('demo password login and previously minted demo JWTs are rejected', async () => {
    const login = await enabledApp.inject({
      method: 'POST',
      url: '/demo/login',
      payload: { role: UserRole.ADMIN },
    });
    expect(login.statusCode).toBe(200);
    const headers = { authorization: `Bearer ${(login.json() as { token: string }).token}` };

    const meWhileOn = await enabledApp.inject({ method: 'GET', url: '/auth/me', headers });
    expect(meWhileOn.statusCode).toBe(200);

    process.env.DEMO_MODE = 'false';
    try {
      const password = await disabledApp.inject({
        method: 'POST',
        url: '/auth/login',
        payload: { email: 'admin@demo.iiitnr.invalid', password: DEMO_PASSWORD },
      });
      expect(password.statusCode).toBe(401);

      const me = await disabledApp.inject({ method: 'GET', url: '/auth/me', headers });
      expect(me.statusCode).toBe(401);

      const session = await disabledApp.inject({ method: 'POST', url: '/auth/session', headers });
      expect(session.statusCode).toBe(401);
    } finally {
      process.env.DEMO_MODE = 'true';
    }
  });
});

describe('demo reset upload cleanup', () => {
  test('removes visitor-uploaded files but keeps .gitkeep and directories', async () => {
    const root = await mkdtemp(join(tmpdir(), 'demo-uploads-'));
    const publicDir = join(root, 'uploads');
    const privateDir = join(root, 'private-uploads');
    try {
      await mkdir(join(publicDir, 'images'), { recursive: true });
      await mkdir(join(privateDir, 'payments'), { recursive: true });
      await writeFile(join(publicDir, '.gitkeep'), '');
      await writeFile(join(publicDir, 'images', 'visitor.png'), 'x');
      await writeFile(join(privateDir, 'payments', 'proof.jpg'), 'x');

      await resetDemoData({ uploadRoots: [publicDir, privateDir, join(root, 'missing')] });

      expect((await readdir(publicDir)).sort()).toEqual(['.gitkeep', 'images']);
      expect(await readdir(join(publicDir, 'images'))).toEqual([]);
      expect(await readdir(join(privateDir, 'payments'))).toEqual([]);
    } finally {
      await rm(root, { recursive: true, force: true });
    }
  });
});

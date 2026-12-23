import './test-setup.js';

import { describe, test, expect, beforeAll, afterAll, beforeEach } from 'bun:test';
import { randomUUID } from 'node:crypto';
import { buildApp } from '../src/app.js';
import {
  createComponent,
  createRequest,
  createUser,
  deleteAllData,
  deleteUsers,
  ComponentCategory,
  Location,
  UserRole,
} from './helpers.js';
import {
  createRequest as createRequestViaService,
  issueRequestTransaction,
  returnRequestTransaction,
  updatePendingRequestStatusTransaction,
} from '../src/services/RequestService.js';

let app: Awaited<ReturnType<typeof buildApp>>;

let adminToken: string;
let laIotToken: string;
let laRoboToken: string;
let laBothToken: string;
let laNoLabsToken: string;
let studentToken: string;
let studentId: string;
let studentEmail: string;
let facultyId: string;

const createdUserIds: string[] = [];

const bearer = (token: string) => ({ authorization: `Bearer ${token}` });
const daysAgo = (n: number) => new Date(Date.now() - n * 24 * 60 * 60 * 1000).toISOString();

async function get(url: string, token: string) {
  return app.inject({ method: 'GET', url, headers: bearer(token) });
}

beforeAll(async () => {
  app = await buildApp();
  await deleteAllData();

  const suffix = randomUUID();
  const admin = await createUser({
    email: `analytics-admin_${suffix}@example.com`,
    role: UserRole.ADMIN,
  });
  const student = await createUser({
    email: `analytics-student_${suffix}@example.com`,
    role: UserRole.STUDENT,
  });
  const faculty = await createUser({
    email: `analytics-faculty_${suffix}@example.com`,
    role: UserRole.FACULTY,
  });
  const laIot = await createUser({
    email: `analytics-la-iot_${suffix}@example.com`,
    role: UserRole.LA,
    labs: [Location.IoT_Lab],
  });
  const laRobo = await createUser({
    email: `analytics-la-robo_${suffix}@example.com`,
    role: UserRole.LA,
    labs: [Location.Robo_Lab],
  });
  const laBoth = await createUser({
    email: `analytics-la-both_${suffix}@example.com`,
    role: UserRole.LA,
    labs: [Location.Robo_Lab, Location.VLSI_Lab],
  });
  const laNoLabs = await createUser({
    email: `analytics-la-none_${suffix}@example.com`,
    role: UserRole.LA,
    labs: [],
  });
  if (!admin || !student || !faculty || !laIot || !laRobo || !laBoth || !laNoLabs) {
    throw new Error('fixture users not created');
  }
  createdUserIds.push(
    admin.id,
    student.id,
    faculty.id,
    laIot.id,
    laRobo.id,
    laBoth.id,
    laNoLabs.id,
  );
  const sign = (sub: string, role: string) => app.jwt.sign({ sub, role }, { expiresIn: '1h' });
  adminToken = sign(admin.id, UserRole.ADMIN);
  laIotToken = sign(laIot.id, UserRole.LA);
  laRoboToken = sign(laRobo.id, UserRole.LA);
  laBothToken = sign(laBoth.id, UserRole.LA);
  laNoLabsToken = sign(laNoLabs.id, UserRole.LA);
  studentToken = sign(student.id, UserRole.STUDENT);
  studentId = student.id;
  studentEmail = student.email;
  facultyId = faculty.id;
});

/** Two IoT components with activity, one Robo component with one pending request. */
async function seedSummaryFixtures() {
  // IoT sensor: 1 available, 2 actually issued in the last 30 days (plus 3
  // still pending, which is not restock pressure on its own) -> low stock.
  const sensor = await createComponent({
    name: 'Ultrasonic sensor',
    totalQuantity: 10,
    availableQuantity: 1,
    category: ComponentCategory.Sensors,
    location: Location.IoT_Lab,
  });
  // IoT board: plenty left, 1 requested in window -> not low.
  const board = await createComponent({
    name: 'ESP32 board',
    totalQuantity: 10,
    availableQuantity: 10,
    location: Location.IoT_Lab,
  });
  // Robo motor: out of stock, but only a pending request below -> not low;
  // nothing was actually issued, so it has no measured burn rate (a known
  // gap documented separately: true unmet demand needs persisted
  // failed/partial attempts, which this does not have).
  const motor = await createComponent({
    name: 'Servo motor',
    totalQuantity: 5,
    availableQuantity: 0,
    location: Location.Robo_Lab,
  });
  // Robo stepper: out of stock but nobody asked for it -> not low.
  await createComponent({
    name: 'Stepper motor',
    totalQuantity: 3,
    availableQuantity: 0,
    location: Location.Robo_Lab,
  });
  if (!sensor || !board || !motor) throw new Error('fixture components not created');

  const base = { userId: studentId, targetFacultyId: facultyId, projectTitle: 'Analytics' };
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(2),
    items: [{ componentId: sensor.id, quantity: 3 }],
  });
  await createRequest({
    ...base,
    status: 'ISSUED',
    createdAt: daysAgo(5),
    fulfilledAt: daysAgo(4),
    returnDueAt: daysAgo(-10),
    items: [
      { componentId: sensor.id, quantity: 2, fulfilledQuantity: 2 },
      { componentId: board.id, quantity: 1, fulfilledQuantity: 1 },
    ],
  });
  // Expired and never returned: 4 boards still out. Created outside the window.
  await createRequest({
    ...base,
    status: 'EXPIRED',
    createdAt: daysAgo(60),
    fulfilledAt: daysAgo(59),
    returnDueAt: daysAgo(40),
    items: [{ componentId: board.id, quantity: 4, fulfilledQuantity: 4, writtenOffQuantity: 4 }],
  });
  // Expired but returned late: no longer overdue.
  await createRequest({
    ...base,
    status: 'EXPIRED',
    createdAt: daysAgo(60),
    fulfilledAt: daysAgo(59),
    returnDueAt: daysAgo(40),
    returnedAt: daysAgo(35),
    items: [{ componentId: board.id, quantity: 1, fulfilledQuantity: 1, returnedQuantity: 1 }],
  });

  // Robo: one pending request for a motor that has stock problems of its own.
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(1),
    items: [{ componentId: motor.id, quantity: 1 }],
  });
}

beforeEach(async () => {
  await deleteAllData();
});

afterAll(async () => {
  await deleteAllData();
  await deleteUsers(createdUserIds);
  await app.close();
});

describe('GET /analytics/summary', () => {
  test('counts pending, active loans, overdue and low stock for an admin', async () => {
    await seedSummaryFixtures();

    const res = await get('/analytics/summary', adminToken);

    expect(res.statusCode).toBe(200);
    expect(res.json()).toMatchObject({
      pendingApproval: 2,
      activeLoans: 1,
      overdue: { items: 4, requests: 1 },
      // Only the sensor (1 left, 2 actually issued): the motor's only
      // request is pending, so it has no measured burn rate.
      lowStock: 1,
    });
  });

  test('an LA only sees numbers for their own labs', async () => {
    await seedSummaryFixtures();

    const iot = await get('/analytics/summary', laIotToken);
    const robo = await get('/analytics/summary', laRoboToken);

    expect(iot.statusCode).toBe(200);
    expect(iot.json()).toMatchObject({
      pendingApproval: 1,
      activeLoans: 1,
      overdue: { items: 4, requests: 1 },
      lowStock: 1,
    });
    expect(robo.json()).toMatchObject({
      pendingApproval: 1,
      activeLoans: 0,
      overdue: { items: 0, requests: 0 },
      // The motor was never actually issued in the window, so it has no
      // burn rate to be low on.
      lowStock: 0,
    });
  });

  test('the lab filter narrows an admin to one lab', async () => {
    await seedSummaryFixtures();

    const res = await get('/analytics/summary?lab=Robo_Lab', adminToken);

    expect(res.json()).toMatchObject({ pendingApproval: 1, activeLoans: 0, lowStock: 0 });
  });

  test('an LA asking for a lab outside their scope gets 404', async () => {
    const res = await get('/analytics/summary?lab=Robo_Lab', laIotToken);

    expect(res.statusCode).toBe(404);
  });

  test('the category filter only counts components in that category', async () => {
    await seedSummaryFixtures();

    const res = await get(`/analytics/summary?category=${ComponentCategory.Sensors}`, adminToken);

    // Only the sensor is in Sensors: one pending, one active loan, nothing overdue.
    expect(res.json()).toMatchObject({
      pendingApproval: 1,
      activeLoans: 1,
      overdue: { items: 0, requests: 0 },
      lowStock: 1,
    });
  });

  test('low stock follows the date window', async () => {
    await seedSummaryFixtures();

    // 50-70 days ago only the two expired board requests exist: 5 boards
    // asked for against 10 available, so nothing is low.
    const res = await get(`/analytics/summary?from=${daysAgo(70)}&to=${daysAgo(50)}`, adminToken);

    expect(res.json()).toMatchObject({ lowStock: 0 });
  });

  test('rejects an unknown category and an inverted window', async () => {
    const badCategory = await get('/analytics/summary?category=Nope', adminToken);
    const inverted = await get(
      `/analytics/summary?from=${daysAgo(1)}&to=${daysAgo(10)}`,
      adminToken,
    );

    expect(badCategory.statusCode).toBe(400);
    expect(inverted.statusCode).toBe(400);
  });

  test('rejects a window stretching back to an unbounded date', async () => {
    const res = await get('/analytics/summary?from=0001-01-01', adminToken);

    expect(res.statusCode).toBe(400);
  });

  test('reports the labs the caller may filter by, even when filtered', async () => {
    const admin = await get('/analytics/summary?lab=VLSI_Lab', adminToken);
    const la = await get('/analytics/summary', laIotToken);

    expect(admin.json().scopeLabs).toEqual([
      Location.IoT_Lab,
      Location.Robo_Lab,
      Location.VLSI_Lab,
    ]);
    expect(la.json().scopeLabs).toEqual([Location.IoT_Lab]);
  });

  test('active loans count every status where the items are still out', async () => {
    const part = await createComponent({
      name: 'Relay',
      totalQuantity: 20,
      location: Location.IoT_Lab,
    });
    if (!part) throw new Error('fixture component not created');
    const statuses = [
      'ISSUED',
      'PARTIALLY_ISSUED',
      'PARTIALLY_RETURNED',
      'RENEWED',
      'REQUESTED_RENEW',
      // Not on loan:
      'APPROVED',
      'RETURNED',
      'REJECTED',
    ] as const;
    for (const status of statuses) {
      await createRequest({
        userId: studentId,
        targetFacultyId: facultyId,
        projectTitle: status,
        status,
        items: [{ componentId: part.id, quantity: 1, fulfilledQuantity: 1 }],
      });
    }

    const res = await get('/analytics/summary', adminToken);

    expect(res.json()).toMatchObject({ activeLoans: 5, pendingApproval: 0 });
  });

  test('a request spanning two labs counts once in each lab and once overall', async () => {
    const iotPart = await createComponent({
      name: 'IoT part',
      totalQuantity: 5,
      location: Location.IoT_Lab,
    });
    const roboPart = await createComponent({
      name: 'Robo part',
      totalQuantity: 5,
      location: Location.Robo_Lab,
    });
    if (!iotPart || !roboPart) throw new Error('fixture components not created');
    await createRequest({
      userId: studentId,
      targetFacultyId: facultyId,
      projectTitle: 'Cross-lab',
      status: 'PENDING',
      items: [
        { componentId: iotPart.id, quantity: 1 },
        { componentId: roboPart.id, quantity: 1 },
      ],
    });

    const admin = await get('/analytics/summary', adminToken);
    const iot = await get('/analytics/summary', laIotToken);
    const robo = await get('/analytics/summary', laRoboToken);

    expect(admin.json().pendingApproval).toBe(1);
    expect(iot.json().pendingApproval).toBe(1);
    expect(robo.json().pendingApproval).toBe(1);
  });

  test('an LA with two labs sees both, and can narrow to either', async () => {
    await seedSummaryFixtures();

    const both = await get('/analytics/summary', laBothToken);
    const vlsi = await get('/analytics/summary?lab=VLSI_Lab', laBothToken);

    expect(both.json()).toMatchObject({
      pendingApproval: 1,
      lowStock: 0,
      scopeLabs: [Location.Robo_Lab, Location.VLSI_Lab],
    });
    expect(vlsi.json()).toMatchObject({ pendingApproval: 0, lowStock: 0 });
  });

  test('an LA with no assigned labs gets empty numbers, not an error', async () => {
    await seedSummaryFixtures();

    const res = await get('/analytics/summary', laNoLabsToken);

    expect(res.statusCode).toBe(200);
    expect(res.json()).toEqual({
      pendingApproval: 0,
      activeLoans: 0,
      overdue: { items: 0, requests: 0 },
      lowStock: 0,
      scopeLabs: [],
    });
  });

  test('students cannot see analytics', async () => {
    const res = await get('/analytics/summary', studentToken);

    expect(res.statusCode).toBe(403);
  });
});

/** Demand fixtures: two IoT parts asked for in the window, one Robo part, one old request. */
async function seedDemandFixtures() {
  const sensor = await createComponent({
    name: 'DHT22',
    totalQuantity: 20,
    category: ComponentCategory.Sensors,
    location: Location.IoT_Lab,
  });
  const relay = await createComponent({
    name: 'Relay',
    totalQuantity: 20,
    category: ComponentCategory.Actuators,
    location: Location.IoT_Lab,
  });
  const servo = await createComponent({
    name: 'Servo',
    totalQuantity: 20,
    category: ComponentCategory.Others,
    location: Location.Robo_Lab,
  });
  if (!sensor || !relay || !servo) throw new Error('fixture components not created');
  const base = { userId: studentId, targetFacultyId: facultyId, projectTitle: 'Demand' };
  // Sensor: 3 + 2 = 5, whatever happened to the requests.
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(3),
    items: [{ componentId: sensor.id, quantity: 3 }],
  });
  await createRequest({
    ...base,
    status: 'REJECTED',
    createdAt: daysAgo(10),
    items: [{ componentId: sensor.id, quantity: 2 }],
  });
  // Relay: 7 in one issued request.
  await createRequest({
    ...base,
    status: 'ISSUED',
    createdAt: daysAgo(10),
    fulfilledAt: daysAgo(9),
    items: [{ componentId: relay.id, quantity: 7, fulfilledQuantity: 7 }],
  });
  // Servo: 1.
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(20),
    items: [{ componentId: servo.id, quantity: 1 }],
  });
  // Relay again, but 60 days ago: outside the default 30-day window.
  await createRequest({
    ...base,
    status: 'RETURNED',
    createdAt: daysAgo(60),
    items: [{ componentId: relay.id, quantity: 10, fulfilledQuantity: 10, returnedQuantity: 10 }],
  });
  return { sensor, relay, servo };
}

describe('GET /analytics/demand', () => {
  test('each category lists every component asked for in it, most requested first', async () => {
    const { sensor, relay, servo } = await seedDemandFixtures();

    const res = await get('/analytics/demand', adminToken);

    const components = (category: string) =>
      res
        .json()
        .byCategory.find((c: { category: string }) => c.category === category)
        .components.map((c: { componentId: string; requested: number }) => [
          c.componentId,
          c.requested,
        ]);
    expect(components(ComponentCategory.Actuators)).toEqual([[relay.id, 7]]);
    expect(components(ComponentCategory.Sensors)).toEqual([[sensor.id, 5]]);
    expect(components(ComponentCategory.Others)).toEqual([[servo.id, 1]]);
  });

  test('an LA only sees demand for their own labs', async () => {
    await seedDemandFixtures();

    const res = await get('/analytics/demand', laIotToken);

    const body = res.json();
    expect(body.topComponents.map((c: { name: string }) => c.name)).toEqual(['Relay', 'DHT22']);
    expect(body.byLab).toEqual([{ lab: Location.IoT_Lab, requested: 12 }]);
  });

  async function seedTrendFixtures() {
    const part = await createComponent({ name: 'Trend part', totalQuantity: 50 });
    if (!part) throw new Error('fixture component not created');
    const at = (day: string, quantity: number) =>
      createRequest({
        userId: studentId,
        targetFacultyId: facultyId,
        projectTitle: 'Trend',
        status: 'PENDING',
        createdAt: `${day}T10:00:00.000Z`,
        items: [{ componentId: part.id, quantity }],
      });
    await at('2026-11-03', 2); // week of Mon 2 Nov
    await at('2026-11-04', 1); // week of Mon 2 Nov
    await at('2026-11-18', 5); // week of Mon 16 Nov
    await at('2026-11-29', 4); // Sun 29 Nov, week of Mon 23 Nov
  }

  test('buckets the trend by week and fills empty weeks with zero', async () => {
    await seedTrendFixtures();

    const res = await get(
      '/analytics/demand?from=2026-11-02T00:00:00.000Z&to=2026-11-29T23:59:59.000Z',
      adminToken,
    );

    expect(res.json().trend).toEqual({
      bucket: 'week',
      points: [
        { start: '2026-11-02', requested: 3 },
        { start: '2026-11-09', requested: 0 },
        { start: '2026-11-16', requested: 5 },
        { start: '2026-11-23', requested: 4 },
      ],
    });
  });

  test('switches to monthly buckets for windows longer than about six months', async () => {
    await seedTrendFixtures();

    const res = await get(
      '/analytics/demand?from=2026-01-01T00:00:00.000Z&to=2026-12-31T23:59:59.000Z',
      adminToken,
    );

    const trend = res.json().trend;
    expect(trend.bucket).toBe('month');
    expect(trend.points).toHaveLength(12);
    expect(trend.points[10]).toEqual({ start: '2026-11-01', requested: 12 });
    expect(trend.points[11]).toEqual({ start: '2026-12-01', requested: 0 });
  });

  test('ranks components by quantity requested in the window, with lab and category rollups', async () => {
    const { sensor, relay, servo } = await seedDemandFixtures();

    const res = await get('/analytics/demand', adminToken);

    expect(res.statusCode).toBe(200);
    const body = res.json();
    expect(
      body.topComponents.map((c: { componentId: string; requested: number }) => [
        c.componentId,
        c.requested,
      ]),
    ).toEqual([
      [relay.id, 7],
      [sensor.id, 5],
      [servo.id, 1],
    ]);
    expect(body.topComponents[0]).toMatchObject({
      name: 'Relay',
      lab: Location.IoT_Lab,
      category: ComponentCategory.Actuators,
    });
    expect(
      body.byCategory.map((c: { category: string; requested: number }) => [
        c.category,
        c.requested,
      ]),
    ).toEqual([
      [ComponentCategory.Actuators, 7],
      [ComponentCategory.Sensors, 5],
      [ComponentCategory.Others, 1],
    ]);
    expect(body.byLab).toEqual([
      { lab: Location.IoT_Lab, requested: 12 },
      { lab: Location.Robo_Lab, requested: 1 },
    ]);
  });
});

/** Restock fixtures, all IoT, default 30-day window. */
async function seedRestockFixtures() {
  // A: 2 left, 8 actually issued this window (plus 2 still pending, which
  // is not restock pressure on its own) -> 7.5 days of cover.
  const a = await createComponent({
    name: 'Alpha sensor',
    totalQuantity: 10,
    availableQuantity: 2,
    category: ComponentCategory.Sensors,
  });
  // B: 20 left, only ever a pending request -> no burn rate -> not on the list.
  const b = await createComponent({ name: 'Beta board', totalQuantity: 20, availableQuantity: 20 });
  // C: none left, 1 of 2 asked for actually issued -> 0 days of cover, 1 unmet.
  const c = await createComponent({ name: 'Gamma relay', totalQuantity: 5, availableQuantity: 0 });
  // D: plenty, never asked for -> not on the list.
  await createComponent({ name: 'Delta spare', totalQuantity: 50, availableQuantity: 50 });
  if (!a || !b || !c) throw new Error('fixture components not created');
  const base = { userId: studentId, targetFacultyId: facultyId, projectTitle: 'Restock' };
  await createRequest({
    ...base,
    status: 'ISSUED',
    createdAt: daysAgo(6),
    fulfilledAt: daysAgo(5),
    items: [{ componentId: a.id, quantity: 8, fulfilledQuantity: 8 }],
  });
  // Still pending: counts toward "requested" context only, never toward issued.
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(2),
    items: [{ componentId: a.id, quantity: 2 }],
  });
  await createRequest({
    ...base,
    status: 'PENDING',
    createdAt: daysAgo(3),
    items: [{ componentId: b.id, quantity: 3 }],
  });
  // C: issued 1 of 2 asked for -> 1 unmet.
  await createRequest({
    ...base,
    status: 'PARTIALLY_ISSUED',
    createdAt: daysAgo(8),
    fulfilledAt: daysAgo(7),
    items: [{ componentId: c.id, quantity: 2, fulfilledQuantity: 1 }],
  });
  return { a, b, c };
}

describe('GET /analytics/restock', () => {
  test('ranks components actually issued by days of cover, fewest first; pending-only demand carries no restock pressure', async () => {
    const { a, b, c } = await seedRestockFixtures();

    const res = await get('/analytics/restock', adminToken);

    expect(res.statusCode).toBe(200);
    expect(res.json().components).toEqual([
      {
        componentId: c.id,
        name: 'Gamma relay',
        lab: Location.IoT_Lab,
        category: null,
        available: 0,
        total: 5,
        requested: 2,
        issued: 1,
        unmet: 1,
        daysOfCover: 0,
      },
      {
        componentId: a.id,
        name: 'Alpha sensor',
        lab: Location.IoT_Lab,
        category: ComponentCategory.Sensors,
        available: 2,
        total: 10,
        requested: 10,
        issued: 8,
        unmet: 0,
        daysOfCover: 7.5,
      },
    ]);
    // B was only ever pending, so it has no burn rate and is left off the list.
    expect(
      res.json().components.map((row: { componentId: string }) => row.componentId),
    ).not.toContain(b.id);
  });

  test('an LA outside the lab sees an empty list', async () => {
    await seedRestockFixtures();

    const res = await get('/analytics/restock', laRoboToken);

    expect(res.json().components).toEqual([]);
  });

  test('exports the same ranked list as CSV', async () => {
    await seedRestockFixtures();

    const res = await get('/analytics/restock/export/csv', adminToken);

    expect(res.statusCode).toBe(200);
    expect(res.headers['content-type']).toContain('text/csv');
    expect(res.headers['content-disposition']).toContain('restock.csv');
    expect(res.body.split('\n')).toEqual([
      'Component,Lab,Category,Available,Total,Requested,Issued,Unmet,Days of cover',
      'Gamma relay,IoT Lab,,0,5,2,1,1,0',
      'Alpha sensor,IoT Lab,Sensors,2,10,10,8,0,7.5',
    ]);
  });

  test('students cannot export the restock list', async () => {
    const res = await get('/analytics/restock/export/csv', studentToken);

    expect(res.statusCode).toBe(403);
  });
});

/**
 * Utilisation fixtures over 1–30 Nov 2026. Loans (days out / days late):
 * L1 Probe 4 / on time, L2 Probe 10 / 3 late, L3 Gripper (Robo) 2 / on time,
 * L4 Probe expired and never returned, due 24 Nov: 6 days late by 30 Nov.
 */
const NOV = (day: number) => `2026-11-${String(day).padStart(2, '0')}T00:00:00.000Z`;
const UTILISATION_WINDOW = `from=${NOV(1)}&to=${NOV(30)}`;

async function seedUtilisationFixtures() {
  const established = '2026-10-01T00:00:00.000Z';
  const probe = await createComponent({ name: 'Probe', totalQuantity: 5, createdAt: established });
  const dusty = await createComponent({
    name: 'Dusty kit',
    totalQuantity: 8,
    category: ComponentCategory.Others,
    createdAt: established,
  });
  // Added mid-window: too new to call dead.
  await createComponent({ name: 'Fresh kit', totalQuantity: 4, createdAt: NOV(15) });
  const gripper = await createComponent({
    name: 'Gripper',
    totalQuantity: 2,
    location: Location.Robo_Lab,
    createdAt: established,
  });
  const roboArm = await createComponent({
    name: 'Robo arm',
    totalQuantity: 3,
    location: Location.Robo_Lab,
    createdAt: established,
  });
  if (!probe || !dusty || !gripper || !roboArm) throw new Error('fixture components not created');
  const loan = (
    componentId: string,
    dates: { fulfilled: number; due: number; returned?: number },
    status: 'RETURNED' | 'EXPIRED',
  ) =>
    createRequest({
      userId: studentId,
      targetFacultyId: facultyId,
      projectTitle: 'Utilisation',
      status,
      createdAt: NOV(dates.fulfilled),
      fulfilledAt: NOV(dates.fulfilled),
      returnDueAt: NOV(dates.due),
      returnedAt: dates.returned === undefined ? undefined : NOV(dates.returned),
      items: [
        {
          componentId,
          quantity: 1,
          fulfilledQuantity: 1,
          returnedQuantity: dates.returned === undefined ? 0 : 1,
          writtenOffQuantity: dates.returned === undefined ? 1 : 0,
        },
      ],
    });
  await loan(probe.id, { fulfilled: 2, due: 9, returned: 6 }, 'RETURNED');
  await loan(probe.id, { fulfilled: 3, due: 10, returned: 13 }, 'EXPIRED');
  await loan(gripper.id, { fulfilled: 5, due: 12, returned: 7 }, 'RETURNED');
  await loan(probe.id, { fulfilled: 10, due: 24 }, 'EXPIRED');
  return { probe, dusty, gripper, roboArm };
}

describe('GET /analytics/utilisation', () => {
  test('lists dead stock: established components nobody asked for in the window', async () => {
    const { dusty, roboArm } = await seedUtilisationFixtures();

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    expect(res.statusCode).toBe(200);
    expect(res.json().deadStock).toEqual([
      {
        componentId: dusty.id,
        name: 'Dusty kit',
        lab: Location.IoT_Lab,
        category: ComponentCategory.Others,
        total: 8,
        available: 8,
        lastRequestedAt: null,
      },
      {
        componentId: roboArm.id,
        name: 'Robo arm',
        lab: Location.Robo_Lab,
        category: null,
        total: 3,
        available: 3,
        lastRequestedAt: null,
      },
    ]);
  });

  test('says when each dead-stock component was last asked for, or that it never was', async () => {
    const { dusty } = await seedUtilisationFixtures();
    await createRequest({
      userId: studentId,
      targetFacultyId: facultyId,
      projectTitle: 'Old ask',
      status: 'RETURNED',
      createdAt: '2026-09-15T10:00:00.000Z',
      items: [{ componentId: dusty.id, quantity: 1 }],
    });

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    const lastRequested = Object.fromEntries(
      res
        .json()
        .deadStock.map((c: { name: string; lastRequestedAt: string | null }) => [
          c.name,
          c.lastRequestedAt,
        ]),
    );
    expect(lastRequested).toEqual({
      'Dusty kit': '2026-09-15T10:00:00.000Z',
      'Robo arm': null,
    });
  });

  test('reports the median time out for loans returned in the window, by lab and component', async () => {
    const { probe, gripper } = await seedUtilisationFixtures();

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    expect(res.json().timeOut).toEqual({
      medianDays: 4,
      loans: 3,
      byLab: [
        { lab: Location.IoT_Lab, medianDays: 7, loans: 2 },
        { lab: Location.Robo_Lab, medianDays: 2, loans: 1 },
      ],
      byComponent: [
        { componentId: probe.id, name: 'Probe', lab: Location.IoT_Lab, medianDays: 7, loans: 2 },
        {
          componentId: gripper.id,
          name: 'Gripper',
          lab: Location.Robo_Lab,
          medianDays: 2,
          loans: 1,
        },
      ],
    });
  });

  test('counts late returns and expired loans still out as late', async () => {
    await seedUtilisationFixtures();

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    expect(res.json().lateness).toEqual({
      dueLoans: 4,
      lateLoans: 2,
      lateShare: 0.5,
      medianDaysLate: 4.5,
    });
  });

  test('an LA only sees utilisation for their own labs', async () => {
    const { dusty } = await seedUtilisationFixtures();

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, laIotToken);

    const body = res.json();
    expect(body.deadStock.map((c: { componentId: string }) => c.componentId)).toEqual([dusty.id]);
    expect(body.timeOut.byLab).toEqual([{ lab: Location.IoT_Lab, medianDays: 7, loans: 2 }]);
    expect(body.lateness.dueLoans).toBe(3);
    expect(body.lateness.lateLoans).toBe(2);
  });

  test('a loan returned at the very start of the window counts', async () => {
    const part = await createComponent({ name: 'Edge part', totalQuantity: 1 });
    if (!part) throw new Error('fixture component not created');
    await createRequest({
      userId: studentId,
      targetFacultyId: facultyId,
      projectTitle: 'Edge',
      status: 'RETURNED',
      createdAt: '2026-10-28T00:00:00.000Z',
      fulfilledAt: '2026-10-29T00:00:00.000Z',
      returnDueAt: NOV(1),
      returnedAt: NOV(1),
      items: [{ componentId: part.id, quantity: 1, fulfilledQuantity: 1, returnedQuantity: 1 }],
    });

    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    expect(res.json().timeOut).toMatchObject({ medianDays: 3, loans: 1 });
    expect(res.json().lateness).toMatchObject({ dueLoans: 1, lateLoans: 0 });
  });

  test('an empty window has no medians rather than zeros', async () => {
    const res = await get(`/analytics/utilisation?${UTILISATION_WINDOW}`, adminToken);

    expect(res.json()).toEqual({
      deadStock: [],
      timeOut: { medianDays: null, loans: 0, byLab: [], byComponent: [] },
      lateness: { dueLoans: 0, lateLoans: 0, lateShare: null, medianDaysLate: null },
    });
  });
});

/** Loans behind the On loan / Overdue tiles: one row per item still out, with who holds it. */
describe('GET /analytics/loans', () => {
  test('lists active loans with the holder, matching the On loan tile', async () => {
    await seedSummaryFixtures();

    const [loans, summary] = await Promise.all([
      get('/analytics/loans?state=active', adminToken),
      get('/analytics/summary', adminToken),
    ]);

    expect(loans.statusCode).toBe(200);
    const rows = loans.json().loans as Array<Record<string, unknown>>;
    expect(rows.map((r) => [r.componentName, r.quantity])).toEqual([
      ['ESP32 board', 1],
      ['Ultrasonic sensor', 2],
    ]);
    expect(rows[0]).toMatchObject({
      lab: 'IoT_Lab',
      holder: { id: studentId, email: studentEmail, role: 'STUDENT' },
      daysOverdue: null,
    });
    expect(rows[0]?.issuedAt).toBeString();
    expect(rows[0]?.dueAt).toBeString();
    const requests = new Set(rows.map((r) => r.requestId));
    expect(requests.size).toBe(summary.json().activeLoans);
  });

  test('lists overdue items with how late they are, matching the Overdue tile', async () => {
    await seedSummaryFixtures();

    const [loans, summary] = await Promise.all([
      get('/analytics/loans?state=overdue', adminToken),
      get('/analytics/summary', adminToken),
    ]);

    expect(loans.statusCode).toBe(200);
    const rows = loans.json().loans as Array<Record<string, unknown>>;
    expect(rows).toHaveLength(1);
    expect(rows[0]).toMatchObject({
      componentName: 'ESP32 board',
      quantity: 4,
      holder: { email: studentEmail },
      daysOverdue: 40,
    });
    const items = rows.reduce((sum, r) => sum + (r.quantity as number), 0);
    expect(items).toBe(summary.json().overdue.items);
  });

  test('a request with nothing left in hand counts on neither the tile nor the list', async () => {
    const board = await createComponent({
      name: 'Spare board',
      totalQuantity: 5,
      availableQuantity: 5,
      location: Location.IoT_Lab,
    });
    if (!board) throw new Error('fixture component not created');
    const base = { userId: studentId, targetFacultyId: facultyId, projectTitle: 'Analytics' };
    // Still marked issued, but everything has come back.
    await createRequest({
      ...base,
      status: 'ISSUED',
      createdAt: daysAgo(3),
      fulfilledAt: daysAgo(3),
      returnDueAt: daysAgo(-5),
      items: [{ componentId: board.id, quantity: 2, fulfilledQuantity: 2, returnedQuantity: 2 }],
    });
    // Expired, but the one unit was consumed rather than kept.
    await createRequest({
      ...base,
      status: 'EXPIRED',
      createdAt: daysAgo(20),
      fulfilledAt: daysAgo(20),
      returnDueAt: daysAgo(10),
      items: [{ componentId: board.id, quantity: 1, fulfilledQuantity: 1, consumedQuantity: 1 }],
    });

    const summary = (await get('/analytics/summary', adminToken)).json();
    const active = (await get('/analytics/loans?state=active', adminToken)).json().loans;
    const late = (await get('/analytics/loans?state=overdue', adminToken)).json().loans;

    expect(summary.activeLoans).toBe(0);
    expect(summary.overdue).toEqual({ items: 0, requests: 0 });
    expect(active).toEqual([]);
    expect(late).toEqual([]);
  });

  test('an LA only sees loans from their own labs', async () => {
    await seedSummaryFixtures();

    const robo = await get('/analytics/loans?state=active', laRoboToken);
    const outOfScope = await get('/analytics/loans?state=active&lab=Robo_Lab', laIotToken);
    const none = await get('/analytics/loans?state=overdue', laNoLabsToken);

    expect(robo.json().loans).toEqual([]);
    expect(outOfScope.statusCode).toBe(404);
    expect(none.json().loans).toEqual([]);
  });

  test('rejects an unknown state and non-staff callers', async () => {
    const bad = await get('/analytics/loans?state=lost', adminToken);
    const student = await get('/analytics/loans?state=active', studentToken);

    expect(bad.statusCode).toBe(400);
    expect(student.statusCode).toBe(403);
  });
});

// Every other fixture in this file inserts rows directly, bypassing the
// reservation model entirely — which is how the restock/low-stock bug this
// suite exists to catch slipped through in the first place. This one drives
// the real request lifecycle (submit -> approve -> issue -> return) and
// checks the dashboard against whatever stock that lifecycle actually left.
describe('restock numbers follow the real request lifecycle', () => {
  test('reflects the stock the real service actually reserves, issues and returns', async () => {
    const part = await createComponent({
      name: 'Multimeter',
      totalQuantity: 10,
      availableQuantity: 10,
      category: ComponentCategory.Others,
      location: Location.IoT_Lab,
    });
    if (!part) throw new Error('fixture component not created');

    // Submitting reserves stock immediately, same as the live app.
    const requestId = await createRequestViaService(studentId, facultyId, 'Lifecycle', [
      { componentId: part.id, quantity: 9 },
    ]);
    // Still PENDING: nothing has been issued, so there is no burn rate yet.
    expect((await get('/analytics/restock', adminToken)).json().components).toEqual([]);

    await updatePendingRequestStatusTransaction({ id: requestId }, 'APPROVED');
    await issueRequestTransaction({ id: requestId });

    expect((await get('/analytics/restock', adminToken)).json().components).toEqual([
      expect.objectContaining({
        componentId: part.id,
        available: 1,
        requested: 9,
        issued: 9,
        unmet: 0,
        daysOfCover: 3.3,
      }),
    ]);
    expect((await get('/analytics/summary', adminToken)).json().lowStock).toBe(1);

    await returnRequestTransaction({ id: requestId }, [
      { componentId: part.id, quantity: 9, outcome: 'RETURNED' },
    ]);

    expect((await get('/analytics/restock', adminToken)).json().components).toEqual([
      expect.objectContaining({
        componentId: part.id,
        available: 10,
        issued: 9,
        daysOfCover: 33.3,
      }),
    ]);
    // Back on the shelf: no longer low stock, even though "issued" still
    // remembers that 9 were handed out in this window.
    expect((await get('/analytics/summary', adminToken)).json().lowStock).toBe(0);
  });
});

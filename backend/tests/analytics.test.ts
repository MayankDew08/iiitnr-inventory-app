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

let app: Awaited<ReturnType<typeof buildApp>>;

let adminToken: string;
let laIotToken: string;
let laRoboToken: string;
let laBothToken: string;
let laNoLabsToken: string;
let studentToken: string;
let studentId: string;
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
  facultyId = faculty.id;
});

/** Two IoT components with activity, one Robo component with one pending request. */
async function seedSummaryFixtures() {
  // IoT sensor: 2 available, 5 requested in the last 30 days -> low stock.
  const sensor = await createComponent({
    name: 'Ultrasonic sensor',
    totalQuantity: 10,
    availableQuantity: 2,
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
  // Robo motor: out of stock, and one is asked for below -> low.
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
      // Sensor (2 left, 5 asked) and the motor (0 left, 1 asked).
      lowStock: 2,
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
      lowStock: 1,
    });
  });

  test('the lab filter narrows an admin to one lab', async () => {
    await seedSummaryFixtures();

    const res = await get('/analytics/summary?lab=Robo_Lab', adminToken);

    expect(res.json()).toMatchObject({ pendingApproval: 1, activeLoans: 0, lowStock: 1 });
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
      lowStock: 1,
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

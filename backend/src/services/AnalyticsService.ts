import {
  and,
  desc,
  eq,
  gt,
  gte,
  inArray,
  isNotNull,
  isNull,
  lte,
  notInArray,
  or,
  sql,
  type SQL,
} from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import { component, request, requestItem, user } from '../drizzle/schema.js';
import { RequestStatus } from '../utils/enums.js';
import type {
  CategoryValue,
  LocationValue,
  RequestStatusValue,
  UserRoleValue,
} from '../utils/enums.js';
import { escapeCsvField } from '../utils/csv.js';
import { ACTIVE_LOAN_STATUSES } from './request-expiry.js';

/**
 * Read-only aggregates for the LA/admin analytics dashboard. Every number is
 * computed live from requests, request items and components; "lab" always
 * means the component's lab (`Component.location`), never `Request.lab`.
 */
export interface AnalyticsFilters {
  /** Labs already intersected with the caller's scope. Empty for an LA with no labs. */
  labs: LocationValue[];
  /** Every lab the caller may see, regardless of the lab filter. */
  scopeLabs: LocationValue[];
  category: CategoryValue | null;
  /** Inclusive ISO window for window-based metrics (demand, low stock). */
  from: string;
  to: string;
}

export interface AnalyticsSummary {
  pendingApproval: number;
  activeLoans: number;
  overdue: { items: number; requests: number };
  lowStock: number;
  scopeLabs: LocationValue[];
}

// A student still holds the items while a renewal is pending.
const ON_LOAN_STATUSES: RequestStatusValue[] = [
  ...ACTIVE_LOAN_STATUSES,
  RequestStatus.REQUESTED_RENEW,
];

export type LoanState = 'active' | 'overdue';

/**
 * Units of an item still in the holder's hands. Expiry moves what was held
 * into writtenOffQuantity, so an overdue loan does not subtract it; an
 * active loan has nothing written off. Shared by the tiles and the lists so
 * they always agree.
 */
function heldQuantity(state: LoanState): SQL<number> {
  return state === 'overdue'
    ? sql<number>`greatest(${requestItem.fulfilledQuantity} - ${requestItem.returnedQuantity} - ${requestItem.consumedQuantity} - ${requestItem.lostQuantity}, 0)::int`
    : sql<number>`greatest(${requestItem.fulfilledQuantity} - ${requestItem.returnedQuantity} - ${requestItem.consumedQuantity} - ${requestItem.lostQuantity} - ${requestItem.writtenOffQuantity}, 0)::int`;
}

/** Requests whose items count as on loan (or overdue), held or not. */
function loanStatus(state: LoanState): SQL {
  return state === 'overdue'
    ? (and(eq(request.status, RequestStatus.EXPIRED), isNull(request.returnedAt)) as SQL)
    : inArray(request.status, ON_LOAN_STATUSES);
}

function componentScope(filters: AnalyticsFilters): SQL {
  const conditions = [inArray(component.location, filters.labs)];
  if (filters.category) conditions.push(eq(component.category, filters.category));
  return and(...conditions) as SQL;
}

function inWindow(filters: AnalyticsFilters): SQL {
  return and(gte(request.createdAt, filters.from), lte(request.createdAt, filters.to)) as SQL;
}

async function countRequests(filters: AnalyticsFilters, where: SQL): Promise<number> {
  const [row] = await db
    .select({ count: sql<number>`count(distinct ${request.id})::int` })
    .from(request)
    .innerJoin(requestItem, eq(requestItem.requestId, request.id))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .where(and(componentScope(filters), where));
  return row?.count ?? 0;
}

async function overdue(filters: AnalyticsFilters): Promise<AnalyticsSummary['overdue']> {
  const held = heldQuantity('overdue');
  const [row] = await db
    .select({
      items: sql<number>`coalesce(sum(${held}), 0)::int`,
      requests: sql<number>`count(distinct ${request.id})::int`,
    })
    .from(request)
    .innerJoin(requestItem, eq(requestItem.requestId, request.id))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .where(and(componentScope(filters), loanStatus('overdue'), sql`${held} > 0`));
  return { items: row?.items ?? 0, requests: row?.requests ?? 0 };
}

/**
 * Below this many days of cover (at the window's average issue rate) a
 * component counts as low stock. Matches the Kotlin LOW_STOCK_COVER_DAYS
 * constant, and the "not OK" boundary of the restock list's urgency pills,
 * so the tile and the list always agree.
 */
const LOW_STOCK_COVER_DAYS = 30;

/**
 * A component is low stock when what was actually issued in the window
 * (never pending/rejected/returned/expired demand) would use up the current
 * shelf in under {@link LOW_STOCK_COVER_DAYS}. A component nobody was issued
 * anything for in the window has no burn rate and is not low stock, even at
 * zero available — true unmet demand needs persisted failed/partial attempts,
 * which this does not have (tracked separately).
 */
async function lowStockCount(filters: AnalyticsFilters): Promise<number> {
  const days = Math.max(windowDays(filters), 1);
  const issued = db
    .select({
      componentId: requestItem.componentId,
      issued: sql<number>`sum(${requestItem.fulfilledQuantity})::int`.as('issued'),
    })
    .from(requestItem)
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .where(and(inWindow(filters), isNotNull(request.fulfilledAt)))
    .groupBy(requestItem.componentId)
    .as('issued');

  const [row] = await db
    .select({ count: sql<number>`count(*)::int` })
    .from(component)
    .innerJoin(issued, eq(issued.componentId, component.id))
    .where(
      and(
        componentScope(filters),
        sql`${issued.issued} > 0`,
        // Cross-multiplied so this never needs a decimal cast on a bound
        // parameter: available*days/issued < threshold, issued > 0.
        sql`${component.availableQuantity} * ${days} < ${LOW_STOCK_COVER_DAYS} * ${issued.issued}`,
      ),
    );
  return row?.count ?? 0;
}

export async function getSummary(filters: AnalyticsFilters): Promise<AnalyticsSummary> {
  // An LA with no assigned labs sees nothing, not an error.
  if (filters.labs.length === 0) {
    return {
      pendingApproval: 0,
      activeLoans: 0,
      overdue: { items: 0, requests: 0 },
      lowStock: 0,
      scopeLabs: filters.scopeLabs,
    };
  }
  const [pendingApproval, activeLoans, overdueStats, lowStock] = await Promise.all([
    countRequests(filters, eq(request.status, RequestStatus.PENDING)),
    countRequests(filters, and(loanStatus('active'), sql`${heldQuantity('active')} > 0`) as SQL),
    overdue(filters),
    lowStockCount(filters),
  ]);
  return {
    pendingApproval,
    activeLoans,
    overdue: overdueStats,
    lowStock,
    scopeLabs: filters.scopeLabs,
  };
}

const TOP_COMPONENTS = 10;

export interface ComponentDemand {
  componentId: string;
  name: string;
  lab: LocationValue;
  category: CategoryValue | null;
  requested: number;
}

export type TrendBucket = 'week' | 'month';

export interface AnalyticsDemand {
  topComponents: ComponentDemand[];
  trend: { bucket: TrendBucket; points: { start: string; requested: number }[] };
  /** Every category with demand, each listing all of its components with demand. */
  byCategory: {
    category: CategoryValue | null;
    requested: number;
    components: ComponentDemand[];
  }[];
  byLab: { lab: LocationValue; requested: number }[];
}

/** Request items created in the window whose component is in scope, one row per item. */
function demandItems(filters: AnalyticsFilters) {
  return db
    .select({
      componentId: component.id,
      name: component.name,
      lab: component.location,
      category: component.category,
      quantity: requestItem.quantity,
      createdAt: request.createdAt,
    })
    .from(requestItem)
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .where(and(componentScope(filters), inWindow(filters)))
    .as('demand_items');
}

export async function getDemand(filters: AnalyticsFilters): Promise<AnalyticsDemand> {
  const bucket = trendBucket(filters);
  if (filters.labs.length === 0) {
    return {
      topComponents: [],
      trend: { bucket, points: fillBuckets(filters, bucket, new Map()) },
      byCategory: [],
      byLab: [],
    };
  }

  const items = demandItems(filters);
  const requested = sql<number>`sum(${items.quantity})::int`;
  const bucketStart = sql<string>`to_char(date_trunc(${bucket}, ${items.createdAt}), 'YYYY-MM-DD')`;
  const [allComponents, trendRows, categoryTotals, byLab] = await Promise.all([
    db
      .select({
        componentId: items.componentId,
        name: items.name,
        lab: items.lab,
        category: items.category,
        requested,
      })
      .from(items)
      .groupBy(items.componentId, items.name, items.lab, items.category)
      .orderBy(sql`${requested} desc`, items.name),
    db
      .select({ start: bucketStart, requested })
      .from(items)
      .groupBy(sql`1`),
    db
      .select({ category: items.category, requested })
      .from(items)
      .groupBy(items.category)
      .orderBy(sql`${requested} desc`),
    db
      .select({ lab: items.lab, requested })
      .from(items)
      .groupBy(items.lab)
      .orderBy(sql`${requested} desc`),
  ]);
  const totals = new Map(trendRows.map((row) => [row.start, row.requested]));
  const byCategory = categoryTotals.map((total) => ({
    ...total,
    // allComponents is already most-requested first, so each list is too.
    components: allComponents.filter((c) => c.category === total.category),
  }));
  return {
    topComponents: allComponents.slice(0, TOP_COMPONENTS),
    trend: { bucket, points: fillBuckets(filters, bucket, totals) },
    byCategory,
    byLab,
  };
}

const DAY_MS = 24 * 60 * 60 * 1000;
// Longer windows switch to monthly points so the line stays readable.
const MAX_WEEKLY_WINDOW_DAYS = 183;

/** Length of the filter window in days. */
function windowDays(filters: AnalyticsFilters): number {
  return (Date.parse(filters.to) - Date.parse(filters.from)) / DAY_MS;
}

function trendBucket(filters: AnalyticsFilters): TrendBucket {
  return windowDays(filters) > MAX_WEEKLY_WINDOW_DAYS ? 'month' : 'week';
}

/** Start of the UTC week (Monday, as Postgres `date_trunc('week')`) or month. */
function bucketStartOf(date: Date, bucket: TrendBucket): Date {
  if (bucket === 'month') return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), 1));
  const day = Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate());
  const daysSinceMonday = (date.getUTCDay() + 6) % 7;
  return new Date(day - daysSinceMonday * DAY_MS);
}

function nextBucket(start: Date, bucket: TrendBucket): Date {
  return bucket === 'month'
    ? new Date(Date.UTC(start.getUTCFullYear(), start.getUTCMonth() + 1, 1))
    : new Date(start.getTime() + 7 * DAY_MS);
}

/** Every bucket from `from` to `to`, so empty weeks show as zero instead of a gap. */
function fillBuckets(
  filters: AnalyticsFilters,
  bucket: TrendBucket,
  totals: Map<string, number>,
): { start: string; requested: number }[] {
  const points: { start: string; requested: number }[] = [];
  const end = new Date(filters.to);
  for (
    let start = bucketStartOf(new Date(filters.from), bucket);
    start <= end;
    start = nextBucket(start, bucket)
  ) {
    const key = start.toISOString().slice(0, 10);
    points.push({ start: key, requested: totals.get(key) ?? 0 });
  }
  return points;
}

export interface RestockRow {
  componentId: string;
  name: string;
  lab: LocationValue;
  category: CategoryValue | null;
  available: number;
  total: number;
  /** Units requested in the window, any outcome. Context only — never drives urgency. */
  requested: number;
  /** Units actually issued in the window. Drives daysOfCover and low-stock urgency. */
  issued: number;
  /** Units asked for on issued requests but never handed over. */
  unmet: number;
  /** Days the shelf lasts at the window's average daily issue rate. */
  daysOfCover: number;
}

/**
 * Components with demand in the window, fewest days of cover first. Only
 * components someone asked for are listed: no demand, no restock pressure.
 */
export async function getRestock(filters: AnalyticsFilters): Promise<RestockRow[]> {
  if (filters.labs.length === 0) return [];

  const requested = sql<number>`sum(${requestItem.quantity})::int`;
  const issued = sql<number>`coalesce(sum(case when ${request.fulfilledAt} is not null then ${requestItem.fulfilledQuantity} else 0 end), 0)::int`;
  const unmet = sql<number>`coalesce(sum(case when ${request.fulfilledAt} is not null then greatest(${requestItem.quantity} - ${requestItem.fulfilledQuantity}, 0) else 0 end), 0)::int`;
  const rows = await db
    .select({
      componentId: component.id,
      name: component.name,
      lab: component.location,
      category: component.category,
      available: component.availableQuantity,
      total: component.totalQuantity,
      requested,
      issued,
      unmet,
    })
    .from(component)
    .innerJoin(requestItem, eq(requestItem.componentId, component.id))
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .where(and(componentScope(filters), inWindow(filters)))
    .groupBy(component.id)
    // Restock pressure comes from what was actually issued, never from
    // pending/rejected/returned/expired demand alone.
    .having(sql`${issued} > 0`);

  const days = Math.max(windowDays(filters), 1);
  return rows
    .map((row) => ({
      ...row,
      daysOfCover: Math.round(((row.available * days) / row.issued) * 10) / 10,
    }))
    .sort(
      (x, y) =>
        x.daysOfCover - y.daysOfCover || y.issued - x.issued || x.name.localeCompare(y.name),
    );
}

export function restockCsv(rows: RestockRow[]): string {
  const header = 'Component,Lab,Category,Available,Total,Requested,Issued,Unmet,Days of cover';
  const lines = rows.map((row) =>
    [
      escapeCsvField(row.name),
      escapeCsvField(row.lab.replace(/_/g, ' ')),
      escapeCsvField(row.category),
      row.available,
      row.total,
      row.requested,
      row.issued,
      row.unmet,
      row.daysOfCover,
    ].join(','),
  );
  return [header, ...lines].join('\n');
}

export interface DeadStockRow {
  componentId: string;
  name: string;
  lab: LocationValue;
  category: CategoryValue | null;
  total: number;
  available: number;
  /** When anyone last asked for it, in any period; null if never. */
  lastRequestedAt: string | null;
}

export interface MedianGroup {
  medianDays: number | null;
  loans: number;
}

export interface AnalyticsUtilisation {
  deadStock: DeadStockRow[];
  /** Days from issue to return, for loans returned in the window. */
  timeOut: MedianGroup & {
    byLab: (MedianGroup & { lab: LocationValue })[];
    byComponent: (MedianGroup & { componentId: string; name: string; lab: LocationValue })[];
  };
  /** Loans due in the window that have come back or expired. */
  lateness: {
    dueLoans: number;
    lateLoans: number;
    /** `lateLoans / dueLoans`; null when nothing was due. */
    lateShare: number | null;
    medianDaysLate: number | null;
  };
}

const TOP_TIME_OUT_COMPONENTS = 10;

/**
 * Components in scope with nothing requested in the window. Components
 * added after the window started are left out: they have not had the
 * chance to be asked for.
 */
async function deadStock(filters: AnalyticsFilters): Promise<DeadStockRow[]> {
  const requestedInWindow = db
    .select({ id: requestItem.componentId })
    .from(requestItem)
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .where(inWindow(filters));
  const lastRequested = db
    .select({
      componentId: requestItem.componentId,
      at: sql<string>`max(${request.createdAt})`.as('last_requested_at'),
    })
    .from(requestItem)
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .groupBy(requestItem.componentId)
    .as('last_requested');
  const rows = await db
    .select({
      componentId: component.id,
      name: component.name,
      lab: component.location,
      category: component.category,
      total: component.totalQuantity,
      available: component.availableQuantity,
      lastRequestedAt: lastRequested.at,
    })
    .from(component)
    .leftJoin(lastRequested, eq(lastRequested.componentId, component.id))
    .where(
      and(
        componentScope(filters),
        lte(component.createdAt, filters.from),
        notInArray(component.id, requestedInWindow),
        // Dead stock is unused stock on the shelf right now; a component with
        // nothing available (whether out on an old loan or simply retired)
        // is not idle, it is unavailable.
        gt(component.availableQuantity, 0),
      ),
    )
    .orderBy(desc(component.availableQuantity), component.name);
  return rows.map((row) => ({
    ...row,
    lastRequestedAt:
      row.lastRequestedAt === null ? null : new Date(utcMs(row.lastRequestedAt)).toISOString(),
  }));
}

/** One row per (loan, component) for loans that came back or fell due in the window. */
async function loanRows(filters: AnalyticsFilters) {
  const returnedInWindow = and(
    gte(request.returnedAt, filters.from),
    lte(request.returnedAt, filters.to),
  );
  const dueInWindow = and(
    gte(request.returnDueAt, filters.from),
    lte(request.returnDueAt, filters.to),
  );
  return db
    .selectDistinct({
      requestId: request.id,
      status: request.status,
      fulfilledAt: request.fulfilledAt,
      returnedAt: request.returnedAt,
      returnDueAt: request.returnDueAt,
      componentId: component.id,
      name: component.name,
      lab: component.location,
    })
    .from(request)
    .innerJoin(requestItem, eq(requestItem.requestId, request.id))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .where(
      and(
        componentScope(filters),
        isNotNull(request.fulfilledAt),
        or(returnedInWindow, dueInWindow),
      ),
    );
}

/**
 * Timestamp columns are `timestamp without time zone` in string mode, so
 * they come back as `YYYY-MM-DD HH:MM:SS` with no zone. They hold UTC; read
 * them as UTC, never as the server's local time.
 */
function utcMs(value: string): number {
  return Date.parse(/[zZ]$|[+-]\d\d:?\d\d$/.test(value) ? value : `${value.replace(' ', 'T')}Z`);
}

interface Loan {
  requestId: string;
  status: RequestStatusValue;
  fulfilledAt: number;
  returnedAt: number | null;
  returnDueAt: number | null;
  componentId: string;
  name: string;
  lab: LocationValue;
}

function toLoans(rows: Awaited<ReturnType<typeof loanRows>>): Loan[] {
  return rows.flatMap((row) =>
    row.fulfilledAt === null
      ? []
      : [
          {
            ...row,
            fulfilledAt: utcMs(row.fulfilledAt),
            returnedAt: row.returnedAt === null ? null : utcMs(row.returnedAt),
            returnDueAt: row.returnDueAt === null ? null : utcMs(row.returnDueAt),
          },
        ],
  );
}

/** Median rounded to one decimal; null for no values. */
function median(values: number[]): number | null {
  if (values.length === 0) return null;
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  // Odd count: both sides are the middle value. Even: the two middle values.
  const lower = sorted[sorted.length % 2 === 0 ? mid - 1 : mid] ?? 0;
  const upper = sorted[mid] ?? 0;
  return Math.round(((lower + upper) / 2) * 10) / 10;
}

/** Days out per loan, keyed by `key`; a loan counts once per key. */
function groupDaysOut<K>(
  loans: (Loan & { returnedAt: number })[],
  key: (loan: Loan) => K,
): Map<K, Map<string, number>> {
  const groups = new Map<K, Map<string, number>>();
  for (const loan of loans) {
    const k = key(loan);
    const days = groups.get(k) ?? new Map<string, number>();
    days.set(loan.requestId, (loan.returnedAt - loan.fulfilledAt) / DAY_MS);
    groups.set(k, days);
  }
  return groups;
}

function timeOut(loans: Loan[], window: Window): AnalyticsUtilisation['timeOut'] {
  const returned = loans.filter(
    (loan): loan is Loan & { returnedAt: number } =>
      loan.returnedAt !== null && inRange(loan.returnedAt, window),
  );
  const summarise = (days: Map<string, number> | undefined): MedianGroup => ({
    medianDays: median([...(days?.values() ?? [])]),
    loans: days?.size ?? 0,
  });
  const byMedianDesc = (a: MedianGroup, b: MedianGroup) =>
    (b.medianDays ?? 0) - (a.medianDays ?? 0);

  const overall = groupDaysOut(returned, () => 'all').get('all');
  const byLab = [...groupDaysOut(returned, (loan) => loan.lab)]
    .map(([lab, days]) => ({ lab, ...summarise(days) }))
    .sort(byMedianDesc);
  const components = new Map(returned.map((loan) => [loan.componentId, loan]));
  const byComponent = [...groupDaysOut(returned, (loan) => loan.componentId)]
    .flatMap(([componentId, days]) => {
      const loan = components.get(componentId);
      return loan ? [{ componentId, name: loan.name, lab: loan.lab, ...summarise(days) }] : [];
    })
    .sort(byMedianDesc)
    .slice(0, TOP_TIME_OUT_COMPONENTS);
  return { ...summarise(overall), byLab, byComponent };
}

/**
 * A loan due in the window is late if it came back after its due date, or
 * is still out (any status short of a full return — ISSUED, PARTIALLY_ISSUED,
 * PARTIALLY_RETURNED, EXPIRED, or mid-renewal) past that date. Lateness is
 * measured up to the end of the window (or today, if sooner) whether or not
 * the loan has come back since, so a past window's numbers do not change
 * later.
 */
function lateness(loans: Loan[], window: Window): AnalyticsUtilisation['lateness'] {
  const end = Math.min(window.to, Date.now());
  const daysLateByLoan = new Map<string, number>();
  for (const loan of loans) {
    if (loan.returnDueAt === null || !inRange(loan.returnDueAt, window)) continue;
    if (loan.returnedAt !== null) {
      daysLateByLoan.set(
        loan.requestId,
        (Math.min(loan.returnedAt, end) - loan.returnDueAt) / DAY_MS,
      );
    } else {
      // Still out, regardless of exactly which open status: late only once
      // its due date has actually passed.
      daysLateByLoan.set(loan.requestId, (end - loan.returnDueAt) / DAY_MS);
    }
  }
  const late = [...daysLateByLoan.values()].filter((days) => days > 0);
  const dueLoans = daysLateByLoan.size;
  return {
    dueLoans,
    lateLoans: late.length,
    lateShare: dueLoans === 0 ? null : late.length / dueLoans,
    medianDaysLate: median(late),
  };
}

/** The filter window as epoch milliseconds. */
interface Window {
  from: number;
  to: number;
}

function inRange(at: number, window: Window): boolean {
  return at >= window.from && at <= window.to;
}

export async function getUtilisation(filters: AnalyticsFilters): Promise<AnalyticsUtilisation> {
  if (filters.labs.length === 0) {
    return {
      deadStock: [],
      timeOut: { medianDays: null, loans: 0, byLab: [], byComponent: [] },
      lateness: { dueLoans: 0, lateLoans: 0, lateShare: null, medianDaysLate: null },
    };
  }
  const [dead, rows] = await Promise.all([deadStock(filters), loanRows(filters)]);
  const loans = toLoans(rows);
  const window = { from: utcMs(filters.from), to: utcMs(filters.to) };
  return { deadStock: dead, timeOut: timeOut(loans, window), lateness: lateness(loans, window) };
}

export interface LoanRow {
  requestId: string;
  componentId: string;
  componentName: string;
  lab: LocationValue;
  category: CategoryValue | null;
  /** Units of this component the holder still has. */
  quantity: number;
  holder: { id: string; name: string | null; email: string; role: UserRoleValue };
  issuedAt: string | null;
  dueAt: string | null;
  /** Whole days past the due date; null for loans that are not overdue. */
  daysOverdue: number | null;
}

function toIso(value: string | null): string | null {
  return value === null ? null : new Date(utcMs(value)).toISOString();
}

/**
 * The items behind the On loan and Overdue tiles, one row per component
 * still held, with who holds it. Uses the same statuses and "still out"
 * arithmetic as {@link getSummary}, so the list adds up to the tile.
 */
export async function getLoans(filters: AnalyticsFilters, state: LoanState): Promise<LoanRow[]> {
  if (filters.labs.length === 0) return [];
  const isOverdue = state === 'overdue';
  const held = heldQuantity(state);

  const rows = await db
    .select({
      requestId: request.id,
      componentId: component.id,
      componentName: component.name,
      lab: component.location,
      category: component.category,
      quantity: held,
      holderId: user.id,
      holderName: user.name,
      holderEmail: user.email,
      holderRole: user.role,
      issuedAt: request.fulfilledAt,
      dueAt: request.returnDueAt,
    })
    .from(request)
    .innerJoin(requestItem, eq(requestItem.requestId, request.id))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .innerJoin(user, eq(user.id, request.userId))
    .where(and(componentScope(filters), loanStatus(state), sql`${held} > 0`));

  const now = Date.now();
  const loans = rows.map((row): LoanRow => {
    const due = row.dueAt === null ? null : utcMs(row.dueAt);
    return {
      requestId: row.requestId,
      componentId: row.componentId,
      componentName: row.componentName,
      lab: row.lab as LocationValue,
      category: (row.category as CategoryValue | null) ?? null,
      quantity: row.quantity,
      holder: {
        id: row.holderId,
        name: row.holderName,
        email: row.holderEmail,
        role: row.holderRole as UserRoleValue,
      },
      issuedAt: toIso(row.issuedAt),
      dueAt: toIso(row.dueAt),
      daysOverdue: isOverdue && due !== null ? Math.max(0, Math.floor((now - due) / DAY_MS)) : null,
    };
  });
  // Overdue: most late first. Active: due soonest first. Then by component name.
  const key = (loan: LoanRow) =>
    isOverdue ? -(loan.daysOverdue ?? 0) : loan.dueAt ? Date.parse(loan.dueAt) : Infinity;
  return loans.sort((a, b) => key(a) - key(b) || a.componentName.localeCompare(b.componentName));
}

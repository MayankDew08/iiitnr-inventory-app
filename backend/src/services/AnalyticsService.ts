import { and, eq, gte, inArray, isNull, lte, sql, type SQL } from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import { component, request, requestItem } from '../drizzle/schema.js';
import { RequestStatus } from '../utils/enums.js';
import type { CategoryValue, LocationValue, RequestStatusValue } from '../utils/enums.js';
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
  // Still out = issued minus everything that came back or was accounted for.
  // Expiry moves the held amount into writtenOffQuantity, so it is not subtracted.
  const held = sql`greatest(${requestItem.fulfilledQuantity} - ${requestItem.returnedQuantity} - ${requestItem.consumedQuantity} - ${requestItem.lostQuantity}, 0)`;
  const [row] = await db
    .select({
      items: sql<number>`coalesce(sum(${held}), 0)::int`,
      requests: sql<number>`count(distinct ${request.id})::int`,
    })
    .from(request)
    .innerJoin(requestItem, eq(requestItem.requestId, request.id))
    .innerJoin(component, eq(component.id, requestItem.componentId))
    .where(
      and(
        componentScope(filters),
        eq(request.status, RequestStatus.EXPIRED),
        isNull(request.returnedAt),
      ),
    );
  return { items: row?.items ?? 0, requests: row?.requests ?? 0 };
}

async function lowStockCount(filters: AnalyticsFilters): Promise<number> {
  const demand = db
    .select({
      componentId: requestItem.componentId,
      demand: sql<number>`sum(${requestItem.quantity})::int`.as('demand'),
    })
    .from(requestItem)
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .where(inWindow(filters))
    .groupBy(requestItem.componentId)
    .as('demand');

  const [row] = await db
    .select({ count: sql<number>`count(*)::int` })
    .from(component)
    .innerJoin(demand, eq(demand.componentId, component.id))
    .where(
      and(
        componentScope(filters),
        sql`${demand.demand} > 0`,
        sql`${component.availableQuantity} < ${demand.demand}`,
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
    countRequests(filters, inArray(request.status, ON_LOAN_STATUSES)),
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
  byCategory: { category: CategoryValue | null; requested: number }[];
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
  const [topComponents, trendRows, byCategory, byLab] = await Promise.all([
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
      .orderBy(sql`${requested} desc`, items.name)
      .limit(TOP_COMPONENTS),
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
  return {
    topComponents,
    trend: { bucket, points: fillBuckets(filters, bucket, totals) },
    byCategory,
    byLab,
  };
}

const DAY_MS = 24 * 60 * 60 * 1000;
// Longer windows switch to monthly points so the line stays readable.
const MAX_WEEKLY_WINDOW_DAYS = 183;

function trendBucket(filters: AnalyticsFilters): TrendBucket {
  const days = (Date.parse(filters.to) - Date.parse(filters.from)) / DAY_MS;
  return days > MAX_WEEKLY_WINDOW_DAYS ? 'month' : 'week';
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
  /** Units requested in the window, any outcome. */
  requested: number;
  /** How far the shelf is below that demand. */
  shortfall: number;
  /** Units asked for on issued requests but never handed over. */
  unmet: number;
  /** Days the shelf lasts at the window's average daily demand. */
  daysOfCover: number;
}

/**
 * Components with demand in the window, fewest days of cover first. Only
 * components someone asked for are listed: no demand, no restock pressure.
 */
export async function getRestock(filters: AnalyticsFilters): Promise<RestockRow[]> {
  if (filters.labs.length === 0) return [];

  const requested = sql<number>`sum(${requestItem.quantity})::int`;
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
      unmet,
    })
    .from(component)
    .innerJoin(requestItem, eq(requestItem.componentId, component.id))
    .innerJoin(request, eq(request.id, requestItem.requestId))
    .where(and(componentScope(filters), inWindow(filters)))
    .groupBy(component.id)
    .having(sql`${requested} > 0`);

  const windowDays = Math.max((Date.parse(filters.to) - Date.parse(filters.from)) / DAY_MS, 1);
  return rows
    .map((row) => ({
      ...row,
      shortfall: Math.max(row.requested - row.available, 0),
      daysOfCover: Math.round(((row.available * windowDays) / row.requested) * 10) / 10,
    }))
    .sort(
      (x, y) =>
        x.daysOfCover - y.daysOfCover || y.requested - x.requested || x.name.localeCompare(y.name),
    );
}

export function restockCsv(rows: RestockRow[]): string {
  const header = 'Component,Lab,Category,Available,Total,Requested,Shortfall,Unmet,Days of cover';
  const lines = rows.map((row) =>
    [
      escapeCsvField(row.name),
      escapeCsvField(row.lab.replace(/_/g, ' ')),
      escapeCsvField(row.category),
      row.available,
      row.total,
      row.requested,
      row.shortfall,
      row.unmet,
      row.daysOfCover,
    ].join(','),
  );
  return [header, ...lines].join('\n');
}

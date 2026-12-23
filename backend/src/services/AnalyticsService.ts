import { and, eq, gte, inArray, isNull, lte, sql, type SQL } from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import { component, request, requestItem } from '../drizzle/schema.js';
import { RequestStatus } from '../utils/enums.js';
import type { CategoryValue, LocationValue, RequestStatusValue } from '../utils/enums.js';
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

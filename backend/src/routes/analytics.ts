import type { FastifyPluginCallback, FastifyRequest } from 'fastify';
import { requireAdminOrLA } from '../middleware/auth.js';
import {
  getDemand,
  getLoans,
  getRestock,
  getSummary,
  getUtilisation,
  restockCsv,
  type AnalyticsFilters,
} from '../services/AnalyticsService.js';
import { getLabScopeForRole, toLabValue } from '../services/lab-scope.js';
import { categoryValues } from '../utils/enums.js';
import type { CategoryValue, UserRoleValue } from '../utils/enums.js';
import { BadRequestError, NotFoundError, UnauthorizedError } from '../utils/errors.js';

const DEFAULT_WINDOW_DAYS = 30;
const DAY_MS = 24 * 60 * 60 * 1000;
// Keeps a client-supplied `from` from generating an unbounded trend array
// (e.g. `from=0001-01-01`) or an unbounded demand/restock scan.
const MAX_WINDOW_DAYS = 1825;

interface AnalyticsQuery {
  from?: string;
  to?: string;
  lab?: string;
  category?: string;
}

function parseDate(raw: string | undefined, name: string): Date | null {
  if (!raw) return null;
  const date = new Date(raw);
  if (Number.isNaN(date.getTime())) throw new BadRequestError(`${name} must be an ISO date`);
  return date;
}

/**
 * Turns the query string into filters already narrowed to the caller's lab
 * scope. Asking for a lab outside that scope is a 404, as elsewhere, so an LA
 * cannot probe other labs.
 */
export async function parseAnalyticsFilters(req: FastifyRequest): Promise<AnalyticsFilters> {
  const current = req.user as { sub?: string; role?: UserRoleValue } | undefined;
  if (!current?.sub) throw new UnauthorizedError();
  const query = (req.query ?? {}) as AnalyticsQuery;

  const to = parseDate(query.to, 'to') ?? new Date();
  const from =
    parseDate(query.from, 'from') ?? new Date(to.getTime() - DEFAULT_WINDOW_DAYS * DAY_MS);
  if (from > to) throw new BadRequestError('from must not be after to');
  if (to.getTime() - from.getTime() > MAX_WINDOW_DAYS * DAY_MS) {
    throw new BadRequestError(`the date window must not exceed ${MAX_WINDOW_DAYS} days`);
  }

  let category: CategoryValue | null = null;
  if (query.category) {
    if (!(categoryValues as string[]).includes(query.category)) {
      throw new BadRequestError('category is not a valid component category');
    }
    category = query.category as CategoryValue;
  }

  const scope = await getLabScopeForRole(current.sub, current.role);
  let labs = scope;
  if (query.lab) {
    const lab = toLabValue(query.lab);
    if (!lab || !scope.includes(lab)) throw new NotFoundError('Lab', query.lab);
    labs = [lab];
  }

  return { labs, scopeLabs: scope, category, from: from.toISOString(), to: to.toISOString() };
}

const analyticsRoutes: FastifyPluginCallback = (app, _opts, done) => {
  app.get('/summary', { preHandler: requireAdminOrLA }, async (req) =>
    getSummary(await parseAnalyticsFilters(req)),
  );
  app.get('/demand', { preHandler: requireAdminOrLA }, async (req) =>
    getDemand(await parseAnalyticsFilters(req)),
  );
  app.get('/restock', { preHandler: requireAdminOrLA }, async (req) => ({
    components: await getRestock(await parseAnalyticsFilters(req)),
  }));
  app.get('/restock/export/csv', { preHandler: requireAdminOrLA }, async (req, reply) => {
    const csv = restockCsv(await getRestock(await parseAnalyticsFilters(req)));
    return reply
      .header('Content-Type', 'text/csv')
      .header('Content-Disposition', 'attachment; filename="restock.csv"')
      .send(csv);
  });
  app.get('/loans', { preHandler: requireAdminOrLA }, async (req) => {
    const state = (req.query as { state?: string } | undefined)?.state;
    if (state !== 'active' && state !== 'overdue') {
      throw new BadRequestError('state must be active or overdue');
    }
    return { loans: await getLoans(await parseAnalyticsFilters(req), state) };
  });
  app.get('/utilisation', { preHandler: requireAdminOrLA }, async (req) =>
    getUtilisation(await parseAnalyticsFilters(req)),
  );
  done();
};

export default analyticsRoutes;

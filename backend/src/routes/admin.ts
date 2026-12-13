import type { FastifyPluginCallback, FastifyRequest, FastifyReply } from 'fastify';
import { eq, desc, sql, and, type SQL, ilike } from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import { auditLog, user } from '../drizzle/schema.js';
import { requireAdmin } from '../middleware/auth.js';
import type { AuditActionTypeValue, UserRoleValue } from '../utils/enums.js';
import { userRoleValues, AuditActionType } from '../utils/enums.js';
import type { LocationValue } from '../utils/enums.js';
import {
  ALL_LABS,
  areValidLabs,
  getAssignedLabsByUserIds,
  setUserLabs,
  toLabValue,
} from '../services/lab-scope.js';
import { logAudit } from '../utils/audit.js';
import { sanitizeString } from '../utils/validation.js';
import { isDemoMode, isDemoSeededUser } from '../demo/config.js';

interface AuditLogQueryParams {
  limit?: string;
  offset?: string;
  userId?: string;
  action?: string;
  entityType?: string;
}

interface UserQueryParams {
  limit?: string;
  offset?: string;
  search?: string;
  role?: string;
}

interface UpdateUserBody {
  name?: string;
  role?: string;
  batch?: string;
  branch?: string;
  labs?: string[];
}

const updateUserSchema = {
  body: {
    type: 'object',
    properties: {
      name: { type: 'string', maxLength: 100 },
      role: { type: 'string', maxLength: 50 },
      batch: { type: 'string', maxLength: 50 },
      branch: { type: 'string', maxLength: 50 },
      labs: { type: 'array', items: { type: 'string', maxLength: 100 } },
    },
    additionalProperties: false,
  },
} as const;

const VALID_ACTIONS: readonly string[] = Object.values(AuditActionType);

const userPublicColumns = {
  id: user.id,
  email: user.email,
  name: user.name,
  imageUrl: user.imageUrl,
  role: user.role,
  batch: user.batch,
  branch: user.branch,
  createdAt: user.createdAt,
  updatedAt: user.updatedAt,
} as const;

function parseIntParam(value: string | undefined, defaultValue: number, min = 0): number {
  if (!value) return defaultValue;
  const parsed = parseInt(value, 10);
  if (isNaN(parsed) || parsed < min) return defaultValue;
  return parsed;
}

async function handleGetAuditLogs(
  app: { log: { error: (err: unknown) => void } },
  req: FastifyRequest,
  reply: FastifyReply,
) {
  const query = req.query as AuditLogQueryParams;
  const limit = Math.min(parseIntParam(query.limit, 50, 1), 200);
  const offset = parseIntParam(query.offset, 0, 0);

  const conditions: SQL[] = [];

  if (query.userId) {
    conditions.push(eq(auditLog.userId, query.userId));
  }

  if (query.action && VALID_ACTIONS.includes(query.action)) {
    conditions.push(eq(auditLog.action, query.action as AuditActionTypeValue));
  }

  if (query.entityType) {
    conditions.push(eq(auditLog.entityType, query.entityType));
  }

  try {
    const whereClause = conditions.length > 0 ? and(...conditions) : undefined;

    const [logs, countResult] = await Promise.all([
      db
        .select({
          id: auditLog.id,
          userId: auditLog.userId,
          action: auditLog.action,
          entityType: auditLog.entityType,
          entityId: auditLog.entityId,
          oldValues: auditLog.oldValues,
          newValues: auditLog.newValues,
          ipAddress: auditLog.ipAddress,
          userAgent: auditLog.userAgent,
          metadata: auditLog.metadata,
          createdAt: auditLog.createdAt,
          userName: user.name,
          userEmail: user.email,
        })
        .from(auditLog)
        .leftJoin(user, eq(auditLog.userId, user.id))
        .where(whereClause)
        .orderBy(desc(auditLog.createdAt))
        .limit(limit)
        .offset(offset),

      db
        .select({ count: sql<number>`count(*)::int` })
        .from(auditLog)
        .where(whereClause),
    ]);

    const total = countResult[0]?.count ?? 0;

    return reply.send({
      logs,
      pagination: {
        total,
        limit,
        offset,
        hasMore: offset + limit < total,
      },
    });
  } catch (err) {
    app.log.error(err);
    return reply.code(500).send({ error: 'failed to fetch audit logs' });
  }
}

async function handleGetUsers(
  app: { log: { error: (err: unknown) => void } },
  req: FastifyRequest,
  reply: FastifyReply,
) {
  const query = req.query as UserQueryParams;
  const limit = Math.min(parseIntParam(query.limit, 50, 1), 200);
  const offset = parseIntParam(query.offset, 0, 0);
  const search = query.search?.trim();
  const role = query.role?.trim();

  if (role && !userRoleValues.includes(role as UserRoleValue)) {
    return reply.code(400).send({ error: 'invalid role' });
  }

  const conditions: SQL[] = [];

  if (role) {
    conditions.push(eq(user.role, role as UserRoleValue));
  }

  if (search) {
    const searchPattern = `%${search}%`;
    conditions.push(
      sql`(${ilike(user.name, searchPattern)} OR ${ilike(user.email, searchPattern)})`,
    );
  }

  try {
    const whereClause = conditions.length > 0 ? and(...conditions) : undefined;

    const [users, countResult] = await Promise.all([
      db
        .select(userPublicColumns)
        .from(user)
        .where(whereClause)
        .orderBy(desc(user.createdAt))
        .limit(limit)
        .offset(offset),

      db
        .select({ count: sql<number>`count(*)::int` })
        .from(user)
        .where(whereClause),
    ]);

    const total = countResult[0]?.count ?? 0;
    const labsByUser = await getAssignedLabsByUserIds(users.map((u) => u.id));
    const usersWithLabs = users.map((u) => ({ ...u, labs: labsByUser.get(u.id) ?? [] }));

    return reply.send({
      users: usersWithLabs,
      pagination: {
        total,
        limit,
        offset,
        hasMore: offset + limit < total,
      },
    });
  } catch (err) {
    app.log.error(err);
    return reply.code(500).send({ error: 'failed to fetch users' });
  }
}

function validateUpdateUserBody(body: UpdateUserBody): string | null {
  if (body.role !== undefined && !userRoleValues.includes(body.role as UserRoleValue)) {
    return 'invalid role';
  }
  if (body.labs !== undefined && !areValidLabs(body.labs)) {
    return `invalid labs. Must be an array of ${ALL_LABS.join(', ')}`;
  }
  return null;
}

function buildUserUpdateData(body: UpdateUserBody): Record<string, unknown> {
  const updateData: Record<string, unknown> = { updatedAt: new Date().toISOString() };
  if (body.name !== undefined) updateData.name = sanitizeString(body.name) || null;
  if (body.role !== undefined) updateData.role = body.role as UserRoleValue;
  if (body.batch !== undefined) updateData.batch = sanitizeString(body.batch) || null;
  if (body.branch !== undefined) updateData.branch = sanitizeString(body.branch) || null;
  return updateData;
}

// The user row and its lab assignments change together or not at all.
async function applyUserUpdate(
  userId: string,
  updateData: Record<string, unknown>,
  labsInput: string[] | undefined,
  labsBefore: LocationValue[],
) {
  return db.transaction(async (tx) => {
    const [row] = await tx
      .update(user)
      .set(updateData)
      .where(eq(user.id, userId))
      .returning(userPublicColumns);
    if (!row) return null;

    const labsAfter =
      labsInput !== undefined
        ? await setUserLabs(
            userId,
            labsInput.map((lab) => toLabValue(lab) as LocationValue),
            tx,
          )
        : labsBefore;
    return { updated: row, labsAfter };
  });
}

async function handleUpdateUser(
  app: { log: { error: (err: unknown) => void } },
  req: FastifyRequest,
  reply: FastifyReply,
) {
  const params = req.params as { id?: string };
  const userId = params?.id;

  if (!userId) {
    return reply.code(400).send({ error: 'user id is required' });
  }

  const body = req.body as UpdateUserBody;

  try {
    const existing = await db.query.user.findFirst({
      columns: {
        id: true,
        email: true,
        name: true,
        imageUrl: true,
        role: true,
        batch: true,
        branch: true,
        createdAt: true,
        updatedAt: true,
      },
      where: (u, { eq }) => eq(u.id, userId),
    });

    if (!existing) {
      return reply.code(404).send({ error: 'user not found' });
    }

    const validationError = validateUpdateUserBody(body);
    if (validationError) {
      return reply.code(400).send({ error: validationError });
    }

    // Demo identities are managed by demo mode. Resetting restores them, but a
    // visitor must not be able to strip a role and break the role-switch flow
    // for everyone until the next reset.
    if (
      isDemoMode() &&
      isDemoSeededUser(existing) &&
      body.role !== undefined &&
      body.role !== existing.role
    ) {
      return reply.code(400).send({ error: 'demo account roles cannot be changed' });
    }

    const oldLabs = await getAssignedLabsByUserIds([userId]);
    const labsBefore = oldLabs.get(userId) ?? [];

    const result = await applyUserUpdate(userId, buildUserUpdateData(body), body.labs, labsBefore);

    if (!result) {
      return reply.code(500).send({ error: 'failed to update user' });
    }
    const { updated, labsAfter } = result;

    await logAudit(
      {
        userId: (req.user as { sub?: string })?.sub,
        action: AuditActionType.UPDATE,
        entityType: 'User',
        entityId: userId,
        oldValues: { ...existing, labs: labsBefore },
        newValues: { ...updated, labs: labsAfter },
      },
      req,
    );

    if (JSON.stringify(labsBefore) !== JSON.stringify(labsAfter)) {
      await logAudit(
        {
          userId: (req.user as { sub?: string })?.sub,
          action: AuditActionType.UPDATE,
          entityType: 'UserLab',
          entityId: userId,
          oldValues: { labs: labsBefore },
          newValues: { labs: labsAfter },
        },
        req,
      );
    }

    return reply.send({ user: { ...updated, labs: labsAfter } });
  } catch (err) {
    app.log.error(err);
    return reply.code(500).send({ error: 'failed to update user' });
  }
}

const adminRoutes: FastifyPluginCallback = (app, _opts, done) => {
  app.get('/audit-logs', { preHandler: requireAdmin }, (req, reply) =>
    handleGetAuditLogs(app, req, reply),
  );

  app.get('/users', { preHandler: requireAdmin }, (req, reply) => handleGetUsers(app, req, reply));

  app.patch('/users/:id', { preHandler: requireAdmin, schema: updateUserSchema }, (req, reply) =>
    handleUpdateUser(app, req, reply),
  );

  done();
};

export default adminRoutes;

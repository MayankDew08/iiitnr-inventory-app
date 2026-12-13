import type { FastifyPluginAsync } from 'fastify';
import { eq } from 'drizzle-orm';
import { db } from '../drizzle/db.js';
import { user } from '../drizzle/schema.js';
import { AuditActionType } from '../utils/enums.js';
import { logAudit } from '../utils/audit.js';
import { getAssignedLabs } from '../services/lab-scope.js';
import { setSessionCookie } from '../utils/session-cookie.js';
import {
  DEMO_ROLES,
  demoUserForRole,
  isDemoResetTokenConfigured,
  matchesDemoResetToken,
} from '../demo/config.js';
import { getDemoStatus, resetDemoData } from '../demo/reset.js';

const demoLoginSchema = {
  body: {
    type: 'object',
    required: ['role'],
    properties: {
      role: { type: 'string', enum: [...DEMO_ROLES] },
    },
    additionalProperties: false,
  },
} as const;

const demoRoutes: FastifyPluginAsync = async (app) => {
  app.get('/status', async (_req, reply) => {
    const status = await getDemoStatus();
    reply.header('Cache-Control', 'no-store');
    return reply.send(status);
  });

  app.post(
    '/login',
    {
      schema: demoLoginSchema,
      config: { rateLimit: { max: 30, timeWindow: '1 minute' } },
    },
    async (req, reply) => {
      const role = (req.body as { role: string }).role as (typeof DEMO_ROLES)[number];
      const spec = demoUserForRole(role);
      if (!spec) {
        return reply.code(400).send({ error: 'unknown demo role' });
      }

      const [demoUser] = await db
        .select({
          id: user.id,
          email: user.email,
          name: user.name,
          imageUrl: user.imageUrl,
          role: user.role,
          batch: user.batch,
          branch: user.branch,
          createdAt: user.createdAt,
        })
        .from(user)
        .where(eq(user.id, spec.id))
        .limit(1);

      if (!demoUser) {
        return reply.code(503).send({ error: 'demo data is not seeded' });
      }

      const token = app.jwt.sign({ sub: demoUser.id, role: demoUser.role });
      setSessionCookie(reply, token);
      await logAudit(
        {
          userId: demoUser.id,
          action: AuditActionType.LOGIN,
          metadata: { method: 'demo-role-switch' },
        },
        req,
      );

      return reply.send({
        user: { ...demoUser, labs: await getAssignedLabs(demoUser.id) },
        token,
      });
    },
  );

  if (isDemoResetTokenConfigured()) {
    app.post(
      '/reset',
      {
        config: { rateLimit: { max: 4, timeWindow: '1 hour' } },
        preHandler: async (req, reply) => {
          if (!matchesDemoResetToken(req.headers['x-demo-reset-token'] as string | undefined)) {
            return reply.code(401).send({ error: 'invalid demo reset token' });
          }
        },
      },
      async (_req, reply) => {
        try {
          await resetDemoData();
          return reply.send(await getDemoStatus());
        } catch (err) {
          app.log.error({ err }, 'Demo reset failed');
          return reply.code(500).send({ error: 'demo reset failed' });
        }
      },
    );
  }
};

export default demoRoutes;

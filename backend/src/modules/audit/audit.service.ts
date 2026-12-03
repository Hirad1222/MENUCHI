import { prisma } from '../../lib/prisma';
import { logger } from '../../lib/logger';

/**
 * Fire-and-forget audit logging. Sensitive actions (registrations, logins,
 * publishing, domain verification, payments, admin changes) are recorded
 * here; write failures are logged but never break the request.
 */

export interface AuditInput {
  actorUserId?: string | null;
  action: string;
  entityType?: string;
  entityId?: string;
  metadata?: Record<string, unknown>;
  ip?: string;
}

export const auditService = {
  log(input: AuditInput): void {
    void prisma.auditLog
      .create({
        data: {
          actorUserId: input.actorUserId ?? null,
          action: input.action,
          entityType: input.entityType,
          entityId: input.entityId,
          metadata: (input.metadata ?? undefined) as never,
          ip: input.ip,
        },
      })
      .catch((err: unknown) => {
        logger.error({ err, action: input.action }, 'Failed to write audit log');
      });
  },
};

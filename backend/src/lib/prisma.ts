import { PrismaClient } from '@prisma/client';

/**
 * Prisma client singleton. One client instance is shared across the whole
 * process; Prisma manages its own connection pool internally.
 */
export const prisma = new PrismaClient();

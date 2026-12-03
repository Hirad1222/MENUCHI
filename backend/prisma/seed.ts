/**
 * MENUCHI seed script.
 *
 * Creates the initial SUPERADMIN account from the ADMIN_EMAIL and
 * ADMIN_INITIAL_PASSWORD environment variables plus its FREE subscription.
 * Refuses to run without both variables — credentials are never hardcoded.
 *
 * Run with: npm run seed   (or: npx prisma db seed)
 */
import { PrismaClient } from '@prisma/client';
import bcrypt from 'bcryptjs';

const prisma = new PrismaClient();

async function main(): Promise<void> {
  const email = process.env.ADMIN_EMAIL?.trim().toLowerCase() ?? '';
  const password = process.env.ADMIN_INITIAL_PASSWORD ?? '';

  if (!email || !password) {
    console.error(
      '[seed] Refusing to run: ADMIN_EMAIL and ADMIN_INITIAL_PASSWORD must be set in the environment.\n' +
        '[seed] Copy .env.example to .env, fill both values, then run `npm run seed` again.',
    );
    process.exit(1);
  }

  if (password.length < 8) {
    console.error('[seed] Refusing to run: ADMIN_INITIAL_PASSWORD must be at least 8 characters.');
    process.exit(1);
  }

  const passwordHash = await bcrypt.hash(password, 10);

  const user = await prisma.user.upsert({
    where: { email },
    update: { passwordHash, role: 'SUPERADMIN' },
    create: {
      email,
      passwordHash,
      name: 'MENUCHI Admin',
      role: 'SUPERADMIN',
    },
  });

  const now = new Date();
  await prisma.subscription.upsert({
    where: { userId: user.id },
    update: {},
    create: {
      userId: user.id,
      plan: 'FREE',
      status: 'ACTIVE',
      currentPeriodStart: now,
    },
  });

  console.log(`[seed] Superadmin ready: ${user.email} (role=SUPERADMIN, subscription=FREE)`);
}

main()
  .then(() => prisma.$disconnect())
  .catch(async (error) => {
    console.error('[seed] Failed:', error);
    await prisma.$disconnect().catch(() => undefined);
    process.exit(1);
  });

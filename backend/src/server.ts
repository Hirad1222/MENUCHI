import type { Server } from 'node:http';
import { buildApp } from './app';
import { config } from './config/env';
import { logger } from './lib/logger';
import { prisma } from './lib/prisma';

/**
 * Entrypoint: boot the HTTP server and shut down gracefully on SIGTERM/SIGINT
 * (docker compose stop, systemd restarts, SIGKILL-avoiding deploys). In-flight
 * requests get 10 seconds to finish before the process exits anyway.
 */

const app = buildApp();
const server: Server = app.listen(config.port, () => {
  logger.info(
    { port: config.port, env: config.nodeEnv, sandbox: config.paymentsSandbox },
    'MENUCHI backend listening',
  );
});

let shuttingDown = false;

async function shutdown(signal: string): Promise<void> {
  if (shuttingDown) return;
  shuttingDown = true;
  logger.info({ signal }, 'Shutdown signal received, closing server');

  const forceExit = setTimeout(() => {
    logger.warn('Graceful shutdown timed out, forcing exit');
    process.exit(1);
  }, 10_000);
  forceExit.unref();

  server.closeIdleConnections?.();

  server.close(async () => {
    try {
      await prisma.$disconnect();
    } catch (error) {
      logger.error({ error }, 'Prisma disconnect failed during shutdown');
    }
    clearTimeout(forceExit);
    process.exit(0);
  });
}

process.on('SIGTERM', () => void shutdown('SIGTERM'));
process.on('SIGINT', () => void shutdown('SIGINT'));

process.on('unhandledRejection', (reason) => {
  logger.error({ reason }, 'Unhandled promise rejection');
});

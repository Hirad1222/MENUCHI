import pino from 'pino';
import { config } from '../config/env';

/**
 * Shared pino logger. Tests run with level "silent" so vitest output stays
 * readable; development logs debug and up, production logs info and up.
 */
export const logger = pino({
  level: config.isTest ? 'silent' : config.nodeEnv === 'production' ? 'info' : 'debug',
  base: { service: 'menuchi-backend' },
  redact: {
    paths: ['req.headers.authorization', 'req.headers["x-menuchi-signature"]', '*.password', '*.passwordHash'],
    censor: '[REDACTED]',
  },
});

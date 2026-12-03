import tls from 'node:tls';

/**
 * Real TLS inspection for custom domains: connects to hostname:443 with SNI,
 * reads the peer certificate and reports validity/issuer. Never throws —
 * failures are reported through the `error` field so callers can surface an
 * honest status instead of a fake success.
 */

export interface TlsInfo {
  reachable: boolean;
  validUntil: string | null;
  issuer: string | null;
  error: string | null;
}

export type TlsChecker = (hostname: string) => Promise<TlsInfo>;

const TLS_PORT = 443;
const TLS_TIMEOUT_MS = 4000;

export function checkTls(hostname: string): Promise<TlsInfo> {
  return new Promise<TlsInfo>((resolve) => {
    let settled = false;

    const finish = (info: TlsInfo) => {
      if (settled) return;
      settled = true;
      socket.destroy();
      resolve(info);
    };

    const socket = tls.connect({
      host: hostname,
      port: TLS_PORT,
      servername: hostname,
      timeout: TLS_TIMEOUT_MS,
      rejectUnauthorized: false, // we report validity ourselves instead of failing hard
    });

    socket.on('secureConnect', () => {
      const cert = socket.getPeerCertificate();
      if (!cert || Object.keys(cert).length === 0) {
        finish({ reachable: true, validUntil: null, issuer: null, error: 'No certificate presented' });
        return;
      }
      const validUntil = typeof cert.valid_to === 'string' ? cert.valid_to : null;
      const issuerO = cert.issuer && typeof cert.issuer === 'object' ? (cert.issuer.O ?? null) : null;
      finish({
        reachable: true,
        validUntil,
        issuer: typeof issuerO === 'string' ? issuerO : null,
        error: null,
      });
    });

    socket.on('timeout', () => {
      finish({
        reachable: false,
        validUntil: null,
        issuer: null,
        error: `TLS connection to ${hostname}:${TLS_PORT} timed out after ${TLS_TIMEOUT_MS}ms`,
      });
    });

    socket.on('error', (err: Error) => {
      finish({
        reachable: false,
        validUntil: null,
        issuer: null,
        error: err.message,
      });
    });
  });
}

export const defaultTlsChecker: TlsChecker = checkTls;

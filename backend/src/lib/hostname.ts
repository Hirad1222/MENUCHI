/**
 * Hostname validation for the custom-domain feature.
 *
 * Only real DNS hostnames are accepted (lowercase, dot-separated labels, a
 * proper alphabetic TLD, max 253 chars, label max 63 chars). Unicode domains
 * must be provided in punycode form (xn--...) and are kept as-is — the server
 * never silently converts encodings.
 */

const HOSTNAME_PATTERN =
  /^(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/;

export function isHostnameValid(hostname: string): boolean {
  return HOSTNAME_PATTERN.test(hostname);
}

/**
 * Normalize user-provided hostnames: trim, lowercase, strip a single trailing
 * dot. Returns an empty string when the input is not a string (e.g. an array
 * sent as `host[]=x`).
 */
export function normalizeHostname(raw: unknown): string {
  if (typeof raw !== 'string') return '';
  return raw.trim().toLowerCase().replace(/\.$/, '');
}

export function isLocalHostname(hostname: string): boolean {
  return (
    hostname === 'localhost' ||
    hostname === '127.0.0.1' ||
    hostname === '0.0.0.0' ||
    hostname === '::1' ||
    hostname.endsWith('.localhost') ||
    hostname.endsWith('.local') ||
    // Bare IPv4/IPv6 literals are not routable menu hosts.
    /^\d{1,3}(\.\d{1,3}){3}$/.test(hostname)
  );
}

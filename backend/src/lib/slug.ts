/**
 * Slug helpers for menu public URLs.
 *
 * `isSlugValid` is the canonical slug format:
 *   ^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$
 * i.e. lowercase letters/digits, internal hyphens only, 1-64 chars.
 */

export const SLUG_PATTERN = /^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$/;

export function isSlugValid(slug: string): boolean {
  return SLUG_PATTERN.test(slug);
}

const MAX_SLUG_LENGTH = 64;

/**
 * Convert an arbitrary menu name into a slug candidate: lowercase, spaces and
 * underscores become hyphens, everything outside [a-z0-9-] is dropped and
 * runs of hyphens collapse. Non-Latin names (e.g. Persian) produce an empty
 * string, for which the caller falls back to "menu".
 */
export function slugify(name: string): string {
  return name
    .toLowerCase()
    .trim()
    .replace(/[\s_]+/g, '-')
    .replace(/[^a-z0-9-]/g, '')
    .replace(/-{2,}/g, '-')
    .replace(/^-+|-+$/g, '');
}

/**
 * Produce a slug candidate for a menu name, short enough that a numeric
 * suffix ("-2", "-12", ...) plus separator always fits within 64 chars.
 */
export function slugCandidate(name: string): string {
  const base = slugify(name) || 'menu';
  return base.slice(0, MAX_SLUG_LENGTH - 8);
}

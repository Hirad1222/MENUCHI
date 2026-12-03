import { prisma } from '../../lib/prisma';
import { notFound } from '../../lib/errors';
import { slugCandidate, isSlugValid } from '../../lib/slug';
import { conflict, badRequest } from '../../lib/errors';
import { randomToken } from '../../lib/crypto';
import type { Menu, Business } from '@prisma/client';

/**
 * Shared menu access helpers: every menu-scoped module (menus, categories,
 * products, domains, analytics) resolves ownership through these functions.
 */

export type MenuWithBusiness = Menu & { business: Business };

/**
 * Load a menu the given user owns (via its business). Other users' menus are
 * indistinguishable from nonexistent ones (404) — no existence leak.
 */
export async function getOwnedMenu(menuId: string, userId: string): Promise<MenuWithBusiness> {
  const menu = await prisma.menu.findUnique({
    where: { id: menuId },
    include: { business: true },
  });
  if (!menu || menu.business.ownerId !== userId) {
    throw notFound('Menu not found');
  }
  return menu;
}

/**
 * Resolve a unique public slug for a menu name: slugify + numeric suffix
 * ("-2", "-3", ...) while collisions exist, capped by a random fallback.
 */
export async function generateUniqueSlug(name: string): Promise<string> {
  const base = slugCandidate(name);
  let candidate = base;
  for (let n = 2; n <= 200; n += 1) {
    const existing = await prisma.menu.findUnique({ where: { slug: candidate } });
    if (!existing) {
      return candidate;
    }
    candidate = `${base}-${n}`;
  }
  // Extremely unlikely: fall back to an unguessable suffix.
  return `${base}-${randomToken(4)}`.slice(0, 64);
}

export interface CreateMenuInput {
  businessId: string;
  name: string;
  slug?: string;
  description?: string;
}

export async function createMenu(userId: string, input: CreateMenuInput): Promise<Menu> {
  const business = await prisma.business.findUnique({ where: { id: input.businessId } });
  if (!business || business.ownerId !== userId) {
    throw notFound('Business not found');
  }

  let slug: string;
  if (input.slug !== undefined) {
    const requested = input.slug.trim();
    if (!isSlugValid(requested)) {
      throw badRequest(
        'slug must match ^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$ (lowercase letters, digits and hyphens)',
      );
    }
    const existing = await prisma.menu.findUnique({ where: { slug: requested } });
    if (existing) {
      throw conflict('Slug already in use', 'SLUG_TAKEN');
    }
    slug = requested;
  } else {
    slug = await generateUniqueSlug(input.name);
  }

  return prisma.menu.create({
    data: {
      businessId: business.id,
      name: input.name,
      slug,
      description: input.description,
    },
  });
}

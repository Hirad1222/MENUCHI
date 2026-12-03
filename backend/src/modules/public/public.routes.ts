import { Router } from 'express';
import { prisma } from '../../lib/prisma';
import { notFound } from '../../lib/errors';
import { asyncHandler } from '../../lib/asyncHandler';
import { renderMenuPage, renderMenuNotFoundPage } from './renderer';
import { normalizeHostname, isLocalHostname } from '../../lib/hostname';
import type { Menu, Business, Category, Product } from '@prisma/client';

export type MenuWithRelations = Menu & {
  business: Business;
  categories: Category[];
  products: Product[];
};

const MENU_INCLUDE = {
  business: true,
  categories: { orderBy: { displayOrder: 'asc' as const } },
  products: { orderBy: { displayOrder: 'asc' as const } },
};

/** Public JSON projection of a published menu (business + categories + products). */
export function serializePublicMenu(menu: MenuWithRelations) {
  const productProjection = (product: Product) => ({
    id: product.id,
    name: product.name,
    description: product.description,
    price: product.price,
    imageUrl: product.imageUrl,
    isAvailable: product.isAvailable,
    isFeatured: product.isFeatured,
    displayOrder: product.displayOrder,
  });

  const categories = menu.categories.map((category) => ({
    id: category.id,
    name: category.name,
    description: category.description,
    displayOrder: category.displayOrder,
    products: menu.products
      .filter((product) => product.categoryId === category.id)
      .map(productProjection),
  }));

  const unassigned = menu.products
    .filter((product) => product.categoryId === null)
    .map(productProjection);

  return {
    menu: {
      id: menu.id,
      name: menu.name,
      slug: menu.slug,
      description: menu.description,
      isPublished: menu.isPublished,
      publishedAt: menu.publishedAt,
      updatedAt: menu.updatedAt,
    },
    business: {
      id: menu.business.id,
      name: menu.business.name,
      description: menu.business.description,
      phone: menu.business.phone,
      address: menu.business.address,
      instagram: menu.business.instagram,
      telegram: menu.business.telegram,
      website: menu.business.website,
      openingHours: menu.business.openingHours,
      locale: menu.business.locale,
      currencyCode: menu.business.currencyCode,
    },
    categories,
    unassignedProducts: unassigned,
  };
}

export function createPublicApiRouter(): Router {
  const router = Router();

  // GET /api/public/:slug — public JSON of a published menu.
  router.get(
    '/public/:slug',
    asyncHandler(async (req, res) => {
      const menu = await prisma.menu.findUnique({
        where: { slug: req.params.slug },
        include: MENU_INCLUDE,
      });
      if (!menu || !menu.isPublished) {
        throw notFound('Menu not found');
      }
      res.json(serializePublicMenu(menu as MenuWithRelations));
    }),
  );

  return router;
}

/**
 * GET /public/:slug — server-rendered HTML menu page with HOST-BASED ROUTING:
 * the request host is looked up first (VERIFIED + active custom domain) and,
 * when it matches, that domain's menu is served regardless of the slug in the
 * URL. Behind a reverse proxy, *.menus.example.com and custom domains must
 * resolve to this server (see backend/README.md).
 */
export async function publicHtmlHandler(req: import('express').Request, res: import('express').Response): Promise<void> {
  const host = normalizeHostname(req.hostname);

  let menu: MenuWithRelations | null = null;

  if (host && !isLocalHostname(host)) {
    const domain = await prisma.domain.findFirst({
      where: { hostname: host, status: 'VERIFIED', isActive: true },
      include: {
        menu: {
          include: MENU_INCLUDE,
        },
      },
    });
    if (domain && domain.menu.isPublished) {
      menu = domain.menu as MenuWithRelations;
    }
  }

  if (!menu) {
    const slug = typeof req.params.slug === 'string' ? req.params.slug : '';
    const bySlug = await prisma.menu.findUnique({
      where: { slug },
      include: MENU_INCLUDE,
    });
    if (bySlug && bySlug.isPublished) {
      menu = bySlug as MenuWithRelations;
    }
  }

  if (!menu) {
    res.status(404).type('html').send(renderMenuNotFoundPage());
    return;
  }

  res.status(200).type('html').send(renderMenuPage({ menu, business: menu.business, categories: menu.categories, products: menu.products }));
}

export { renderMenuNotFoundPage };

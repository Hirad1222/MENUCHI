import { Router } from 'express';
import { prisma } from '../../lib/prisma';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { badRequest, notFound } from '../../lib/errors';
import { getOwnedMenu } from '../menus/menus.service';
import { createProductSchema, updateProductSchema } from './schemas';

/** Ensure a categoryId (when provided and non-null) belongs to the same menu. */
async function assertCategoryInMenu(menuId: string, categoryId: string | null | undefined): Promise<void> {
  if (categoryId === undefined || categoryId === null) {
    return;
  }
  const category = await prisma.category.findUnique({ where: { id: categoryId } });
  if (!category || category.menuId !== menuId) {
    throw badRequest('categoryId does not belong to this menu');
  }
}

export function createProductsRouter(): Router {
  const router = Router();
  // Auth is scoped to this router's two path prefixes so it never leaks onto
  // other /api routes that fall through to this router.
  router.use('/menus', authRequired);
  router.use('/products', authRequired);

  router.post(
    '/menus/:menuId/products',
    validate(createProductSchema, 'body'),
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.menuId, req.user!.id);
      const data = req.body as Omit<createProductInput, never>;
      await assertCategoryInMenu(menu.id, data.categoryId);
      const product = await prisma.product.create({
        data: {
          menuId: menu.id,
          name: data.name,
          description: data.description,
          price: data.price,
          categoryId: data.categoryId ?? null,
          imageUrl: data.imageUrl,
          isAvailable: data.isAvailable ?? true,
          isFeatured: data.isFeatured ?? false,
          displayOrder: data.displayOrder ?? 0,
        },
      });
      res.status(201).json(product);
    }),
  );

  router.put(
    '/products/:id',
    validate(updateProductSchema, 'body'),
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const product = await prisma.product.findUnique({
        where: { id: req.params.id },
        include: { menu: { include: { business: true } } },
      });
      if (!product || product.menu.business.ownerId !== userId) {
        throw notFound('Product not found');
      }
      const data = req.body as updateProductInput;
      await assertCategoryInMenu(product.menuId, data.categoryId);
      const updated = await prisma.product.update({ where: { id: product.id }, data });
      res.json(updated);
    }),
  );

  router.delete(
    '/products/:id',
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const product = await prisma.product.findUnique({
        where: { id: req.params.id },
        include: { menu: { include: { business: true } } },
      });
      if (!product || product.menu.business.ownerId !== userId) {
        throw notFound('Product not found');
      }
      await prisma.product.delete({ where: { id: product.id } });
      res.json({ ok: true, id: product.id });
    }),
  );

  return router;
}

type createProductInput = {
  name: string;
  description?: string;
  price?: number;
  categoryId?: string;
  imageUrl?: string;
  isAvailable?: boolean;
  isFeatured?: boolean;
  displayOrder?: number;
};

type updateProductInput = {
  name?: string;
  description?: string | null;
  price?: number | null;
  categoryId?: string | null;
  imageUrl?: string | null;
  isAvailable?: boolean;
  isFeatured?: boolean;
  displayOrder?: number;
};

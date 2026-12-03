import { Router } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { getOwnedMenu } from '../menus/menus.service';
import { getOwnedCategory, assertCategoryNameFree } from './categories.service';

const displayOrder = z.coerce.number().int().min(0).max(100000);

const createCategorySchema = z.object({
  name: z.string().trim().min(1, 'Name is required').max(120),
  description: z.string().trim().max(1000).optional(),
  displayOrder: displayOrder.optional(),
});

const updateCategorySchema = z.object({
  name: z.string().trim().min(1).max(120).optional(),
  description: z.string().trim().max(1000).optional(),
  displayOrder: displayOrder.optional(),
});

export function createCategoriesRouter(): Router {
  const router = Router();
  // Auth is scoped to this router's two path prefixes so it never leaks onto
  // other /api routes that fall through to this router.
  router.use('/menus', authRequired);
  router.use('/categories', authRequired);

  router.post(
    '/menus/:menuId/categories',
    validate(createCategorySchema, 'body'),
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.menuId, req.user!.id);
      const data = req.body as z.infer<typeof createCategorySchema>;
      await assertCategoryNameFree(menu.id, data.name);
      const category = await prisma.category.create({
        data: {
          menuId: menu.id,
          name: data.name,
          description: data.description,
          displayOrder: data.displayOrder ?? 0,
        },
      });
      res.status(201).json(category);
    }),
  );

  router.put(
    '/categories/:id',
    validate(updateCategorySchema, 'body'),
    asyncHandler(async (req, res) => {
      const category = await getOwnedCategory(req.params.id, req.user!.id);
      const data = req.body as z.infer<typeof updateCategorySchema>;
      if (data.name !== undefined && data.name !== category.name) {
        await assertCategoryNameFree(category.menuId, data.name, category.id);
      }
      const updated = await prisma.category.update({ where: { id: category.id }, data });
      res.json(updated);
    }),
  );

  router.delete(
    '/categories/:id',
    asyncHandler(async (req, res) => {
      const category = await getOwnedCategory(req.params.id, req.user!.id);
      // Products keep existing with categoryId set to NULL (onDelete: SetNull).
      await prisma.category.delete({ where: { id: category.id } });
      res.json({ ok: true, id: category.id });
    }),
  );

  return router;
}

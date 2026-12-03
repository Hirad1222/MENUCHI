import { prisma } from '../../lib/prisma';
import { notFound, conflict } from '../../lib/errors';
import type { Category, Menu } from '@prisma/client';

export type CategoryWithMenu = Category & { menu: Menu };

/** Load a category the given user owns (via category -> menu -> business). */
export async function getOwnedCategory(categoryId: string, userId: string): Promise<CategoryWithMenu> {
  const category = await prisma.category.findUnique({
    where: { id: categoryId },
    include: { menu: { include: { business: true } } },
  });
  if (!category || category.menu.business.ownerId !== userId) {
    throw notFound('Category not found');
  }
  return category;
}

/** Reject duplicate category names within the same menu (unique per schema). */
export async function assertCategoryNameFree(menuId: string, name: string, exceptId?: string): Promise<void> {
  const duplicate = await prisma.category.findFirst({ where: { menuId, name } });
  if (duplicate && duplicate.id !== exceptId) {
    throw conflict('A category with this name already exists in this menu', 'CATEGORY_NAME_TAKEN');
  }
}

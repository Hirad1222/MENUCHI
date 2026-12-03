import { z } from 'zod';

/**
 * Zod schemas for products. Exported separately so unit tests (validation)
 * and the admin panel docs can consume them without importing the router.
 */

const price = z.coerce.number().int('price must be an integer number of whole currency units').min(0);

export const createProductSchema = z.object({
  name: z.string().trim().min(1, 'Name is required').max(160),
  description: z.string().trim().max(2000).optional(),
  price: price.optional(),
  categoryId: z.string().min(1).optional(),
  imageUrl: z.string().trim().max(1000).optional(),
  isAvailable: z.boolean().optional(),
  isFeatured: z.boolean().optional(),
  displayOrder: z.coerce.number().int().min(0).max(100000).optional(),
});

export const updateProductSchema = z.object({
  name: z.string().trim().min(1).max(160).optional(),
  description: z.string().trim().max(2000).nullable().optional(),
  price: price.nullable().optional(),
  categoryId: z.string().min(1).nullable().optional(),
  imageUrl: z.string().trim().max(1000).nullable().optional(),
  isAvailable: z.boolean().optional(),
  isFeatured: z.boolean().optional(),
  displayOrder: z.coerce.number().int().min(0).max(100000).optional(),
});

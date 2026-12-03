import { Router } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { notFound } from '../../lib/errors';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';

const currencyCode = z
  .string()
  .trim()
  .regex(/^[A-Z]{3}$/, 'currencyCode must be a 3-letter ISO 4217 code');

const businessBaseSchema = z.object({
  name: z.string().trim().min(1, 'Name is required').max(120),
  description: z.string().trim().max(2000).optional(),
  phone: z.string().trim().max(40).optional(),
  address: z.string().trim().max(500).optional(),
  instagram: z.string().trim().max(100).optional(),
  telegram: z.string().trim().max(100).optional(),
  website: z.string().trim().max(300).optional(),
  openingHours: z.string().trim().max(2000).optional(),
  currencyCode: currencyCode.optional(),
});

const createBusinessSchema = businessBaseSchema;
const updateBusinessSchema = businessBaseSchema.partial();

export function createBusinessesRouter(): Router {
  const router = Router();
  router.use(authRequired);

  router.post(
    '/',
    validate(createBusinessSchema, 'body'),
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const data = req.body as z.infer<typeof createBusinessSchema>;
      const business = await prisma.business.create({
        data: { ...data, ownerId: userId },
      });
      res.status(201).json(business);
    }),
  );

  router.get(
    '/',
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const businesses = await prisma.business.findMany({
        where: { ownerId: userId },
        orderBy: { createdAt: 'desc' },
      });
      res.json({ data: businesses });
    }),
  );

  router.get(
    '/:id',
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const business = await prisma.business.findUnique({ where: { id: req.params.id } });
      if (!business || business.ownerId !== userId) {
        throw notFound('Business not found');
      }
      res.json(business);
    }),
  );

  router.put(
    '/:id',
    validate(updateBusinessSchema, 'body'),
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const data = req.body as z.infer<typeof updateBusinessSchema>;
      const existing = await prisma.business.findUnique({ where: { id: req.params.id } });
      if (!existing || existing.ownerId !== userId) {
        throw notFound('Business not found');
      }
      const business = await prisma.business.update({
        where: { id: existing.id },
        data,
      });
      res.json(business);
    }),
  );

  return router;
}

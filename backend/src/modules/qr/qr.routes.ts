import { Router } from 'express';
import { z } from 'zod';
import QRCode from 'qrcode';
import { asyncHandler } from '../../lib/asyncHandler';
import { badRequest } from '../../lib/errors';

/**
 * GET /api/qr?data=...&size=... — public SVG QR generator (used by the app
 * and admin panel to produce printable menu QR codes). Input is validated
 * here rather than by the shared validate middleware because this endpoint
 * answers 400 (BAD_REQUEST) on bad input instead of 422.
 */

const qrQuerySchema = z.object({
  data: z.string().min(1, 'data is required').max(512, 'data must be at most 512 characters'),
  size: z.coerce.number().int().min(32).max(1000).optional(),
});

export function createQrRouter(): Router {
  const router = Router();

  router.get(
    '/qr',
    asyncHandler(async (req, res) => {
      const parsed = qrQuerySchema.safeParse(req.query);
      if (!parsed.success) {
        throw badRequest(
          'Invalid QR parameters: "data" (1-512 characters) is required and "size" must be an integer between 32 and 1000',
        );
      }
      const svg = await QRCode.toString(parsed.data.data, {
        type: 'svg',
        width: parsed.data.size ?? 256,
        margin: 2,
        errorCorrectionLevel: 'M',
      });
      res.status(200).type('image/svg+xml').send(svg);
    }),
  );

  return router;
}

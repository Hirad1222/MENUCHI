import { z } from 'zod';

/**
 * Validation schemas for the APK builder API.
 *
 * The Android app renders its own self-contained menu HTML (images embedded as
 * data: URIs) and posts it here together with the desired app name and an
 * optional launcher icon. Limits keep every request below ~11 MB so the
 * route-level 12 MB JSON body limit holds.
 */

const HTML_LIMIT = 6_000_000; // 6 MB per theme variant
const ICON_LIMIT = 600_000; // 600 KB decoded

/** Accepts a base64 payload, optionally wrapped in a data: URI prefix. */
const base64Image = z
  .string()
  .max(ICON_LIMIT * 2)
  .superRefine((value, ctx) => {
    const body = value.startsWith('data:') ? value.slice(value.indexOf(',') + 1) : value;
    if (value.startsWith('data:') && !/^data:image\/(png|jpeg|jpg|webp);base64,/.test(value)) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: 'Icon must be a PNG, JPEG or WebP data URI' });
      return;
    }
    if (!/^[A-Za-z0-9+/=\s]+$/.test(body)) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: 'Icon must be base64 encoded' });
      return;
    }
    const decoded = Buffer.from(body.replace(/\s+/g, ''), 'base64');
    if (decoded.length === 0) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: 'Icon is empty' });
      return;
    }
    if (decoded.length > ICON_LIMIT) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: `Icon is larger than ${ICON_LIMIT} bytes` });
    }
  });

const menuHtml = z
  .string()
  .min(64, 'Menu HTML looks truncated')
  .max(HTML_LIMIT, `Menu HTML is larger than ${HTML_LIMIT} bytes`)
  .superRefine((value, ctx) => {
    const head = value.slice(0, 512).toLowerCase();
    if (!head.includes('<!doctype html') && !head.includes('<html')) {
      ctx.addIssue({ code: z.ZodIssueCode.custom, message: 'Menu HTML must be a full HTML document' });
    }
  });

export const createApkBuildSchema = z.object({
  /** Launcher label and in-app title. XML/HTML-escaped everywhere it is used. */
  appName: z.string().trim().min(1, 'App name is required').max(40, 'App name must be 40 characters or fewer'),
  /** Self-contained menu HTML, light variant (required). */
  menuHtmlLight: menuHtml,
  /** Self-contained menu HTML, dark variant (optional; falls back to light). */
  menuHtmlDark: menuHtml.optional(),
  /** Optional square launcher icon (PNG/JPEG/WebP). */
  iconBase64: base64Image.optional(),
  /** Client-reported UI language of the wrapper (fa/en); defaults to fa. */
  locale: z.enum(['fa', 'en']).default('fa'),
});

export type CreateApkBuildInput = z.infer<typeof createApkBuildSchema>;

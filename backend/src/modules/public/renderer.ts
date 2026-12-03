import type { Menu, Business, Category, Product } from '@prisma/client';
import type { MenuWithRelations } from './public.routes';

/**
 * Server-rendered standalone menu page. Absolutely no external resources:
 * inline CSS + inline JS only, so the page works on any custom domain with
 * zero dependencies and no CDN round-trips.
 *
 * Features:
 *  - SEO meta + Open Graph tags + JSON-LD (Restaurant / Menu / MenuSection /
 *    MenuItem) for rich search results.
 *  - data-theme dark/light with a toggle button (persisted in localStorage).
 *  - dir="rtl" lang="fa" by default (MENUCHI's primary audience); LTR for
 *    latin locales.
 *  - Persian digits for prices when the business locale is Persian.
 *  - Sold-out and featured products get distinct, accessible styling.
 */

interface RenderInput {
  menu: MenuWithRelations;
  business: Business;
  categories: Category[];
  products: Product[];
}

const PERSIAN_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

function escapeHtml(value: string | null | undefined): string {
  if (value === null || value === undefined) return '';
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function escapeAttr(value: string): string {
  return escapeHtml(value);
}

/** Convert latin digits to Persian digits (used when locale is fa). */
export function toPersianDigits(input: string): string {
  return input.replace(/\d/g, (digit) => PERSIAN_DIGITS[Number(digit)]);
}

function formatGrouped(numberValue: number): string {
  return String(numberValue).replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

/** Human price: thousand-separated digits (Persian when locale is fa). */
export function formatPrice(price: number, persian: boolean): string {
  const grouped = formatGrouped(price);
  return persian ? toPersianDigits(grouped) : grouped;
}

function isRtl(locale: string): boolean {
  return ['fa', 'ar', 'he', 'ur', 'ps'].includes(locale);
}

function themeToggleScript(): string {
  return `(function(){
  var root = document.documentElement;
  try {
    var saved = localStorage.getItem('menuchi-theme');
    if (saved === 'light' || saved === 'dark') root.setAttribute('data-theme', saved);
  } catch (e) { /* storage unavailable */ }
  var btn = document.getElementById('theme-toggle');
  if (btn) {
    btn.addEventListener('click', function () {
      var next = root.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
      root.setAttribute('data-theme', next);
      try { localStorage.setItem('menuchi-theme', next); } catch (e) { /* ignore */ }
    });
  }
})();`;
}

function buildJsonLd(input: RenderInput): string {
  const { menu, business, categories, products } = input;
  const sections = categories.map((category) => ({
    '@type': 'MenuSection',
    name: category.name,
    description: category.description ?? undefined,
    hasMenuItem: products
      .filter((product) => product.categoryId === category.id)
      .map((product) => ({
        '@type': 'MenuItem',
        name: product.name,
        description: product.description ?? undefined,
        ...(product.price !== null
          ? { offers: { '@type': 'Offer', price: product.price, priceCurrency: business.currencyCode } }
          : {}),
      })),
  }));

  const unassignedItems = products
    .filter((product) => product.categoryId === null)
    .map((product) => ({
      '@type': 'MenuItem',
      name: product.name,
      description: product.description ?? undefined,
      ...(product.price !== null
        ? { offers: { '@type': 'Offer', price: product.price, priceCurrency: business.currencyCode } }
        : {}),
    }));

  const jsonObject = {
    '@context': 'https://schema.org',
    '@type': 'Restaurant',
    name: business.name,
    description: business.description ?? undefined,
    telephone: business.phone ?? undefined,
    hasMenu: {
      '@type': 'Menu',
      name: menu.name,
      hasMenuSection: [...sections, ...(unassignedItems.length > 0 ? [{ '@type': 'MenuSection', name: menu.name, hasMenuItem: unassignedItems }] : [])],
    },
  };

  return JSON.stringify(jsonObject).replace(/</g, '\\u003c');
}

function renderProductCard(product: Product, persian: boolean, currencyLabel: string): string {
  const soldOut = !product.isAvailable;
  const classes = ['product', soldOut ? 'sold-out' : '', product.isFeatured ? 'featured' : '']
    .filter((entry) => entry !== '')
    .join(' ');
  const priceHtml =
    product.price !== null
      ? `<span class="price">${escapeHtml(formatPrice(product.price, persian))} <small>${escapeHtml(currencyLabel)}</small></span>`
      : '';
  const badges = [
    product.isFeatured ? '<span class="badge featured-badge">★ پیشنهاد ویژه</span>' : '',
    soldOut ? '<span class="badge soldout-badge">ناموجود</span>' : '',
  ]
    .filter((badge) => badge !== '')
    .join('');

  return `<article class="${classes}">
  <div class="product-head">
    <h3>${escapeHtml(product.name)}</h3>
    ${priceHtml}
  </div>
  ${badges !== '' ? `<div class="badges">${badges}</div>` : ''}
  ${product.description ? `<p class="product-desc">${escapeHtml(product.description)}</p>` : ''}
</article>`;
}

/**
 * Render the full standalone HTML menu page for a published menu.
 */
export function renderMenuPage(input: RenderInput): string {
  const { menu, business, categories, products } = input;
  const locale = business.locale || 'fa';
  const rtl = isRtl(locale);
  const persian = locale === 'fa';
  const currencyLabel = business.currencyCode === 'IRR' ? (persian ? 'ریال' : 'IRR') : escapeHtml(business.currencyCode);

  const description =
    menu.description ?? business.description ?? (persian ? 'منوی دیجیتال' : 'Digital menu');

  const sectionsHtml = categories
    .map((category) => {
      const items = products.filter((product) => product.categoryId === category.id);
      if (items.length === 0) return '';
      return `<section class="category">
  <h2>${escapeHtml(category.name)}</h2>
  ${category.description ? `<p class="category-desc">${escapeHtml(category.description)}</p>` : ''}
  <div class="products">${items.map((product) => renderProductCard(product, persian, currencyLabel)).join('\n')}</div>
</section>`;
    })
    .filter((section) => section !== '')
    .join('\n');

  const unassigned = products.filter((product) => product.categoryId === null);
  const unassignedHtml =
    unassigned.length > 0
      ? `<section class="category">
  <h2>${persian ? 'سایر موارد' : 'Other items'}</h2>
  <div class="products">${unassigned.map((product) => renderProductCard(product, persian, currencyLabel)).join('\n')}</div>
</section>`
      : '';

  const title = `${business.name} — ${menu.name}`;

  return `<!doctype html>
<html lang="${escapeAttr(locale)}" dir="${rtl ? 'rtl' : 'ltr'}" data-theme="dark">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escapeHtml(title)}</title>
<meta name="description" content="${escapeAttr(description.slice(0, 300))}">
<meta property="og:title" content="${escapeHtml(title)}">
<meta property="og:description" content="${escapeAttr(description.slice(0, 300))}">
<meta property="og:type" content="website">
<meta property="og:site_name" content="${escapeHtml(business.name)}">
<meta name="twitter:card" content="summary">
<style>
:root[data-theme="dark"]{--bg:#0f172a;--card:#1e293b;--text:#e2e8f0;--muted:#94a3b8;--border:#334155;--accent:#f59e0b;--featured:#78350f}
:root[data-theme="light"]{--bg:#f8fafc;--card:#ffffff;--text:#0f172a;--muted:#64748b;--border:#e2e8f0;--accent:#d97706;--featured:#fef3c7}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--text);font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;line-height:1.6;transition:background .2s,color .2s}
.wrap{max-width:760px;margin:0 auto;padding:24px 16px 64px}
.topbar{display:flex;justify-content:space-between;align-items:center;gap:12px}
.brand{font-weight:800;letter-spacing:.02em;color:var(--muted);font-size:14px}
#theme-toggle{background:var(--card);border:1px solid var(--border);color:var(--text);border-radius:8px;padding:8px 12px;cursor:pointer;font-size:14px}
header.hero{margin:24px 0 8px}
h1{font-size:28px;margin:0 0 6px}
.business-name{color:var(--accent);font-weight:700;font-size:15px;margin:0}
.hero p.desc{color:var(--muted);margin:8px 0 0;font-size:15px}
.contact{color:var(--muted);font-size:13px;margin-top:8px}
section.category{margin-top:32px}
h2{font-size:20px;margin:0 0 4px;padding-bottom:8px;border-bottom:2px solid var(--border)}
.category-desc{color:var(--muted);font-size:14px;margin:6px 0 0}
.products{display:flex;flex-direction:column;gap:12px;margin-top:14px}
.product{background:var(--card);border:1px solid var(--border);border-radius:12px;padding:14px 16px}
.product.featured{border-color:var(--accent);background:var(--featured)}
:root[data-theme="dark"] .product.featured{background:var(--card)}
.product-head{display:flex;justify-content:space-between;gap:12px;align-items:baseline}
.product h3{font-size:16px;margin:0}
.price{font-weight:700;white-space:nowrap;color:var(--accent)}
.price small{font-size:11px;color:var(--muted)}
.product-desc{color:var(--muted);font-size:14px;margin:6px 0 0}
.badges{margin-top:6px;display:flex;gap:8px;flex-wrap:wrap}
.badge{font-size:12px;padding:2px 10px;border-radius:999px;font-weight:600}
.featured-badge{background:var(--accent);color:#111827}
.soldout-badge{background:#dc2626;color:#fff}
.product.sold-out{opacity:.62}
.product.sold-out h3{text-decoration:line-through}
footer{margin-top:48px;color:var(--muted);font-size:12px;text-align:center}
</style>
</head>
<body>
<div class="wrap">
  <div class="topbar">
    <span class="brand">MENUCHI</span>
    <button id="theme-toggle" type="button" aria-label="Toggle theme">🌙 / ☀️</button>
  </div>
  <header class="hero">
    <p class="business-name">${escapeHtml(business.name)}</p>
    <h1>${escapeHtml(menu.name)}</h1>
    ${description ? `<p class="desc">${escapeHtml(description)}</p>` : ''}
    ${business.phone ? `<p class="contact">☎ ${escapeHtml(business.phone)}</p>` : ''}
    ${business.address ? `<p class="contact">📍 ${escapeHtml(business.address)}</p>` : ''}
    ${business.openingHours ? `<p class="contact">🕒 ${escapeHtml(business.openingHours)}</p>` : ''}
  </header>
  <main>
    ${sectionsHtml}
    ${unassignedHtml}
  </main>
  <footer>${persian ? 'ساخته‌شده با' : 'Powered by'} MENUCHI</footer>
</div>
<script>${themeToggleScript()}</script>
<script type="application/ld+json">${buildJsonLd(input)}</script>
</body>
</html>`;
}

/**
 * Styled standalone 404 page (Persian, RTL, theme-aware) served for unknown
 * or unpublished public menu URLs.
 */
export function renderMenuNotFoundPage(): string {
  return `<!doctype html>
<html lang="fa" dir="rtl" data-theme="dark">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>منو پیدا نشد — MENUCHI</title>
<style>
:root[data-theme="dark"] { --bg:#0f172a; --card:#1e293b; --text:#e2e8f0; --muted:#94a3b8; --border:#334155; }
:root[data-theme="light"] { --bg:#f8fafc; --card:#ffffff; --text:#0f172a; --muted:#64748b; --border:#e2e8f0; }
*{box-sizing:border-box}
body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:var(--bg);color:var(--text);
font-family:system-ui,-apple-system,"Segoe UI",Tahoma,sans-serif;transition:background .2s,color .2s}
.card{max-width:420px;margin:16px;background:var(--card);border:1px solid var(--border);border-radius:14px;padding:32px;text-align:center}
h1{font-size:22px;margin:0 0 8px}p{color:var(--muted);font-size:14px;line-height:1.7;margin:0}
.brand{display:inline-flex;gap:8px;font-weight:800;margin-bottom:16px}
</style></head>
<body><main class="card">
<div class="brand">🍽️ MENUCHI</div>
<h1>منو پیدا نشد</h1>
<p>این منو وجود ندارد یا منتشر نشده است. آدرس را بررسی کنید یا با صاحب کسب‌وکار تماس بگیرید.</p>
</main></body></html>`;
}

export type { Menu, Business, Category, Product };

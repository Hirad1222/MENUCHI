/**
 * In-memory fake of the Prisma client used by the unit test suite.
 *
 * src/lib/prisma is replaced via vi.mock in every test file with the singleton
 * exported here, so the whole suite runs WITHOUT a database. The fake exposes
 * every delegate method the services use (findUnique/findFirst/findMany/
 * count/create/update/upsert/delete/aggregate/groupBy), relation includes,
 * $transaction with a callback and a $queryRaw that evaluates the analytics
 * date_trunc aggregation over the in-memory events.
 *
 * Unique-constraint violations throw a P2002-coded error exactly like real
 * Prisma, which is what the webhook idempotency logic relies on.
 */

export interface FakeRow {
  id: string;
  createdAt: Date;
  updatedAt: Date;
  [key: string]: unknown;
}

export type ModelName =
  | 'users'
  | 'businesses'
  | 'menus'
  | 'categories'
  | 'products'
  | 'domains'
  | 'domainVerificationChallenges'
  | 'subscriptions'
  | 'payments'
  | 'webhookEvents'
  | 'menuAnalyticsEvents'
  | 'auditLogs'
  | 'apkBuilds';

export type DbState = Record<ModelName, FakeRow[]>;

const MODEL_NAMES: ModelName[] = [
  'users',
  'businesses',
  'menus',
  'categories',
  'products',
  'domains',
  'domainVerificationChallenges',
  'subscriptions',
  'payments',
  'webhookEvents',
  'menuAnalyticsEvents',
  'auditLogs',
  'apkBuilds',
];

const UNIQUE_FIELDS: Record<ModelName, string[]> = {
  users: ['id', 'email'],
  businesses: ['id'],
  menus: ['id', 'slug'],
  categories: ['id'],
  products: ['id'],
  domains: ['id', 'hostname'],
  domainVerificationChallenges: ['id'],
  subscriptions: ['id', 'userId'],
  payments: ['id', 'gatewayRef'],
  webhookEvents: ['id', 'eventRef'],
  menuAnalyticsEvents: ['id'],
  auditLogs: ['id'],
  apkBuilds: ['id'],
};

interface RelationSpec {
  model: ModelName;
  localKey: string;
  many: boolean;
}

const RELATIONS: Record<string, Record<string, RelationSpec>> = {
  user: {
    businesses: { model: 'businesses', localKey: 'ownerId', many: true },
    subscriptions: { model: 'subscriptions', localKey: 'userId', many: true },
    payments: { model: 'payments', localKey: 'userId', many: true },
    auditLogs: { model: 'auditLogs', localKey: 'actorUserId', many: true },
  },
  business: {
    owner: { model: 'users', localKey: 'ownerId', many: false },
    menus: { model: 'menus', localKey: 'businessId', many: true },
  },
  menu: {
    business: { model: 'businesses', localKey: 'businessId', many: false },
    categories: { model: 'categories', localKey: 'menuId', many: true },
    products: { model: 'products', localKey: 'menuId', many: true },
    domains: { model: 'domains', localKey: 'menuId', many: true },
    analyticsEvents: { model: 'menuAnalyticsEvents', localKey: 'menuId', many: true },
  },
  category: {
    menu: { model: 'menus', localKey: 'menuId', many: false },
    products: { model: 'products', localKey: 'categoryId', many: true },
  },
  product: {
    menu: { model: 'menus', localKey: 'menuId', many: false },
    category: { model: 'categories', localKey: 'categoryId', many: false },
  },
  domain: {
    menu: { model: 'menus', localKey: 'menuId', many: false },
    challenges: { model: 'domainVerificationChallenges', localKey: 'domainId', many: true },
  },
  subscription: {
    user: { model: 'users', localKey: 'userId', many: false },
    payments: { model: 'payments', localKey: 'subscriptionId', many: true },
  },
  payment: {
    user: { model: 'users', localKey: 'userId', many: false },
    subscription: { model: 'subscriptions', localKey: 'subscriptionId', many: false },
  },
  auditLog: {
    actor: { model: 'users', localKey: 'actorUserId', many: false },
  },
  menuAnalyticsEvents: { menu: { model: 'menus', localKey: 'menuId', many: false } },
  apkBuild: {},
};

const delegateForModel: Record<ModelName, string> = {
  users: 'user',
  businesses: 'business',
  menus: 'menu',
  categories: 'category',
  products: 'product',
  domains: 'domain',
  domainVerificationChallenges: 'domainVerificationChallenge',
  subscriptions: 'subscription',
  payments: 'payment',
  webhookEvents: 'webhookEvent',
  menuAnalyticsEvents: 'menuAnalyticsEvent',
  auditLogs: 'auditLog',
  apkBuilds: 'apkBuild',
};

// ---------------------------------------------------------------------------
// Where matching (subset of Prisma filtering used by the services)
// ---------------------------------------------------------------------------

function compareValues(actual: unknown, condition: unknown): boolean {
  if (condition !== null && typeof condition === 'object') {
    const c = condition as Record<string, unknown>;
    if ('in' in c) {
      return Array.isArray(c.in) ? (c.in as unknown[]).includes(actual) : false;
    }
    if ('not' in c) {
      const n = c.not;
      if (n === null) return actual !== null && actual !== undefined;
      if (n !== null && typeof n === 'object' && 'in' in (n as object)) {
        return !((n as { in: unknown[] }).in as unknown[]).includes(actual);
      }
      return actual !== n;
    }
    if ('gte' in c || 'gt' in c || 'lte' in c || 'lt' in c) {
      const toMs = (v: unknown): number => (v instanceof Date ? v.getTime() : typeof v === 'number' ? v : Number.NaN);
      const a = toMs(actual);
      if (Number.isNaN(a)) return false;
      if ('gte' in c && a < toMs(c.gte)) return false;
      if ('gt' in c && a <= toMs(c.gt)) return false;
      if ('lte' in c && a > toMs(c.lte)) return false;
      if ('lt' in c && a >= toMs(c.lt)) return false;
      return true;
    }
    return false; // unsupported structured condition
  }
  if (condition === null) return actual === null || actual === undefined;
  return actual === condition;
}

function matchesWhere(row: FakeRow, where: Record<string, unknown> | undefined): boolean {
  if (!where) return true;
  return Object.entries(where).every(([key, condition]) => compareValues(row[key], condition));
}

function orderByRows(rows: FakeRow[], orderBy: Record<string, unknown> | undefined): FakeRow[] {
  if (!orderBy) return rows;
  const entries = Object.entries(orderBy);
  const sorted = [...rows].sort((a, b) => {
    for (const [key, direction] of entries) {
      const av = a[key];
      const bv = b[key];
      let cmp: number;
      if (av instanceof Date && bv instanceof Date) cmp = av.getTime() - bv.getTime();
      else if (typeof av === 'number' && typeof bv === 'number') cmp = av - bv;
      else cmp = String(av ?? '').localeCompare(String(bv ?? ''));
      if (cmp !== 0) return direction === 'desc' ? -cmp : cmp;
    }
    return 0;
  });
  return sorted;
}

function uniqueConstraintError(): Error & { code: string } {
  const error = new Error('Unique constraint failed on the constraint') as Error & { code: string };
  error.code = 'P2002';
  return error;
}

function recordNotFoundError(): Error & { code: string } {
  const error = new Error('Record to update not found') as Error & { code: string };
  error.code = 'P2025';
  return error;
}

// Referential actions from prisma/schema.prisma (onDelete): emulate the
// database's ON DELETE CASCADE / SET NULL so deletes behave like real Prisma.
const CASCADE_RULES: Record<ModelName, Array<{ model: ModelName; localKey: string; behavior: 'cascade' | 'setNull' }>> = {
  users: [
    { model: 'businesses', localKey: 'ownerId', behavior: 'cascade' },
    { model: 'subscriptions', localKey: 'userId', behavior: 'cascade' },
    { model: 'payments', localKey: 'userId', behavior: 'cascade' },
    { model: 'auditLogs', localKey: 'actorUserId', behavior: 'setNull' },
  ],
  businesses: [{ model: 'menus', localKey: 'businessId', behavior: 'cascade' }],
  menus: [
    { model: 'categories', localKey: 'menuId', behavior: 'cascade' },
    { model: 'products', localKey: 'menuId', behavior: 'cascade' },
    { model: 'domains', localKey: 'menuId', behavior: 'cascade' },
    { model: 'menuAnalyticsEvents', localKey: 'menuId', behavior: 'cascade' },
  ],
  categories: [{ model: 'products', localKey: 'categoryId', behavior: 'setNull' }],
  domains: [{ model: 'domainVerificationChallenges', localKey: 'domainId', behavior: 'cascade' }],
  subscriptions: [{ model: 'payments', localKey: 'subscriptionId', behavior: 'setNull' }],
  products: [],
  payments: [],
  domainVerificationChallenges: [],
  webhookEvents: [],
  menuAnalyticsEvents: [],
  auditLogs: [],
  apkBuilds: [],
};

// ---------------------------------------------------------------------------
// Delegates
// ---------------------------------------------------------------------------

function deleteRow(state: DbState, model: ModelName, row: FakeRow): void {
  const index = state[model].indexOf(row);
  if (index >= 0) state[model].splice(index, 1);
  for (const rule of CASCADE_RULES[model]) {
    const children = state[rule.model].filter((r) => r[rule.localKey] === row.id);
    if (rule.behavior === 'cascade') {
      for (const child of children) deleteRow(state, rule.model, child);
    } else {
      for (const child of children) {
        child[rule.localKey] = null;
        child.updatedAt = new Date();
      }
    }
  }
}

interface IncludeSpec {
  include?: Record<string, unknown>;
  select?: Record<string, unknown>;
  orderBy?: Record<string, unknown>;
  [key: string]: unknown;
}

type DelegateArgs = {
  where?: Record<string, unknown>;
  data?: Record<string, unknown>;
  update?: Record<string, unknown>;
  create?: Record<string, unknown>;
  include?: Record<string, unknown>;
  orderBy?: Record<string, unknown>;
  skip?: number;
  take?: number;
};

function buildDelegates(state: DbState, counter: { value: number }) {
  function rowsOf(model: ModelName): FakeRow[] {
    return state[model];
  }

  // Schema-level column defaults (mirror of prisma/schema.prisma @default).
  // Real Prisma applies these on INSERT; the fake must do the same or rows
  // would be missing fields the services (and tests) rely on.
  const FIELD_DEFAULTS: Record<ModelName, Record<string, unknown>> = {
    users: { role: 'USER' },
    businesses: { locale: 'fa', currencyCode: 'IRR' },
    menus: { isPublished: false },
    categories: { displayOrder: 0 },
    products: { isAvailable: true, isFeatured: false, displayOrder: 0 },
    domains: { status: 'PENDING', isActive: false },
    domainVerificationChallenges: { type: 'TXT' },
    subscriptions: { plan: 'FREE', status: 'ACTIVE', cancelAtPeriodEnd: false },
    payments: { status: 'PENDING', currency: 'IRR' },
    webhookEvents: {},
    menuAnalyticsEvents: {},
    auditLogs: {},
    apkBuilds: { status: 'QUEUED', stage: 'queued', progress: 0 },
  };

  function projectRow(row: FakeRow, select: Record<string, unknown> | undefined): FakeRow {
    if (!select || Object.keys(select).length === 0) return row;
    const projected: FakeRow = { id: row.id, createdAt: row.createdAt, updatedAt: row.updatedAt } as FakeRow;
    for (const [key, flag] of Object.entries(select)) {
      if (flag === false) continue;
      projected[key] = row[key];
    }
    return projected;
  }

  const attachIncludes = (
    currentModel: ModelName,
    row: FakeRow,
    include: Record<string, unknown> | undefined,
  ): FakeRow => {
    if (!include || Object.keys(include).length === 0) return row;
    const relations = RELATIONS[delegateForModel[currentModel]] ?? {};
    const result = structuredClone(row) as FakeRow;
      for (const [name, spec] of Object.entries(include)) {
        if (spec === false || spec === undefined) continue;
        if (name === '_count') {
          const select = ((spec as IncludeSpec).select ?? {}) as Record<string, boolean>;
          const counts: Record<string, number> = {};
          for (const relName of Object.keys(select)) {
            const rel = relations[relName];
            if (!rel) continue;
            if (rel.many) {
              counts[relName] = state[rel.model].filter((r) => r[rel.localKey] === result.id).length;
            } else {
              counts[relName] = state[rel.model].some((r) => r.id === result[rel.localKey]) ? 1 : 0;
            }
          }
          result._count = counts;
          continue;
        }
        const rel = relations[name];
        if (!rel) continue;
        const specObj = typeof spec === 'object' && spec !== null ? (spec as IncludeSpec) : undefined;
        const nested = specObj ? (specObj.include ?? specObj.select ?? undefined) : undefined;
        if (rel.many) {
          const children = state[rel.model]
            .filter((r) => r[rel.localKey] === result.id)
            .map((child) => attachIncludes(rel.model, child, nested as Record<string, unknown> | undefined));
          result[name] = children;
        } else {
          const child = state[rel.model].find((r) => r.id === result[rel.localKey]);
          result[name] = child ? attachIncludes(rel.model, child, nested as Record<string, unknown> | undefined) : null;
        }
        // Honor a nested select projection on the attached relation.
        if (specObj?.select) {
          result[name] = Array.isArray(result[name])
            ? (result[name] as FakeRow[]).map((child) => projectRow(child, specObj.select as Record<string, unknown>))
            : result[name] === null
              ? null
              : projectRow(result[name] as FakeRow, specObj.select as Record<string, unknown>);
        }
      }
      return result;
  };

  function makeDelegate(model: ModelName) {
    const uniques = UNIQUE_FIELDS[model];

    const findByUnique = (where: Record<string, unknown> | undefined): FakeRow | undefined => {
      if (!where) return undefined;
      const field = uniques.find((f) => where[f] !== undefined);
      if (!field) return undefined;
      return rowsOf(model).find((row) => row[field] === where[field]);
    };

    return {
      async findUnique(args?: DelegateArgs) {
        const a = args ?? {};
        const row = findByUnique(a.where);
        if (!row) return null;
        return projectRow(attachIncludes(model, row, a.include), a.select as Record<string, unknown> | undefined);
      },

      async findFirst(args?: DelegateArgs) {
        const a = args ?? {};
        const row = rowsOf(model).find((r) => matchesWhere(r, a.where));
        if (!row) return null;
        return projectRow(attachIncludes(model, row, a.include), a.select as Record<string, unknown> | undefined);
      },

      async findMany(args?: DelegateArgs) {
        const a = args ?? {};
        let found = rowsOf(model).filter((r) => matchesWhere(r, a.where));
        found = orderByRows(found, a.orderBy);
        if (a.skip !== undefined) found = found.slice(a.skip);
        if (a.take !== undefined) found = found.slice(0, a.take);
        return found.map((r) =>
          projectRow(attachIncludes(model, r, a.include), a.select as Record<string, unknown> | undefined),
        );
      },

      async count(args?: DelegateArgs) {
        const a = args ?? {};
        return rowsOf(model).filter((r) => matchesWhere(r, a.where)).length;
      },

      async create(args?: DelegateArgs) {
        const a = args ?? {};
        const data = a.data ?? {};
        const row: FakeRow = {
          ...data,
          id: (data.id as string | undefined) ?? `${model}_${++counter.value}`,
          createdAt: (data.createdAt as Date | undefined) ?? new Date(),
          updatedAt: new Date(),
        } as FakeRow;
        // Apply schema defaults for any column the caller did not set.
        for (const [field, defaultValue] of Object.entries(FIELD_DEFAULTS[model])) {
          if (row[field] === undefined) row[field] = defaultValue;
        }
        for (const field of uniques) {
          if (row[field] !== undefined && rowsOf(model).some((r) => r[field] === row[field])) {
            throw uniqueConstraintError();
          }
        }
        rowsOf(model).push(row);
        return structuredClone(row);
      },

      async update(args?: DelegateArgs) {
        const a = args ?? {};
        const row = findByUnique(a.where);
        if (!row) throw recordNotFoundError();
        Object.assign(row, a.data ?? {}, { updatedAt: new Date() });
        return attachIncludes(model, row, a.include);
      },

      async upsert(args?: DelegateArgs) {
        const a = args ?? {};
        const row = findByUnique(a.where);
        if (row) {
          Object.assign(row, a.update ?? {}, { updatedAt: new Date() });
          return structuredClone(row);
        }
        return this.create({ data: a.create });
      },

      async delete(args?: DelegateArgs) {
        const a = args ?? {};
        const row = findByUnique(a.where);
        if (!row) throw recordNotFoundError();
        deleteRow(state, model, row);
        return structuredClone(row);
      },

      async aggregate(args?: { where?: Record<string, unknown>; _sum?: Record<string, boolean> }) {
        const a = args ?? {};
        const found = rowsOf(model).filter((r) => matchesWhere(r, a.where));
        const result: Record<string, unknown> = {};
        if (a._sum) {
          const sums: Record<string, number | null> = {};
          for (const key of Object.keys(a._sum)) {
            if (found.length === 0) {
              sums[key] = null;
            } else {
              sums[key] = found.reduce(
                (total, row) => total + (typeof row[key] === 'number' ? (row[key] as number) : 0),
                0,
              );
            }
          }
          result._sum = sums;
        }
        return result;
      },

      async groupBy(args?: {
        by?: string[];
        where?: Record<string, unknown>;
        _count?: Record<string, boolean>;
        orderBy?: Record<string, unknown>;
        take?: number;
      }) {
        const a = args ?? {};
        const by = a.by ?? [];
        const found = rowsOf(model).filter((r) => matchesWhere(r, a.where));
        const buckets = new Map<string, FakeRow[]>();
        for (const row of found) {
          const key = by.map((field) => String(row[field])).join('||');
          const bucket = buckets.get(key) ?? [];
          bucket.push(row);
          buckets.set(key, bucket);
        }
        let out = Array.from(buckets.entries()).map(([key, bucket]) => {
          const row: Record<string, unknown> = {};
          by.forEach((field, index) => {
            row[field] = key.split('||')[index];
          });
          if (a._count) {
            row._count = { _all: bucket.length };
          }
          return row as FakeRow;
        });
        const orderCount = (a.orderBy?._count ?? undefined) as Record<string, unknown> | undefined;
        if (orderCount && typeof orderCount === 'object') {
          const countOf = (row: FakeRow): number => {
            const counts = (row as Record<string, unknown>)._count as { _all?: number } | undefined;
            return counts?._all ?? 0;
          };
          out.sort((a, b) => countOf(b) - countOf(a));
        }
        if (a.take !== undefined) out = out.slice(0, a.take);
        return out;
      },
    };
  }

  const delegates: Record<string, unknown> = {};
  for (const model of MODEL_NAMES) {
    delegates[delegateForModel[model]] = makeDelegate(model);
  }
  return delegates as unknown as Record<string, Record<string, unknown>>;
}

function buildQueryRaw(state: DbState) {
  return function $queryRaw(strings: TemplateStringsArray | string, ...values: unknown[]): Promise<unknown[]> {
    const text = Array.isArray(strings) ? strings.join(' ? ') : String(strings);
    if (text.includes('date_trunc')) {
      const [menuId, since] = values as [string, Date];
      const from = since instanceof Date ? since : new Date(String(since));
      const buckets = new Map<string, { date: string; views: number; productViews: number; clicks: number }>();
      for (const event of state.menuAnalyticsEvents) {
        if (event.menuId !== menuId) continue;
        const created = event.createdAt instanceof Date ? event.createdAt : new Date(String(event.createdAt));
        if (created.getTime() < from.getTime()) continue;
        const date = created.toISOString().slice(0, 10);
        const bucket = buckets.get(date) ?? { date, views: 0, productViews: 0, clicks: 0 };
        if (event.type === 'VIEW') bucket.views += 1;
        else if (event.type === 'PRODUCT_VIEW') bucket.productViews += 1;
        else if (event.type === 'CLICK') bucket.clicks += 1;
        buckets.set(date, bucket);
      }
      return Promise.resolve(
        Array.from(buckets.values()).sort((a, b) => a.date.localeCompare(b.date)),
      );
    }
    return Promise.resolve([]);
  };
}

function buildPrisma(state: DbState, counter: { value: number }) {
  const delegates = buildDelegates(state, counter);
  const prisma: Record<string, unknown> = {
    ...delegates,
    $queryRaw: buildQueryRaw(state),
    $transaction: async (fn: (tx: unknown) => Promise<unknown>) => fn(delegates),
    $connect: async () => undefined,
    $disconnect: async () => undefined,
    $on: () => undefined,
    $use: () => undefined,
  };
  return prisma as unknown as Record<string, unknown> & { $transaction: unknown; $queryRaw: unknown };
}

// ---------------------------------------------------------------------------
// Singleton shared between the mock factory and the test files
// ---------------------------------------------------------------------------

function createEmptyState(): DbState {
  const state = {} as DbState;
  for (const model of MODEL_NAMES) {
    state[model] = [];
  }
  return state;
}

const counter = { value: 1000 };
const state: DbState = createEmptyState();

export const testDb = {
  state,
  prisma: buildPrisma(state, counter),

  /** Clear every table and reset id counters (call in beforeEach). */
  reset(): void {
    for (const model of MODEL_NAMES) {
      state[model] = [];
    }
    counter.value = 1000;
  },

  /** Await a few event-loop turns so fire-and-forget writes (audit log) land. */
  async settle(): Promise<void> {
    for (let i = 0; i < 6; i += 1) {
      await new Promise((resolve) => setTimeout(resolve, 5));
    }
  },
};

// Shared row shapes for admin list responses.
//
// These interfaces are intentionally tolerant (most fields optional) because
// the panel must never crash on a field the backend omitted. Missing values
// render as "—".

export interface AdminUserRow {
  id: string;
  name?: string | null;
  email?: string | null;
  role?: string | null;
  banned?: boolean;
  createdAt?: number | string | null;
}

export interface AdminDomainRow {
  id?: string;
  hostname?: string | null;
  menuId?: string | null;
  status?: string | null;
  ownershipStatus?: string | null;
  verified?: boolean;
  createdAt?: number | string | null;
}

export interface AdminMenuRow {
  id: string;
  name?: string | null;
  title?: string | null;
  owner?: string | { email?: string | null; name?: string | null } | null;
  ownerEmail?: string | null;
  published?: boolean;
  isPublished?: boolean;
  counts?: { categories?: number; products?: number } | null;
  categoriesCount?: number;
  productsCount?: number;
  domains?: AdminDomainRow[] | null;
  createdAt?: number | string | null;
}

export interface AdminPaymentRow {
  id: string;
  amount?: number | null;
  currency?: string | null;
  gateway?: string | null;
  provider?: string | null;
  status?: string | null;
  gatewayRef?: string | null;
  providerRef?: string | null;
  createdAt?: number | string | null;
  paidAt?: number | string | null;
}

export interface AuditLogRow {
  id: string;
  action?: string | null;
  entityType?: string | null;
  entity?: string | null;
  entityId?: string | null;
  actor?: string | null;
  actorId?: string | null;
  ip?: string | null;
  createdAt?: number | string | null;
}

export interface AdminStats {
  users?: number;
  menus?: number;
  publishedMenus?: number;
  domainsVerified?: number;
  paymentsPaidTotalIrr?: number;
  subscriptionsActive?: number;
}

// Colored badge for domain/subscription/payment/menu statuses.
// Unknown statuses render in a neutral style; nothing is ever invented.

const STATUS_CLASS: Record<string, 'ok' | 'warn' | 'bad' | 'muted'> = {
  // positive
  paid: 'ok',
  active: 'ok',
  verified: 'ok',
  published: 'ok',
  succeeded: 'ok',
  valid: 'ok',
  // waiting / attention
  pending: 'warn',
  past_due: 'warn',
  processing: 'warn',
  draft: 'muted',
  not_configured: 'muted',
  not_provisioned: 'muted',
  // negative
  failed: 'bad',
  expired: 'bad',
  canceled: 'bad',
  rejected: 'bad',
};

function normalize(status: string): string {
  return status.trim().toLowerCase().replace(/[\s-]+/g, '_');
}

function classFor(status: string): 'ok' | 'warn' | 'bad' | 'muted' {
  const key = normalize(status);
  const exact = STATUS_CLASS[key];
  if (exact) return exact;
  if (key.includes('fail') || key.includes('expire') || key.includes('cancel')) return 'bad';
  if (key.includes('pending') || key.includes('due') || key.includes('wait')) return 'warn';
  if (key.includes('verif') || key.includes('active') || key.includes('paid')) return 'ok';
  return 'muted';
}

function prettify(status: string): string {
  const key = normalize(status);
  return key
    .split('_')
    .map((word) => (word ? word.charAt(0).toUpperCase() + word.slice(1) : word))
    .join(' ');
}

interface StatusBadgeProps {
  status: string | null | undefined;
}

export default function StatusBadge({ status }: StatusBadgeProps) {
  if (!status || status.trim() === '') {
    return <span className="badge muted">—</span>;
  }
  return <span className={`badge ${classFor(status)}`}>{prettify(status)}</span>;
}

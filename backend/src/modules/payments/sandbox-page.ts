/**
 * SANDBOX TEST HARNESS PAGE — clearly labeled, NOT a real gateway.
 *
 * Served at GET /payments/sandbox.html only when PAYMENTS_SANDBOX==="true".
 * It lets developers complete or cancel sandbox payment sessions locally:
 *  - Confirm: marks the gateway-side sandbox record APPROVED, then calls the
 *    real POST /api/payments/:id/verify endpoint (subscription activation).
 *  - Cancel: marks the sandbox record CANCELED, then calls verify, which
 *    honestly marks the payment FAILED.
 * No external resources; inline HTML/CSS/JS only.
 */

export interface SandboxPageInput {
  paymentId: string;
  authority: string;
  amount: number;
  currency: string;
  status: string;
  gateway: string;
}

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function renderSandboxPage(input: SandboxPageInput): string {
  const { paymentId, authority, amount, currency, status, gateway } = input;
  return `<!doctype html>
<html lang="en" dir="ltr">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>MENUCHI Sandbox Payment</title>
<style>
  :root { color-scheme: light dark; }
  * { box-sizing: border-box; }
  body { margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
         font-family: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; background: #0f172a; color: #e2e8f0; }
  .card { width: 100%; max-width: 420px; margin: 16px; background: #1e293b; border: 1px solid #334155;
          border-radius: 12px; padding: 24px; box-shadow: 0 8px 24px rgba(0,0,0,.35); }
  .banner { background: #f59e0b; color: #111827; font-weight: 700; text-align: center; border-radius: 8px;
            padding: 10px 12px; margin-bottom: 20px; letter-spacing: .02em; }
  h1 { font-size: 18px; margin: 0 0 16px; }
  dl { margin: 0 0 20px; font-size: 14px; }
  dt { color: #94a3b8; font-size: 12px; text-transform: uppercase; letter-spacing: .06em; margin-top: 10px; }
  dd { margin: 2px 0 0; word-break: break-all; }
  .row { display: flex; gap: 12px; }
  button { flex: 1; padding: 12px 16px; border-radius: 8px; border: 1px solid transparent; font-size: 15px;
           font-weight: 600; cursor: pointer; }
  .confirm { background: #22c55e; color: #052e16; }
  .confirm:disabled, .cancel:disabled { opacity: .5; cursor: not-allowed; }
  .cancel { background: transparent; color: #f87171; border-color: #f87171; }
  pre { background: #0f172a; border: 1px solid #334155; border-radius: 8px; padding: 12px; font-size: 12px;
        overflow: auto; white-space: pre-wrap; display: none; margin: 16px 0 0; }
  .note { font-size: 12px; color: #94a3b8; margin-top: 16px; line-height: 1.5; }
</style>
</head>
<body>
  <main class="card">
    <div class="banner">SANDBOX &mdash; NOT A REAL GATEWAY</div>
    <h1>Sandbox payment session</h1>
    <dl>
      <dt>Payment ID</dt><dd>${escapeHtml(paymentId)}</dd>
      <dt>Authority</dt><dd>${escapeHtml(authority)}</dd>
      <dt>Amount</dt><dd>${amount} ${escapeHtml(currency)}</dd>
      <dt>Gateway</dt><dd>${escapeHtml(gateway)}</dd>
      <dt>Payment status</dt><dd>${escapeHtml(status)}</dd>
    </dl>
    <div class="row">
      <button id="confirm-btn" class="confirm" type="button">Confirm payment</button>
      <button id="cancel-btn" class="cancel" type="button">Cancel</button>
    </div>
    <pre id="result"></pre>
    <p class="note">Confirm marks the sandbox session as paid and calls
      <code>POST /api/payments/${escapeHtml(paymentId)}/verify</code>, which activates the subscription.
      Cancel marks the session canceled and verify then fails the payment. This page exists only for
      local testing and is disabled unless <code>PAYMENTS_SANDBOX=true</code>.</p>
  </main>
<script>
(function () {
  var paymentId = ${JSON.stringify(paymentId).replace(/</g, '\\u003c')};
  var authority = ${JSON.stringify(authority).replace(/</g, '\\u003c')};
  var confirmBtn = document.getElementById('confirm-btn');
  var cancelBtn = document.getElementById('cancel-btn');
  var result = document.getElementById('result');

  function show(text) {
    result.style.display = 'block';
    result.textContent = typeof text === 'string' ? text : JSON.stringify(text, null, 2);
  }

  function post(url, body) {
    return fetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body || {}),
      credentials: 'omit'
    }).then(function (res) {
      return res.json().then(function (data) { return { status: res.status, data: data }; });
    });
  }

  function finish(outcome) {
    confirmBtn.disabled = true;
    cancelBtn.disabled = true;
    show(outcome);
  }

  confirmBtn.addEventListener('click', function () {
    confirmBtn.disabled = true;
    cancelBtn.disabled = true;
    post('/api/payments/sandbox/confirm', { authority: authority })
      .then(function (res) {
        if (res.status !== 200) throw new Error('sandbox confirm failed: ' + JSON.stringify(res.data));
        return post('/api/payments/' + paymentId + '/verify', {});
      })
      .then(function (res) { finish(res.data); })
      .catch(function (err) { finish({ error: String(err) }); });
  });

  cancelBtn.addEventListener('click', function () {
    confirmBtn.disabled = true;
    cancelBtn.disabled = true;
    post('/api/payments/sandbox/cancel', { authority: authority })
      .then(function () { return post('/api/payments/' + paymentId + '/verify', {}); })
      .then(function (res) { finish(res.data); })
      .catch(function (err) { finish({ error: String(err) }); });
  });
})();
</script>
</body>
</html>`;
}

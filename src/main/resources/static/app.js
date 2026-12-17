'use strict';
const byId = id => document.getElementById(id);
const pageSize = 25;
const labels = {
  MATCHED: 'Matched', MISMATCH: 'Mismatch',
  LEDGER_ONLY: 'Ledger only', SETTLEMENT_ONLY: 'Settlement only'
};
let report = { rows: [], daily: [], monthly: [] };
let visible = [];
let page = 0;

// Keep fixed-point amounts as strings, including for large aggregates.
function eur(amount) {
  const [whole, cents] = amount.split('.');
  return '€' + whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',') + '.' + cents;
}

function cell(tr, value, note = '') {
  const td = tr.insertCell();
  td.textContent = value;
  if (note) {
    const small = document.createElement('small');
    small.textContent = note;
    td.append(small);
  }
  return td;
}

function payment(tr, p) {
  if (!p) return cell(tr, '—');
  cell(tr, eur(p.amount), [p.account, p.date, p.status].join(' · '));
}

function renderPage() {
  const body = byId('results');
  body.replaceChildren();
  const start = page * pageSize;
  for (const row of visible.slice(start, start + pageSize)) {
    const tr = body.insertRow();
    cell(tr, row.id);
    payment(tr, row.ledger);
    payment(tr, row.settlement);
    cell(tr, labels[row.outcome], row.differences.join(', ')).className =
      row.outcome === 'MATCHED' ? 'ok' : 'issue';
    cell(tr, row.review ? 'Review' : '—').className = row.review ? 'issue' : '';
  }
  if (!visible.length) {
    cell(body.insertRow(), report.rows.length ? 'No results for this filter.' :
      'Run the sample files or import two CSVs to begin.').colSpan = 5;
  }
  byId('range').textContent = visible.length ?
    (start + 1) + '–' + Math.min(start + pageSize, visible.length) + ' of ' + visible.length : '0 payments';
  byId('previous').disabled = page === 0;
  byId('next').disabled = start + pageSize >= visible.length;
  byId('export').disabled = !visible.length;
}

function filter() {
  const term = byId('search').value.trim().toUpperCase();
  const mode = byId('filter').value;
  visible = report.rows.filter(row => {
    const ids = [row.id, row.ledger?.account, row.settlement?.account];
    return ids.some(id => id?.includes(term)) && (mode === 'all' || mode === row.outcome ||
      (mode === 'review' && row.review) || (mode === 'exceptions' && row.outcome !== 'MATCHED'));
  });
  page = 0;
  renderPage();
}

function totals() {
  const body = byId('totals');
  body.replaceChildren();
  const entries = report[byId('period').value];
  for (const item of entries) {
    const tr = body.insertRow();
    cell(tr, item.period);
    cell(tr, eur(item.ledger));
    cell(tr, eur(item.settlement));
    cell(tr, eur(item.difference)).className = item.difference === '0.00' ? 'ok' : 'issue';
  }
  if (!entries.length) cell(body.insertRow(), 'No completed payments.').colSpan = 4;
}

async function refresh() {
  const response = await fetch('/api/report', { cache: 'no-store' });
  if (!response.ok) throw new Error('Report unavailable. Reload the page.');
  report = await response.json();
  const matched = report.rows.filter(row => row.outcome === 'MATCHED').length;
  byId('count').textContent = report.rows.length;
  byId('matched').textContent = matched;
  byId('exceptions').textContent = report.rows.length - matched;
  byId('alerts').textContent = report.rows.filter(row => row.review).length;
  byId('threshold').textContent = eur(report.threshold);
  filter();
  totals();
}

function message(text, error = false) {
  byId('message').className = error ? 'issue' : '';
  byId('message').textContent = text;
}

async function run(demo) {
  byId('submit').disabled = byId('demo').disabled = true;
  message('Comparing files…');
  let saved = false;
  try {
    const data = demo ? new FormData() : new FormData(byId('upload'));
    if (demo) {
      for (const side of ['ledger', 'settlement']) {
        const file = await fetch('/samples/' + side + '.csv');
        if (!file.ok) throw new Error('Sample file unavailable.');
        data.append(side, await file.blob(), side + '.csv');
      }
    }
    const response = await fetch('/api/imports', {
      method: 'POST', headers: { 'X-Ledger-Check': '1' }, body: data
    });
    if (!response.ok) {
      const problem = await response.json().catch(() => ({}));
      throw new Error(response.status === 413 ? 'Maximum file size: 2 MB.' :
        problem.detail || 'Import failed. Check both CSV files.');
    }
    saved = true;
    const result = await response.json();
    byId('filter').value = 'all';
    byId('search').value = '';
    await refresh();
    message(result.inserted + ' records added · ' + result.duplicates + ' duplicate rows skipped.');
  } catch (error) {
    message(saved ? 'Import saved. Reload the page to refresh the report.' : error.message, true);
  } finally {
    byId('submit').disabled = byId('demo').disabled = false;
  }
}

function exportRows() {
  const fields = p => p ? [p.account, p.date, p.amount, p.status] : ['', '', '', ''];
  const header = ['transaction_id', 'ledger_account', 'ledger_date', 'ledger_amount', 'ledger_status',
    'settlement_account', 'settlement_date', 'settlement_amount', 'settlement_status',
    'outcome', 'differences', 'review'];
  const records = visible.map(row => [row.id, ...fields(row.ledger), ...fields(row.settlement),
    row.outcome, row.differences.join(';'), row.review]);
  const csv = [header, ...records].map(row =>
    row.map(value => '"' + String(value).replaceAll('"', '""') + '"').join(',')
  ).join('\r\n');
  const link = document.createElement('a');
  link.href = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  link.download = 'reconciliation.csv';
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

byId('upload').onsubmit = event => { event.preventDefault(); run(false); };
byId('demo').onclick = () => run(true);
byId('period').onchange = totals;
byId('filter').onchange = byId('search').oninput = filter;
byId('previous').onclick = () => { page--; renderPage(); };
byId('next').onclick = () => { page++; renderPage(); };
byId('export').onclick = exportRows;
byId('submit').disabled = byId('demo').disabled = true;
refresh().catch(error => message(error.message, true)).finally(() => {
  byId('submit').disabled = byId('demo').disabled = false;
});

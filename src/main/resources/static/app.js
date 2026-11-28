// Tiny front end for the Digital Wallet API. No framework: fetch() + DOM.

const PAGE_SIZE = 8;
const money = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });
const CREDIT_TYPES = ['DEPOSIT', 'TRANSFER_IN'];

const state = { accounts: [], selected: null, tab: 'deposit', page: 0 };
const $ = (id) => document.getElementById(id);

// ---------------------------------------------------------------- API helper

async function api(path, options = {}) {
  const response = await fetch(path, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
  });
  const body = response.status === 204 ? null : await response.json();
  if (!response.ok) {
    // Backend errors are RFC 9457 problem details: {title, detail, errors?}
    const fieldErrors = body && body.errors ? Object.values(body.errors).join('; ') : '';
    throw new Error(fieldErrors || (body && body.detail) || response.statusText);
  }
  return body;
}

function toast(message, isError = false) {
  const el = $('toast');
  el.textContent = message;
  el.className = isError ? 'error' : '';
  el.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (el.hidden = true), 3500);
}

function cell(row, text, className) {
  const td = row.insertCell();
  td.textContent = text;
  if (className) td.className = className;
  return td;
}

// ---------------------------------------------------------------- accounts

async function loadAccounts() {
  state.accounts = await api('/api/accounts');
  const tbody = $('account-rows');
  tbody.innerHTML = '';
  for (const account of state.accounts) {
    const row = tbody.insertRow();
    if (account.accountNumber === state.selected) row.className = 'selected';
    cell(row, account.accountNumber);
    cell(row, account.holderName);
    cell(row, money.format(account.balance), 'num');
    row.onclick = () => selectAccount(account.accountNumber);
  }
  fillTransferTargets();
  if (state.selected) renderDetail();
}

function selectAccount(accountNumber) {
  state.selected = accountNumber;
  state.page = 0;
  loadAccounts();
  loadHistory();
}

function renderDetail() {
  const account = state.accounts.find((a) => a.accountNumber === state.selected);
  if (!account) return;
  $('empty-hint').hidden = true;
  $('detail').hidden = false;
  $('detail-name').textContent = account.holderName;
  $('detail-number').textContent = `${account.accountNumber} · ${account.email}`;
  $('detail-balance').textContent = money.format(account.balance);
}

function fillTransferTargets() {
  const select = $('to-account');
  select.innerHTML = '';
  for (const account of state.accounts) {
    if (account.accountNumber === state.selected) continue;
    const option = document.createElement('option');
    option.value = account.accountNumber;
    option.textContent = `To ${account.holderName} (${account.accountNumber})`;
    select.appendChild(option);
  }
}

$('create-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = event.target;
  const data = Object.fromEntries(new FormData(form));
  if (!data.initialDeposit) delete data.initialDeposit;
  try {
    const created = await api('/api/accounts', { method: 'POST', body: JSON.stringify(data) });
    form.reset();
    toast(`Account ${created.accountNumber} created`);
    selectAccount(created.accountNumber);
  } catch (err) {
    toast(err.message, true);
  }
});

// ---------------------------------------------------------------- deposit / withdraw / transfer

document.querySelectorAll('.tabs button').forEach((button) => {
  button.addEventListener('click', () => {
    state.tab = button.dataset.tab;
    document.querySelectorAll('.tabs button').forEach((b) => b.classList.toggle('active', b === button));
    $('to-account').hidden = state.tab !== 'transfer';
    $('money-submit').textContent = button.textContent;
  });
});

$('money-form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = event.target;
  const { amount, description, toAccount } = Object.fromEntries(new FormData(form));
  const payload = { amount, description: description || null };
  try {
    if (state.tab === 'transfer') {
      if (!toAccount) throw new Error('Create a second account to transfer money');
      await api('/api/transfers', {
        method: 'POST',
        body: JSON.stringify({ ...payload, fromAccount: state.selected, toAccount }),
      });
      toast(`Sent ${money.format(amount)} to ${toAccount}`);
    } else {
      await api(`/api/accounts/${state.selected}/${state.tab}`, { method: 'POST', body: JSON.stringify(payload) });
      toast(`${state.tab === 'deposit' ? 'Deposited' : 'Withdrew'} ${money.format(amount)}`);
    }
    form.amount.value = '';
    form.description.value = '';
    state.page = 0;
    await loadAccounts();
    await loadHistory();
  } catch (err) {
    toast(err.message, true);
  }
});

// ---------------------------------------------------------------- statement

async function loadHistory() {
  if (!state.selected) return;
  const page = await api(`/api/accounts/${state.selected}/transactions?page=${state.page}&size=${PAGE_SIZE}`);
  const tbody = $('history-rows');
  tbody.innerHTML = '';
  if (page.content.length === 0) {
    const row = tbody.insertRow();
    const td = cell(row, 'No transactions yet', 'muted');
    td.colSpan = 5;
  }
  for (const txn of page.content) {
    const row = tbody.insertRow();
    const isCredit = CREDIT_TYPES.includes(txn.type);
    cell(row, new Date(txn.createdAt).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' }));
    cell(row, txn.type.replace('_', ' ').toLowerCase());
    cell(row, txn.description || '');
    cell(row, `${isCredit ? '+' : '−'} ${money.format(txn.amount)}`, `num ${isCredit ? 'credit' : 'debit'}`);
    cell(row, money.format(txn.balanceAfter), 'num');
  }
  $('page-info').textContent = page.totalElements
    ? `Page ${page.page + 1} of ${page.totalPages} · ${page.totalElements} entries`
    : '';
  $('prev-page').disabled = page.page === 0;
  $('next-page').disabled = page.last;
}

$('prev-page').onclick = () => { state.page--; loadHistory(); };
$('next-page').onclick = () => { state.page++; loadHistory(); };

// Start with the first account open so the demo never shows an empty panel.
loadAccounts()
  .then(() => { if (state.accounts.length) selectAccount(state.accounts[0].accountNumber); })
  .catch((err) => toast(err.message, true));

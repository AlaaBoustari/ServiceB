'use strict';

const KEY = 'session-enseignant';
const MODES = {
  AUCUNE: ['Tout fonctionne', 'Aucune panne.'],
  BANQUE_LENTE: ['Banque lente', 'La demande arrive à la banque 8 s plus tard. Le switch attend 5 s, puis annule.'],
  BANQUE_INDISPONIBLE: ['Banque indisponible', 'Connexion impossible. Le paiement est refusé, rien n’est réservé.'],
  REPONSE_PERDUE: ['Réponse perdue', 'La banque réserve l’argent, mais sa réponse n’arrive pas. Le switch annule.'],
  MESSAGE_DUPLIQUE: ['Message dupliqué', 'La même demande part deux fois. Une seule réservation.'],
};
const CIRCUITS = { FERME: 'fermé (normal)', OUVERT: 'ouvert (banque non appelée)', ESSAI: 'en essai' };

const $ = (selector) => document.querySelector(selector);
let timer;

/** Le texte passe toujours par textContent : un nom reçu du serveur ne peut pas devenir du code HTML. */
function el(tag, text, className) {
  const node = document.createElement(tag);
  if (text != null) node.textContent = text;
  if (className) node.className = className;
  return node;
}

async function api(method, path, body, token = sessionStorage.getItem(KEY)) {
  const response = await fetch(path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  const isJson = response.headers.get('Content-Type')?.includes('json');
  const json = text && isJson ? JSON.parse(text) : text || null;
  if (!response.ok) {
    const error = new Error(json?.code ?? 'INDISPONIBLE');
    error.status = response.status;
    throw error;
  }
  return json;
}

function message(error) {
  return {
    INVALID_CREDENTIALS: 'Numéro ou mot de passe incorrect.',
    ACCOUNT_BLOCKED: 'Ce compte est bloqué. Un administrateur peut le débloquer.',
    FORBIDDEN_OPERATION: 'Cette page est réservée à l’enseignant.',
    VALIDATION_ERROR: 'Vérifiez la saisie.',
    ROLE: 'Cette page est réservée à l’enseignant.',
  }[error.message] ?? 'Le switch ne répond pas. Vérifiez que les services sont lancés.';
}

function showError(zone, error) {
  const box = $(`${zone} .error`);
  box.hidden = !error;
  box.textContent = error ? message(error) : '';
}

function show(connected) {
  $('#login').hidden = connected;
  $('#console').hidden = !connected;
  $('#logout').hidden = !connected;
  clearInterval(timer);
  if (connected) {
    void refresh();
    timer = setInterval(refresh, 2000);
  }
}

function logout() {
  sessionStorage.removeItem(KEY);
  show(false);
}

async function login(form) {
  const { phoneNumber, password, newPassword } = Object.fromEntries(new FormData(form));
  let session = await api('POST', '/api/auth/login', { phoneNumber, password }, null);
  if (session.role !== 'ENSEIGNANT') throw new Error('ROLE');
  if (session.passwordChangeRequired) {
    if (!newPassword) {
      $('#new-password').hidden = false;
      return;
    }
    await api('POST', '/api/auth/change-password', { currentPassword: password, newPassword }, session.accessToken);
    session = await api('POST', '/api/auth/login', { phoneNumber, password: newPassword }, null);
  }
  sessionStorage.setItem(KEY, session.accessToken);
  form.reset();
  $('#new-password').hidden = true;
  show(true);
}

async function refresh() {
  try {
    const [state, journal, clearing] = await Promise.all([
      api('GET', '/api/switch/failure-mode'),
      api('GET', '/api/switch/transactions'),
      api('GET', '/api/switch/clearing'),
    ]);
    showError('#console', null);
    renderState(state);
    renderJournal(journal);
    renderClearing(clearing);
  } catch (error) {
    if (error.status === 401) logout();
    else showError('#console', error);
  }
}

function renderState(state) {
  for (const button of document.querySelectorAll('#modes button')) {
    button.setAttribute('aria-pressed', String(button.dataset.mode === state.mode));
  }
  const rows = [];
  if (state.until) rows.push(['La panne s’arrête à', new Date(state.until).toLocaleTimeString('fr')]);
  for (const [bank, circuit] of Object.entries(state.circuits)) rows.push([`Disjoncteur ${bank}`, CIRCUITS[circuit]]);
  rows.push(['Annulations à confirmer', state.pendingReversals]);
  $('#state').replaceChildren(...rows.map(definition));
}

function definition([label, value]) {
  const row = el('div');
  row.append(el('dt', label), el('dd', value));
  return row;
}

const day = (date) => date.split('-').reverse().join('/');

function renderClearing(clearing) {
  $('#clearing').replaceChildren(...[
    ['Journée ouverte', day(clearing.openDate)],
    ['Opérations à confirmer par la banque', clearing.pendingOperations],
    ['Annonces en attente de RabbitMQ', clearing.pendingMessages],
  ].map(definition));
  $('#files').replaceChildren(...clearing.files.map((file) => {
    const row = el('div', null, 'file');
    const read = el('button', 'Lire');
    read.type = 'button';
    read.addEventListener('click', () => readFile(file.fileId));
    row.append(el('span', `Fichier du ${day(file.clearingDate)}, ${file.lineCount} opération(s)`), read);
    return row;
  }));
}

async function readFile(id) {
  try {
    $('#content').textContent = await api('GET', `/api/switch/clearing/files/${id}`);
    $('#content').hidden = false;
  } catch (error) {
    showError('#console', error);
  }
}

function renderJournal(entries) {
  if (!entries.length) {
    $('#journal').replaceChildren(el('p', 'Aucune transaction.', 'panel'));
    return;
  }
  $('#journal').replaceChildren(...entries.map((entry) => {
    const card = el('article', null, 'transaction');
    const top = el('div', null, 'top');
    const amount = entry.amount == null ? 'Montant inconnu' : `${(entry.amount / 100).toFixed(2).replace('.', ',')} DH`;
    top.append(el('strong', `${amount}, ${entry.merchantName ?? 'commerçant inconnu'}`),
      el('strong', entry.refusalCode ? `${entry.status} : ${entry.refusalCode}` : entry.status, entry.status));
    const steps = el('ol');
    steps.append(...entry.steps.map((step) => {
      const row = el('li', null, /PANNE|INCONNU|SANS_REPONSE|TARDIVE/.test(step.type) ? 'fault' : '');
      const at = new Date(step.at);
      row.append(el('time', `${at.toLocaleTimeString('fr')},${String(at.getMilliseconds()).padStart(3, '0')}`),
        el('b', step.type), el('span', step.detail ?? ''));
      return row;
    }));
    card.append(top, el('div', entry.transactionId, 'id'), steps);
    return card;
  }));
}

for (const [mode, [title, text]] of Object.entries(MODES)) {
  const button = el('button');
  button.type = 'button';
  button.dataset.mode = mode;
  button.append(el('strong', title), el('small', text));
  button.addEventListener('click', async () => {
    try {
      renderState(await api('PUT', '/api/switch/failure-mode', { mode }));
    } catch (error) {
      showError('#console', error);
    }
  });
  $('#modes').append(button);
}
$('#login form').addEventListener('submit', async (event) => {
  event.preventDefault();
  const button = event.target.querySelector('button');
  button.disabled = true;
  showError('#login', null);
  try {
    await login(event.target);
  } catch (error) {
    showError('#login', error);
  }
  button.disabled = false;
});
$('#closing').addEventListener('submit', async (event) => {
  event.preventDefault();
  const form = event.target;
  try {
    renderClearing(await api('POST', '/api/switch/clearing/closings', { forgetOne: form.forgetOne.checked }));
    form.reset();
  } catch (error) {
    showError('#console', error);
  }
});
$('#logout').addEventListener('click', logout);
show(Boolean(sessionStorage.getItem(KEY)));

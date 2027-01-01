package org.prolibertate.games.server

/**
 * Self-contained HTML pages for `/admin`, `/invite`, and `/join`, matching the
 * existing tartan/emerald/gold design from the download site.
 */
object WebPages {

    private const val SHARED_STYLE = """
  :root {
    color-scheme: light dark;
    --bg: #f7f3ea;
    --surface: #ffffff;
    --border: #d8cfc0;
    --ink: #1b1b1b;
    --muted: #5c5449;
    --emerald: #1e4d2b;
    --emerald-hover: #163a20;
    --crimson: #8b1e24;
    --gold: #c9a227;
    font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
  }
  @media (prefers-color-scheme: dark) {
    :root {
      --bg: #121613;
      --surface: #1b221d;
      --border: #2f3b32;
      --ink: #f3eee4;
      --muted: #b0a899;
      --emerald: #2b6b3c;
      --emerald-hover: #358249;
      --crimson: #b5343c;
      --gold: #e0b83d;
    }
  }
  * { box-sizing: border-box; }
  body { margin: 0; background: var(--bg); color: var(--ink); line-height: 1.5; }
  .tartan {
    height: 10px;
    background: repeating-linear-gradient(90deg,#8b1e24 0 28px,#1b1b1b 28px 34px,#c9a227 34px 37px,#1b1b1b 37px 43px,#1e4d2b 43px 68px,#1b1b1b 68px 74px,#c9a227 74px 77px,#1b1b1b 77px 83px);
    border-bottom: 1.5px solid var(--gold);
  }
  main { max-width: 56rem; margin: 2rem auto; padding: 0 1.25rem; }
  .narrow { max-width: 28rem; }
  h1, h2 { font-family: Georgia, "Times New Roman", serif; margin: 0 0 .5rem; }
  .sub { color: var(--muted); margin: 0 0 1.25rem; font-size: .95rem; }
  .card { background: var(--surface); border: 1px solid var(--border); border-radius: .85rem; padding: 1.25rem; margin: 1rem 0; box-shadow: 0 2px 10px rgba(0,0,0,.05); }
  label { display: block; font-size: .85rem; font-weight: 600; margin: .65rem 0 .25rem; color: var(--muted); }
  input, select { width: 100%; padding: .55rem .7rem; border-radius: .45rem; border: 1px solid var(--border); background: var(--bg); color: var(--ink); font-size: .95rem; }
  button, a.btn { display: inline-block; padding: .55rem .95rem; border-radius: .45rem; border: 1px solid color-mix(in srgb, var(--gold) 55%, transparent); background: var(--emerald); color: #fff; font-weight: 600; font-size: .9rem; cursor: pointer; text-decoration: none; }
  button:hover, a.btn:hover { background: var(--emerald-hover); }
  button.secondary { background: transparent; color: var(--ink); border-color: var(--border); }
  button.danger { background: var(--crimson); }
  .row { display: flex; flex-wrap: wrap; gap: .6rem; align-items: flex-end; }
  .row > * { flex: 1 1 120px; }
  .row > button { flex: 0 0 auto; }
  .msg { padding: .6rem .85rem; border-radius: .45rem; margin: .75rem 0; font-size: .9rem; }
  .msg.err { background: color-mix(in srgb, var(--crimson) 15%, transparent); border: 1px solid var(--crimson); }
  .msg.ok { background: color-mix(in srgb, var(--emerald) 15%, transparent); border: 1px solid var(--emerald); }
  table { width: 100%; border-collapse: collapse; font-size: .9rem; }
  th, td { text-align: left; padding: .5rem .4rem; border-bottom: 1px solid var(--border); }
  th { color: var(--muted); font-size: .8rem; text-transform: uppercase; letter-spacing: .04em; }
  .badge { font-size: .72rem; font-weight: 700; padding: .15rem .45rem; border-radius: 999px; background: var(--emerald); color: #fff; }
  .badge.off { background: var(--crimson); }
  .badge.admin { background: var(--gold); color: #1b1b1b; }
  .hidden { display: none !important; }
  .mono { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: .85rem; word-break: break-all; }
  .head { display: flex; justify-content: space-between; align-items: center; gap: 1rem; margin-bottom: 1rem; flex-wrap: wrap; }
"""

    fun adminHtml(): String = """<!doctype html>
<html lang="en"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Admin — Pro Libertate Games</title>
<style>$SHARED_STYLE</style>
</head><body>
<div class="tartan"></div>
<main>
  <div class="head">
    <div>
      <h1>Pro Libertate Games — Admin</h1>
      <p class="sub">Manage invite-only accounts, invite links, and active rooms.</p>
    </div>
    <div style="display:flex;gap:.5rem;align-items:center">
      <a class="btn secondary" href="/">Open Games</a>
      <button id="logoutBtn" class="secondary hidden">Sign out</button>
    </div>
  </div>
  <div id="banner" class="msg hidden"></div>

  <section id="setupCard" class="card narrow hidden">
    <h2>First-Run Setup</h2>
    <p class="sub">No accounts exist yet. Create the administrator account to lock down this server.</p>
    <form id="setupForm">
      <label for="setupUser">Admin Username</label>
      <input id="setupUser" required minlength="3" maxlength="32" autocomplete="username">
      <label for="setupDisplay">Display Name</label>
      <input id="setupDisplay" maxlength="64" placeholder="Administrator">
      <label for="setupPass">Password (min 8 characters)</label>
      <input id="setupPass" type="password" required minlength="8" autocomplete="new-password">
      <label for="setupPass2">Confirm Password</label>
      <input id="setupPass2" type="password" required minlength="8" autocomplete="new-password">
      <div style="margin-top:1rem"><button type="submit">Create Admin Account</button></div>
    </form>
  </section>

  <section id="loginCard" class="card narrow hidden">
    <h2>Admin Sign In</h2>
    <form id="loginForm">
      <label for="loginUser">Username</label>
      <input id="loginUser" required autocomplete="username">
      <label for="loginPass">Password</label>
      <input id="loginPass" type="password" required autocomplete="current-password">
      <div style="margin-top:1rem"><button type="submit">Sign In</button></div>
    </form>
    <form id="mfaVerifyForm" class="hidden" style="margin-top:.75rem">
      <p class="sub" style="margin-bottom:.5rem">Enter the 6-digit code from your authenticator app.</p>
      <label for="mfaCode">Authenticator Code</label>
      <input id="mfaCode" inputmode="numeric" autocomplete="one-time-code" maxlength="8" required placeholder="123456">
      <div style="margin-top:1rem;display:flex;gap:.5rem">
        <button type="submit">Verify Code</button>
        <button type="button" id="mfaCancelBtn" class="secondary">Cancel</button>
      </div>
    </form>
    <form id="mfaEnrollForm" class="hidden" style="margin-top:.75rem">
      <p class="sub" style="margin-bottom:.5rem">MFA is required by server policy. Add this key to your authenticator app, then enter the 6-digit code to finish signing in.</p>
      <label>Setup Key (Base32)</label>
      <div class="mono" id="mfaEnrollSecret" style="padding:.5rem;border:1px solid var(--border);border-radius:.45rem;background:var(--bg)"></div>
      <label>otpauth URI</label>
      <div class="mono" id="mfaEnrollUri" style="padding:.5rem;border:1px solid var(--border);border-radius:.45rem;background:var(--bg);font-size:.78rem"></div>
      <label for="mfaEnrollCode">6-Digit Confirmation Code</label>
      <input id="mfaEnrollCode" inputmode="numeric" autocomplete="one-time-code" maxlength="8" required placeholder="123456">
      <div style="margin-top:1rem;display:flex;gap:.5rem">
        <button type="submit">Enable MFA &amp; Sign In</button>
        <button type="button" id="mfaEnrollCancelBtn" class="secondary">Cancel</button>
      </div>
    </form>
  </section>

  <div id="dashboard" class="hidden">
    <section class="card">
      <h2>Security &amp; MFA Policy</h2>
      <p class="sub">Control whether accounts must use TOTP authenticator codes when signing in.</p>
      <form id="securityForm" class="row">
        <div>
          <label for="mfaPolicySelect">MFA Requirement</label>
          <select id="mfaPolicySelect">
            <option value="OPTIONAL">Optional (users may opt in)</option>
            <option value="REQUIRED_ADMINS">Required for Admins</option>
            <option value="REQUIRED_ALL">Required for All Users</option>
          </select>
        </div>
        <button type="submit">Save Policy</button>
      </form>
    </section>

    <section class="card">
      <h2>Invite Links</h2>
      <p class="sub">Create a single-use link so a player can choose their own username and password.</p>
      <form id="inviteForm" class="row">
        <div><label for="invLabel">Label (optional)</label><input id="invLabel" placeholder="e.g. Alex"></div>
        <div><label for="invRole">Role</label><select id="invRole"><option value="USER">User</option><option value="ADMIN">Admin</option></select></div>
        <div><label for="invHours">Expires (hours)</label><input id="invHours" type="number" min="1" max="720" value="168"></div>
        <button type="submit">Create Invite</button>
      </form>
      <div id="inviteOut" class="msg ok hidden"></div>
      <div style="overflow-x:auto;margin-top:.75rem">
        <table><thead><tr><th>Label</th><th>Role</th><th>Status</th><th>Expires</th><th></th></tr></thead>
        <tbody id="invitesBody"></tbody></table>
      </div>
    </section>

    <section class="card">
      <h2>Users</h2>
      <form id="userForm" class="row" style="margin-bottom:1rem">
        <div><label for="uName">Username</label><input id="uName" required minlength="3" maxlength="32"></div>
        <div><label for="uDisplay">Display Name</label><input id="uDisplay" maxlength="64"></div>
        <div><label for="uPass">Password</label><input id="uPass" type="password" required minlength="8"></div>
        <div><label for="uRole">Role</label><select id="uRole"><option value="USER">User</option><option value="ADMIN">Admin</option></select></div>
        <button type="submit">Add User</button>
      </form>
      <div style="overflow-x:auto">
        <table><thead><tr><th>User</th><th>Role</th><th>MFA</th><th>Status</th><th>Actions</th></tr></thead>
        <tbody id="usersBody"></tbody></table>
      </div>
    </section>

    <section class="card">
      <h2>Active Rooms</h2>
      <div style="overflow-x:auto">
        <table><thead><tr><th>Code</th><th>Type / Game</th><th>Host</th><th>Status</th><th>Players</th><th></th></tr></thead>
        <tbody id="roomsBody"></tbody></table>
      </div>
    </section>

    <section class="card">
      <h2>MCP Inspector Tokens</h2>
      <p class="sub">Read-only Bearer tokens for connecting an AI assistant to <span class="mono">/mcp</span>. Tokens expire after 90 days, are revoked if their creator is disabled/deleted, and can inspect full game state (including hidden hands). Shown once when created.</p>
      <form id="mcpForm" class="row">
        <div><label for="mcpLabel">Label</label><input id="mcpLabel" placeholder="e.g. Dev Assistant"></div>
        <button type="submit">Create Token</button>
      </form>
      <div id="mcpOut" class="msg ok hidden"></div>
      <div style="overflow-x:auto;margin-top:.75rem">
        <table><thead><tr><th>Label</th><th>Status</th><th>Created</th><th>Last Used</th><th></th></tr></thead>
        <tbody id="mcpBody"></tbody></table>
      </div>
    </section>

    <section class="card">
      <h2>Debug Snapshots</h2>
      <p class="sub">Solo/local game snapshots uploaded by players for MCP inspection (<span class="mono">snapshot:&lt;id&gt;</span>).</p>
      <div style="overflow-x:auto">
        <table><thead><tr><th>ID</th><th>Game</th><th>User</th><th>Note</th><th>Events</th><th>Created</th><th></th></tr></thead>
        <tbody id="snapshotsBody"></tbody></table>
      </div>
    </section>
  </div>
</main>
<script>
const ${'$'} = id => document.getElementById(id);
let me = null;

function notify(text, ok = true) {
  const b = ${'$'}('banner');
  b.textContent = text;
  b.className = 'msg ' + (ok ? 'ok' : 'err');
  b.classList.remove('hidden');
}

async function api(path, opts = {}) {
  const headers = Object.assign({'Content-Type': 'application/json'}, opts.headers || {});
  const res = await fetch(path, Object.assign({credentials: 'same-origin'}, opts, {headers}));
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch {}
  if (!res.ok) throw new Error(data?.error || ('HTTP ' + res.status));
  return data;
}

function fmtDate(ms) { return ms ? new Date(ms).toLocaleString() : '—'; }

async function refresh() {
  try {
    const st = await api('/api/auth/status');
    ${'$'}('setupCard').classList.add('hidden');
    ${'$'}('loginCard').classList.add('hidden');
    ${'$'}('dashboard').classList.add('hidden');
    ${'$'}('logoutBtn').classList.add('hidden');

    if (st.setupRequired) {
      ${'$'}('setupCard').classList.remove('hidden');
      return;
    }
    if (!st.user) {
      ${'$'}('loginCard').classList.remove('hidden');
      return;
    }
    me = st.user;
    ${'$'}('logoutBtn').classList.remove('hidden');
    if (me.role !== 'ADMIN') {
      notify('Signed in as ' + me.username + ', which is not an admin account.', false);
      return;
    }
    ${'$'}('dashboard').classList.remove('hidden');
    await Promise.all([loadSecurity(), loadUsers(), loadInvites(), loadRooms(), loadMcpTokens(), loadSnapshots()]);
  } catch (e) { notify(e.message, false); }
}

let pendingChallenge = '';

async function loadSecurity() {
  const s = await api('/api/admin/settings');
  ${'$'}('mfaPolicySelect').value = s.mfaPolicy || 'OPTIONAL';
}

async function loadUsers() {
  const users = await api('/api/admin/users');
  const tbody = ${'$'}('usersBody');
  tbody.innerHTML = '';
  for (const u of users) {
    const tr = document.createElement('tr');
    const nameTd = document.createElement('td');
    nameTd.innerHTML = '<strong></strong><div class="sub" style="margin:0;font-size:.8rem"></div>';
    nameTd.children[0].textContent = u.displayName;
    nameTd.children[1].textContent = '@' + u.username;

    const roleTd = document.createElement('td');
    roleTd.innerHTML = '<span class="badge ' + (u.role === 'ADMIN' ? 'admin' : '') + '"></span>';
    roleTd.firstChild.textContent = u.role;

    const mfaTd = document.createElement('td');
    mfaTd.innerHTML = '<span class="badge ' + (u.mfaEnabled ? '' : 'off') + '"></span>';
    mfaTd.firstChild.textContent = u.mfaEnabled ? 'On' : 'Off';

    const stTd = document.createElement('td');
    stTd.innerHTML = '<span class="badge ' + (u.disabled ? 'off' : '') + '"></span>';
    stTd.firstChild.textContent = u.disabled ? 'Disabled' : 'Active';

    const actTd = document.createElement('td');
    actTd.style.display = 'flex'; actTd.style.gap = '.35rem'; actTd.style.flexWrap = 'wrap';
    const resetBtn = document.createElement('button');
    resetBtn.className = 'secondary'; resetBtn.textContent = 'Reset PW';
    resetBtn.onclick = async () => {
      const pw = prompt('New password for ' + u.username + ' (min 8 chars):');
      if (!pw) return;
      try { await api('/api/admin/users/' + u.id, {method: 'PATCH', body: JSON.stringify({newPassword: pw})}); notify('Password updated.'); }
      catch (e) { notify(e.message, false); }
    };
    actTd.appendChild(resetBtn);
    if (u.mfaEnabled) {
      const resetMfaBtn = document.createElement('button');
      resetMfaBtn.className = 'secondary'; resetMfaBtn.textContent = 'Reset MFA';
      resetMfaBtn.onclick = async () => {
        if (!confirm('Reset MFA for ' + u.username + '? They will need to re-enroll if required by policy.')) return;
        try { await api('/api/admin/users/' + u.id, {method: 'PATCH', body: JSON.stringify({resetMfa: true})}); await loadUsers(); notify('MFA reset.'); }
        catch (e) { notify(e.message, false); }
      };
      actTd.appendChild(resetMfaBtn);
    }
    if (me && u.id !== me.id) {
      const togBtn = document.createElement('button');
      togBtn.className = u.disabled ? '' : 'danger';
      togBtn.textContent = u.disabled ? 'Enable' : 'Disable';
      togBtn.onclick = async () => {
        try { await api('/api/admin/users/' + u.id, {method: 'PATCH', body: JSON.stringify({disabled: !u.disabled})}); await loadUsers(); }
        catch (e) { notify(e.message, false); }
      };
      actTd.appendChild(togBtn);
    }
    tr.append(nameTd, roleTd, mfaTd, stTd, actTd);
    tbody.appendChild(tr);
  }
}

async function loadInvites() {
  const invites = await api('/api/admin/invites');
  const tbody = ${'$'}('invitesBody');
  tbody.innerHTML = '';
  for (const inv of invites) {
    const tr = document.createElement('tr');
    const lbl = document.createElement('td'); lbl.textContent = inv.label || '—';
    const role = document.createElement('td'); role.textContent = inv.role;
    const st = document.createElement('td');
    st.textContent = inv.used ? ('Used by @' + (inv.usedByUsername || '?')) : (inv.expiresAtMillis < Date.now() ? 'Expired' : 'Active');
    const exp = document.createElement('td'); exp.textContent = fmtDate(inv.expiresAtMillis);
    const act = document.createElement('td');
    const del = document.createElement('button'); del.className = 'danger'; del.textContent = 'Revoke';
    del.onclick = async () => {
      try { await api('/api/admin/invites/' + inv.id, {method: 'DELETE'}); await loadInvites(); }
      catch (e) { notify(e.message, false); }
    };
    act.appendChild(del);
    tr.append(lbl, role, st, exp, act);
    tbody.appendChild(tr);
  }
}

async function loadRooms() {
  const rooms = await api('/api/admin/rooms');
  const tbody = ${'$'}('roomsBody');
  tbody.innerHTML = '';
  for (const r of rooms) {
    const tr = document.createElement('tr');
    const c = document.createElement('td'); c.className = 'mono'; c.textContent = r.code;
    const g = document.createElement('td'); g.textContent = r.kind === 'SCOREKEEPER' ? 'Scorekeeper' : r.gameId;
    const h = document.createElement('td'); h.textContent = r.hostName;
    const s = document.createElement('td'); s.textContent = r.status;
    const p = document.createElement('td');
    p.textContent = r.kind === 'SCOREKEEPER' ? '—' : r.seats.filter(x => !x.isAi).map(x => x.name + (x.online ? ' (on)' : '')).join(', ');
    const act = document.createElement('td');
    const del = document.createElement('button'); del.className = 'danger'; del.textContent = 'Delete';
    del.onclick = async () => {
      if (!confirm('Delete room ' + r.code + '?')) return;
      try { await api('/api/rooms/' + r.code, {method: 'DELETE'}); await loadRooms(); }
      catch (e) { notify(e.message, false); }
    };
    act.appendChild(del);
    tr.append(c, g, h, s, p, act);
    tbody.appendChild(tr);
  }
}

${'$'}('setupForm').onsubmit = async ev => {
  ev.preventDefault();
  if (${'$'}('setupPass').value !== ${'$'}('setupPass2').value) return notify('Passwords do not match.', false);
  try {
    await api('/api/auth/setup-admin', {method: 'POST', body: JSON.stringify({
      username: ${'$'}('setupUser').value, displayName: ${'$'}('setupDisplay').value, password: ${'$'}('setupPass').value
    })});
    notify('Admin account created.');
    await refresh();
  } catch (e) { notify(e.message, false); }
};

function resetLoginForms() {
  pendingChallenge = '';
  ${'$'}('loginForm').classList.remove('hidden');
  ${'$'}('mfaVerifyForm').classList.add('hidden');
  ${'$'}('mfaEnrollForm').classList.add('hidden');
  ${'$'}('mfaCode').value = '';
  ${'$'}('mfaEnrollCode').value = '';
}

${'$'}('mfaCancelBtn').onclick = resetLoginForms;
${'$'}('mfaEnrollCancelBtn').onclick = resetLoginForms;

${'$'}('loginForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    const res = await api('/api/auth/login', {method: 'POST', body: JSON.stringify({
      username: ${'$'}('loginUser').value, password: ${'$'}('loginPass').value
    })});
    if (res.mfaRequired) {
      pendingChallenge = res.challengeToken;
      ${'$'}('loginForm').classList.add('hidden');
      ${'$'}('mfaVerifyForm').classList.remove('hidden');
      ${'$'}('mfaCode').focus();
      return;
    }
    if (res.mfaEnrollmentRequired) {
      pendingChallenge = res.challengeToken;
      ${'$'}('mfaEnrollSecret').textContent = res.totpSecret || '';
      ${'$'}('mfaEnrollUri').textContent = res.otpauthUri || '';
      ${'$'}('loginForm').classList.add('hidden');
      ${'$'}('mfaEnrollForm').classList.remove('hidden');
      ${'$'}('mfaEnrollCode').focus();
      return;
    }
    resetLoginForms();
    await refresh();
  } catch (e) { notify(e.message, false); }
};

${'$'}('mfaVerifyForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    await api('/api/auth/mfa/verify', {method: 'POST', body: JSON.stringify({
      challengeToken: pendingChallenge, code: ${'$'}('mfaCode').value
    })});
    resetLoginForms();
    await refresh();
  } catch (e) { notify(e.message, false); }
};

${'$'}('mfaEnrollForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    await api('/api/auth/mfa/enroll', {method: 'POST', body: JSON.stringify({
      challengeToken: pendingChallenge, code: ${'$'}('mfaEnrollCode').value
    })});
    resetLoginForms();
    notify('MFA enabled and signed in.');
    await refresh();
  } catch (e) { notify(e.message, false); }
};

${'$'}('securityForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    await api('/api/admin/settings', {method: 'PATCH', body: JSON.stringify({
      mfaPolicy: ${'$'}('mfaPolicySelect').value
    })});
    notify('MFA policy updated.');
  } catch (e) { notify(e.message, false); }
};

${'$'}('logoutBtn').onclick = async () => { await api('/api/auth/logout', {method: 'POST'}); me = null; await refresh(); };

${'$'}('inviteForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    const res = await api('/api/admin/invites', {method: 'POST', body: JSON.stringify({
      label: ${'$'}('invLabel').value, role: ${'$'}('invRole').value, expiresInHours: Number(${'$'}('invHours').value || 168)
    })});
    const out = ${'$'}('inviteOut');
    out.classList.remove('hidden');
    out.innerHTML = 'Single-use invite link: <span class="mono"></span> ';
    out.querySelector('span').textContent = res.url;
    const copy = document.createElement('button'); copy.className = 'secondary'; copy.textContent = 'Copy';
    copy.onclick = () => navigator.clipboard?.writeText(res.url);
    out.appendChild(copy);
    ${'$'}('invLabel').value = '';
    await loadInvites();
  } catch (e) { notify(e.message, false); }
};

${'$'}('userForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    await api('/api/admin/users', {method: 'POST', body: JSON.stringify({
      username: ${'$'}('uName').value, displayName: ${'$'}('uDisplay').value, password: ${'$'}('uPass').value, role: ${'$'}('uRole').value
    })});
    ${'$'}('userForm').reset();
    notify('User added.');
    await loadUsers();
  } catch (e) { notify(e.message, false); }
};

async function loadMcpTokens() {
  const tokens = await api('/api/admin/mcp-tokens');
  const tbody = ${'$'}('mcpBody');
  tbody.innerHTML = '';
  for (const t of tokens) {
    const tr = document.createElement('tr');
    const lbl = document.createElement('td'); lbl.textContent = t.label;
    const st = document.createElement('td');
    st.innerHTML = '<span class="badge ' + (t.revoked ? 'off' : '') + '"></span>';
    st.firstChild.textContent = t.revoked ? 'Revoked' : 'Active';
    const cr = document.createElement('td'); cr.textContent = fmtDate(t.createdAtMillis);
    const lu = document.createElement('td'); lu.textContent = t.lastUsedAtMillis ? fmtDate(t.lastUsedAtMillis) : 'Never';
    const act = document.createElement('td');
    if (!t.revoked) {
      const rev = document.createElement('button'); rev.className = 'danger'; rev.textContent = 'Revoke';
      rev.onclick = async () => {
        try { await api('/api/admin/mcp-tokens/' + t.id, {method: 'DELETE'}); await loadMcpTokens(); }
        catch (e) { notify(e.message, false); }
      };
      act.appendChild(rev);
    }
    tr.append(lbl, st, cr, lu, act);
    tbody.appendChild(tr);
  }
}

async function loadSnapshots() {
  const list = await api('/api/admin/snapshots');
  const tbody = ${'$'}('snapshotsBody');
  tbody.innerHTML = '';
  for (const s of list) {
    const tr = document.createElement('tr');
    const id = document.createElement('td'); id.className = 'mono'; id.textContent = s.id;
    const g = document.createElement('td'); g.textContent = s.gameId;
    const u = document.createElement('td'); u.textContent = s.username ? '@' + s.username : '—';
    const n = document.createElement('td'); n.textContent = s.note || s.summary || '—';
    const ev = document.createElement('td'); ev.textContent = String(s.eventCount || 0);
    const cr = document.createElement('td'); cr.textContent = fmtDate(s.createdAtMillis);
    const act = document.createElement('td');
    const del = document.createElement('button'); del.className = 'danger'; del.textContent = 'Delete';
    del.onclick = async () => {
      try { await api('/api/debug/snapshots/' + s.id, {method: 'DELETE'}); await loadSnapshots(); }
      catch (e) { notify(e.message, false); }
    };
    act.appendChild(del);
    tr.append(id, g, u, n, ev, cr, act);
    tbody.appendChild(tr);
  }
}

${'$'}('mcpForm').onsubmit = async ev => {
  ev.preventDefault();
  try {
    const res = await api('/api/admin/mcp-tokens', {method: 'POST', body: JSON.stringify({
      label: ${'$'}('mcpLabel').value
    })});
    const out = ${'$'}('mcpOut');
    out.classList.remove('hidden');
    out.innerHTML = 'MCP endpoint: <span class="mono"></span><br>Bearer token (save now, shown once): <span class="mono"></span> ';
    const spans = out.querySelectorAll('span');
    spans[0].textContent = res.endpointUrl;
    spans[1].textContent = res.token;
    const copy = document.createElement('button'); copy.className = 'secondary'; copy.textContent = 'Copy token';
    copy.onclick = () => navigator.clipboard?.writeText(res.token);
    out.appendChild(copy);
    ${'$'}('mcpLabel').value = '';
    await loadMcpTokens();
  } catch (e) { notify(e.message, false); }
};

refresh();
</script>
</body></html>"""

    fun inviteHtml(): String = """<!doctype html>
<html lang="en"><head>
<meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Accept Invite — Pro Libertate Games</title>
<style>$SHARED_STYLE</style>
</head><body>
<div class="tartan"></div>
<main class="narrow">
  <h1>Join Pro Libertate Games</h1>
  <p class="sub">Use your single-use invite link to create your account.</p>
  <div id="banner" class="msg hidden"></div>
  <section class="card">
    <form id="form">
      <label for="code">Invite Code</label>
      <input id="code" required>
      <label for="user">Username</label>
      <input id="user" required minlength="3" maxlength="32" autocomplete="username">
      <label for="disp">Display Name</label>
      <input id="disp" maxlength="64" placeholder="Shown at game tables">
      <label for="pass">Password (min 8 characters)</label>
      <input id="pass" type="password" required minlength="8" autocomplete="new-password">
      <label for="pass2">Confirm Password</label>
      <input id="pass2" type="password" required minlength="8" autocomplete="new-password">
      <div style="margin-top:1rem"><button type="submit">Create Account</button></div>
    </form>
  </section>
</main>
<script>
const params = new URLSearchParams(location.search);
if (params.get('code')) document.getElementById('code').value = params.get('code');
document.getElementById('form').onsubmit = async ev => {
  ev.preventDefault();
  const b = document.getElementById('banner');
  const p1 = document.getElementById('pass').value;
  const p2 = document.getElementById('pass2').value;
  if (p1 !== p2) { b.textContent = 'Passwords do not match.'; b.className = 'msg err'; return; }
  const res = await fetch('/api/auth/accept-invite', {
    method: 'POST', credentials: 'same-origin',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({
      code: document.getElementById('code').value,
      username: document.getElementById('user').value,
      displayName: document.getElementById('disp').value,
      password: p1,
    }),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) { b.textContent = data.error || 'Could not redeem invite.'; b.className = 'msg err'; return; }
  location.href = '/';
};
</script>
</body></html>"""
}

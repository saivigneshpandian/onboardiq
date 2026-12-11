/* OnboardIQ dashboard: vanilla JS over the REST API. No framework, no build step. */
'use strict';

// ============================================================ helpers

/** Calls the API; throws an Error carrying the server's message on any non-2xx response. */
async function api(method, url, body) {
    const options = { method, headers: { Accept: 'application/json' } };
    if (body !== undefined) {
        options.headers['Content-Type'] = 'application/json';
        options.body = JSON.stringify(body);
    }
    const res = await fetch(url, options);
    if (res.status === 204) return null;
    const data = await res.json().catch(() => null);
    if (!res.ok) {
        const err = new Error((data && data.message) || `${res.status} ${res.statusText}`);
        err.status = res.status;
        throw err;
    }
    return data;
}

const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
const ZONE = 'Asia/Kolkata';
const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

function esc(value) {
    return String(value ?? '').replace(/[&<>"']/g, c =>
        ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

const ICONS = {
    pause: '<svg viewBox="0 0 24 24"><path d="M9 6v12M15 6v12"/></svg>',
    play: '<svg viewBox="0 0 24 24"><path d="M8 5.5v13l10-6.5z"/></svg>',
    trash: '<svg viewBox="0 0 24 24"><path d="M4.5 7h15M10 11v6M14 11v6M6.5 7l.8 11.2a2 2 0 0 0 2 1.8h5.4a2 2 0 0 0 2-1.8L17.5 7M9.5 7V5.5a1.5 1.5 0 0 1 1.5-1.5h2a1.5 1.5 0 0 1 1.5 1.5V7"/></svg>',
    users: '<svg viewBox="0 0 24 24"><circle cx="9" cy="8.5" r="3.5"/><path d="M2.75 19.5c.9-3.2 3.3-5 6.25-5s5.35 1.8 6.25 5"/><path d="M15.5 5.3a3.5 3.5 0 0 1 0 6.4"/><path d="M17.6 14.8c1.8.6 3 2.1 3.65 4.7"/></svg>',
    inbox: '<svg viewBox="0 0 24 24"><path d="M3.5 13.5l2.6-7.2A2 2 0 0 1 8 5h8a2 2 0 0 1 1.9 1.3l2.6 7.2V18a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18z"/><path d="M3.5 13.5H8l1.5 2.5h5l1.5-2.5h4.5"/></svg>',
    filter: '<svg viewBox="0 0 24 24"><path d="M4 6h16M7 12h10M10 18h4"/></svg>',
    plus: '<svg viewBox="0 0 24 24"><path d="M12 5v14M5 12h14"/></svg>'
};

function badge(status) {
    return `<span class="badge badge-${esc(status)}">${esc(status)}</span>`;
}

/** Stable pastel hue per person, so the same user always gets the same monogram colour. */
function hueFor(text) {
    let h = 0;
    for (const ch of String(text)) h = (h * 31 + ch.charCodeAt(0)) % 360;
    return h;
}

function initials(name) {
    const parts = String(name || '?').trim().split(/\s+/);
    return ((parts[0]?.[0] || '') + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
}

function avatar(name, seed, size = '') {
    return `<span class="avatar ${size}" style="--hue:${hueFor(seed || name)}" aria-hidden="true">${esc(initials(name))}</span>`;
}

/** yyyy-mm-dd for a Date (or now) in Asia/Kolkata. */
function istDate(d = new Date()) {
    return new Intl.DateTimeFormat('en-CA', { timeZone: ZONE }).format(d);
}

function fmtDateTime(iso) {
    if (!iso) return '--';
    return new Date(iso).toLocaleString('en-IN', {
        timeZone: ZONE, day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
    });
}

function fmtDate(isoDate) {
    if (!isoDate) return '--';
    const [y, m, d] = isoDate.split('-').map(Number);
    return new Date(Date.UTC(y, m - 1, d)).toLocaleDateString('en-IN', { timeZone: 'UTC', day: '2-digit', month: 'short', year: 'numeric' });
}

function timeAgo(iso) {
    const s = Math.max(0, (Date.now() - new Date(iso).getTime()) / 1000);
    if (s < 45) return 'just now';
    if (s < 3600) return `${Math.round(s / 60)}m ago`;
    if (s < 86400) return `${Math.round(s / 3600)}h ago`;
    return fmtDateTime(iso).split(',')[0];
}

/** Counts a number up from its current value: a small cue that the figure is live. */
function countUp(el, to) {
    const from = Number(el.dataset.value || 0);
    el.dataset.value = to;
    el.classList.remove('loading');
    if (reduceMotion || from === to) { el.textContent = to; return; }
    const start = performance.now(), dur = 700;
    const tick = (now) => {
        const t = Math.min(1, (now - start) / dur);
        const eased = 1 - Math.pow(1 - t, 3);
        el.textContent = Math.round(from + (to - from) * eased);
        if (t < 1) requestAnimationFrame(tick);
    };
    requestAnimationFrame(tick);
}

function showPageError(message) {
    const el = $('#page-error');
    if (!el) return;
    el.textContent = message || '';
    el.hidden = !message;
}

let toastTimer;
function toast(message, isError = false) {
    let el = $('.toast');
    if (!el) {
        el = document.createElement('div');
        el.className = 'toast';
        el.setAttribute('role', 'status');
        document.body.appendChild(el);
    }
    el.textContent = message;
    el.classList.toggle('error', isError);
    requestAnimationFrame(() => el.classList.add('show'));
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2800);
}

function skeletonRows(cols, rows = 4) {
    const widths = ['72%', '48%', '60%', '38%', '54%', '30%'];
    return Array.from({ length: rows }, (_, r) =>
        `<tr class="skeleton-row">${Array.from({ length: cols }, (_, c) =>
            `<td><div class="skeleton" style="width:${widths[(r + c) % widths.length]}"></div></td>`).join('')}</tr>`).join('');
}

function emptyRow(cols, icon, title, text, action = '') {
    return `<tr class="empty-row"><td colspan="${cols}"><div class="empty">
        <span class="empty-icon">${ICONS[icon]}</span><b>${title}</b><p>${text}</p>${action}</div></td></tr>`;
}

/** Wires a segmented control; calls onChange(status) when the selection changes. */
function segmented(root, initial, onChange) {
    const select = (value) => {
        $$('button', root).forEach(b => b.setAttribute('aria-selected', String(b.dataset.status === value)));
    };
    select(initial);
    root.addEventListener('click', (e) => {
        const b = e.target.closest('button[data-status]');
        if (!b) return;
        select(b.dataset.status);
        onChange(b.dataset.status);
    });
}

function setCounts(root, counts) {
    $$('[data-count]', root).forEach(el => { el.textContent = counts[el.dataset.count] ?? 0; });
}

// ---------- form validation: browser constraints first, messages under each field

const MESSAGES = {
    valueMissing: 'This field is required.',
    typeMismatch: 'Enter a valid email address.',
    tooLong: 'Too long.',
    rangeUnderflow: 'Must be 1 or more.',
    stepMismatch: 'Use a whole number.',
    badInput: 'Enter a valid value.'
};

function fieldError(form, name, message) {
    const el = $(`.field-error[data-for="${name}"]`, form);
    if (el) el.textContent = message || '';
    const input = form.elements[name];
    if (input && input.classList) input.classList.toggle('invalid', !!message);
}

function validate(form) {
    let ok = true;
    for (const input of form.elements) {
        if (!input.name || input.type === 'hidden' || input.type === 'checkbox' || input.tagName === 'BUTTON') continue;
        if (typeof input.value === 'string' && input.required && input.value.trim() === '') input.value = '';
        let message = '';
        if (!input.checkValidity()) {
            const key = Object.keys(MESSAGES).find(k => input.validity[k]);
            message = key ? MESSAGES[key] : input.validationMessage;
            ok = false;
        }
        fieldError(form, input.name, message);
    }
    return ok;
}

function setFormError(form, message) {
    const el = $('.form-error', form);
    el.textContent = message || '';
    el.hidden = !message;
    if (message) { el.style.animation = 'none'; void el.offsetWidth; el.style.animation = ''; }
}

// ---------- sidebar: countdown to the next 09:00 IST run

function startScheduleClock() {
    const el = $('#next-run');
    if (!el) return;
    const update = () => {
        const parts = Object.fromEntries(new Intl.DateTimeFormat('en-GB', {
            timeZone: ZONE, hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false
        }).formatToParts(new Date()).map(p => [p.type, Number(p.value)]));
        const nowSec = (parts.hour % 24) * 3600 + parts.minute * 60 + parts.second;
        let diff = 9 * 3600 - nowSec;
        if (diff <= 0) diff += 86400;
        const h = Math.floor(diff / 3600), m = Math.floor((diff % 3600) / 60);
        el.textContent = `${h}h ${String(m).padStart(2, '0')}m`;
    };
    update();
    setInterval(update, 30_000);
}

// ============================================================ Overview

async function initOverview() {
    const today = istDate();
    $('#today-label').textContent = new Date().toLocaleDateString('en-IN', {
        timeZone: ZONE, weekday: 'long', day: 'numeric', month: 'long'
    });
    const button = $('#run-job');
    const runTile = $('#run-tile');

    async function load() {
        try {
            const [stats, users, templates, logs] = await Promise.all([
                api('GET', '/api/stats'), api('GET', '/api/users'), api('GET', '/api/templates'), api('GET', '/api/logs')
            ]);
            countUp($('#stat-active'), stats.usersByStatus.ACTIVE ?? 0);
            countUp($('#stat-sent'), stats.sentToday);
            countUp($('#stat-failed'), stats.failedToday);
            countUp($('#stat-completed'), stats.usersByStatus.COMPLETED ?? 0);
            $('#stat-paused').textContent = stats.usersByStatus.PAUSED ?? 0;
            $('.tile-fail').classList.toggle('has-failures', stats.failedToday > 0);
            renderDayBars(users, templates, logs);
            renderSpark(logs, today);
            renderActivity(logs);
            showPageError('');
        } catch (e) {
            showPageError(`Could not load the overview: ${e.message}`);
        }
    }

    function renderDayBars(users, templates, logs) {
        const days = templates.filter(t => t.active).map(t => t.dayNumber).sort((a, b) => a - b);
        const active = users.filter(u => u.status === 'ACTIVE');
        const box = $('#daybars');
        if (days.length === 0) {
            box.innerHTML = '<div class="empty compact"><b>No active templates</b><p>Add one on the Templates page.</p></div>';
            $('#sequence-foot').textContent = '';
            return;
        }
        const counts = days.map(d => active.filter(u => u.currentDay === d).length);
        const max = Math.max(1, ...counts);
        box.innerHTML = days.map((d, i) => `
            <div class="daybar ${counts[i] ? '' : 'is-zero'}" title="Day ${d}: ${counts[i]} user(s)">
                <span class="daybar-count">${counts[i]}</span>
                <span class="daybar-track"><span class="daybar-fill" style="--h:0"></span></span>
                <span class="daybar-label">D${d}</span>
            </div>`).join('');
        requestAnimationFrame(() => requestAnimationFrame(() => {
            $$('.daybar-fill', box).forEach((el, i) => { el.style.setProperty('--h', counts[i] / max); });
        }));

        const handled = new Set(logs
            .filter(l => l.status !== 'FAILED' || l.attempts >= 3)
            .map(l => `${l.userId}:${l.dayNumber}`));
        const due = active.filter(u => days.includes(u.currentDay) && !handled.has(`${u.id}:${u.currentDay}`)).length;
        const notStarted = active.filter(u => u.currentDay < 1).length;
        $('#sequence-foot').textContent =
            `${due} due on the next run` + (notStarted ? ` · ${notStarted} not started yet` : '');
    }

    function renderSpark(logs, todayKey) {
        const keys = [];
        const base = new Date(`${todayKey}T12:00:00+05:30`);
        for (let i = 6; i >= 0; i--) keys.push(istDate(new Date(base.getTime() - i * 86400000)));
        const counts = keys.map(k => logs.filter(l => l.status === 'SENT' && l.sentAt && istDate(new Date(l.sentAt)) === k).length);
        const max = Math.max(1, ...counts);
        const W = 140, H = 36, step = W / (keys.length - 1);
        const pts = counts.map((c, i) => [i * step, H - 3 - (c / max) * (H - 8)]);
        const line = pts.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ');
        $('#spark').innerHTML = `
            <defs><linearGradient id="spark-fill" x1="0" x2="0" y1="0" y2="1">
                <stop offset="0" stop-color="#0f7a5c" stop-opacity=".18"/><stop offset="1" stop-color="#0f7a5c" stop-opacity="0"/>
            </linearGradient></defs>
            <path class="area" d="${line} L${W},${H} L0,${H} Z"/>
            <path class="line" pathLength="1" d="${line}"/>`;
        const week = counts.reduce((a, b) => a + b, 0);
        $('#spark-foot').textContent = `${week} sent in the last 7 days`;
    }

    function renderActivity(logs) {
        const list = $('#activity');
        const recent = logs.slice(0, 6);
        if (recent.length === 0) {
            list.innerHTML = `<li class="empty compact" style="display:grid"><span class="empty-icon">${ICONS.inbox}</span>
                <b>Nothing sent yet</b><p>Add a user with today's date, then run the job.</p></li>`;
            return;
        }
        list.classList.add('stagger');
        list.innerHTML = recent.map((l, i) => `
            <li style="--i:${i}">
                ${avatar(l.userName, l.userEmail, 'sm')}
                <span class="who"><b>${esc(l.userName)}</b><span>Day ${l.dayNumber}${l.attempts > 1 ? ` · attempt ${l.attempts}` : ''}</span></span>
                ${badge(l.status)}
                <time datetime="${esc(l.sentAt)}">${l.sentAt ? timeAgo(l.sentAt) : '--'}</time>
            </li>`).join('');
    }

    button.addEventListener('click', async () => {
        button.disabled = true;
        $('span', button).textContent = 'Running';
        runTile.classList.add('running');
        try {
            const r = await api('POST', '/api/jobs/run');
            $('#run-result').hidden = false;
            countUp($('#run-due'), r.due);
            countUp($('#run-sent'), r.sent);
            countUp($('#run-failed'), r.failed);
            countUp($('#run-skipped'), r.skippedAlreadySent);
            $('#run-at').textContent = fmtDateTime(r.runAt);
            toast(r.sent || r.failed ? `Sent ${r.sent}, failed ${r.failed}` : `Nothing new to send · ${r.skippedAlreadySent} already sent`, r.failed > 0);
            await load();
        } catch (e) {
            toast(`Job failed: ${e.message}`, true);
        } finally {
            button.disabled = false;
            $('span', button).textContent = 'Run job now';
            runTile.classList.remove('running');
        }
    });

    $$('[data-skeleton]').forEach(el => el.classList.add('loading'));
    await load();
}

// ============================================================ Users

async function initUsers() {
    const form = $('#user-form');
    const f = form.elements;
    const rows = $('#user-rows');
    const filterRoot = $('#user-filter');
    const drawer = $('#drawer');
    const backdrop = $('#drawer-backdrop');
    let users = [];
    let lastDay = 0;
    let filter = '';
    let opener = null;

    function openDrawer() {
        opener = document.activeElement;
        form.reset();
        $$('.field-error', form).forEach(e => { e.textContent = ''; });
        $$('.invalid', form).forEach(e => e.classList.remove('invalid'));
        setFormError(form, '');
        f.signupDate.value = istDate();
        f.signupDate.max = istDate();
        drawer.hidden = false;
        backdrop.hidden = false;
        drawer.classList.remove('closing');
        backdrop.classList.remove('closing');
        setTimeout(() => f.name.focus(), 50);
    }

    function closeDrawer() {
        if (drawer.hidden) return;
        drawer.classList.add('closing');
        backdrop.classList.add('closing');
        setTimeout(() => { drawer.hidden = true; backdrop.hidden = true; opener?.focus?.(); }, reduceMotion ? 0 : 280);
    }

    $('#open-drawer').addEventListener('click', openDrawer);
    $('#close-drawer').addEventListener('click', closeDrawer);
    $('#cancel-drawer').addEventListener('click', closeDrawer);
    backdrop.addEventListener('click', closeDrawer);
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeDrawer(); });

    function progressCell(u) {
        if (u.currentDay < 1) {
            return `<div class="progress"><span class="progress-text">Starts ${fmtDate(u.signupDate)}</span></div>`;
        }
        const n = Math.max(lastDay, 1);
        const finished = u.status === 'COMPLETED' || u.currentDay > n;
        const day = Math.min(u.currentDay, n);
        const steps = Array.from({ length: n }, (_, i) => {
            const cls = finished || i < day - 1 ? 'done' : i === day - 1 ? 'now' : '';
            return `<i class="${cls}"></i>`;
        }).join('');
        const text = finished
            ? (u.status === 'COMPLETED' ? 'Finished' : `Day <span class="mono">${u.currentDay}</span> · past the end`)
            : `Day <span class="mono">${u.currentDay}</span> of <span class="mono">${n}</span>`;
        return `<div class="progress"><span class="progress-text">${text}</span><span class="steps">${steps}</span></div>`;
    }

    function render() {
        const counts = { ALL: users.length, ACTIVE: 0, PAUSED: 0, COMPLETED: 0 };
        users.forEach(u => { counts[u.status]++; });
        setCounts(filterRoot, counts);

        const shown = filter ? users.filter(u => u.status === filter) : users;
        if (users.length === 0) {
            rows.innerHTML = emptyRow(5, 'users', 'No one in the sequence yet',
                'Add a user with today\'s date and they get the Day 1 email on the next run.',
                `<button class="btn btn-primary" type="button" data-open-drawer>${ICONS.plus}<span>Add user</span></button>`);
            return;
        }
        if (shown.length === 0) {
            rows.innerHTML = emptyRow(5, 'filter', `No ${filter.toLowerCase()} users`, 'Try another filter.');
            return;
        }
        rows.classList.add('stagger');
        rows.innerHTML = shown.map((u, i) => {
            const toggle = u.status === 'ACTIVE'
                ? `<button class="icon-btn" data-action="pause" data-id="${u.id}" title="Pause" aria-label="Pause ${esc(u.name)}">${ICONS.pause}</button>`
                : u.status === 'PAUSED'
                    ? `<button class="icon-btn" data-action="resume" data-id="${u.id}" title="Resume" aria-label="Resume ${esc(u.name)}">${ICONS.play}</button>`
                    : '';
            return `<tr style="--i:${i}" data-row="${u.id}">
                <td><div class="person">${avatar(u.name, u.email)}
                    <span class="person-text"><b>${esc(u.name)}</b><span>${esc(u.email)}${u.role ? ' · ' + esc(u.role) : ''}</span></span></div></td>
                <td class="muted">${fmtDate(u.signupDate)}</td>
                <td>${progressCell(u)}</td>
                <td>${badge(u.status)}</td>
                <td><div class="actions">${toggle}
                    <button class="icon-btn danger" data-action="delete" data-id="${u.id}" data-name="${esc(u.name)}" title="Delete" aria-label="Delete ${esc(u.name)}">${ICONS.trash}</button>
                </div></td>
            </tr>`;
        }).join('');
    }

    async function load() {
        try {
            const [list, templates] = await Promise.all([api('GET', '/api/users'), api('GET', '/api/templates')]);
            users = list;
            lastDay = Math.max(0, ...templates.filter(t => t.active).map(t => t.dayNumber));
            render();
            showPageError('');
        } catch (e) {
            rows.innerHTML = '';
            showPageError(`Could not load users: ${e.message}`);
        }
    }

    segmented(filterRoot, '', (s) => { filter = s; render(); });

    form.addEventListener('input', (e) => { if (e.target.name) fieldError(form, e.target.name, ''); setFormError(form, ''); });
    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        let ok = validate(form);
        if (f.signupDate.value && f.signupDate.value > istDate()) {
            fieldError(form, 'signupDate', 'Signup date cannot be in the future.');
            ok = false;
        }
        if (!ok) return;
        const submit = $('button[type="submit"]', form);
        submit.disabled = true;
        try {
            const user = await api('POST', '/api/users', {
                name: f.name.value.trim(),
                email: f.email.value.trim(),
                role: f.role.value.trim() || null,
                signupDate: f.signupDate.value
            });
            closeDrawer();
            toast(`Added ${user.name} · Day ${user.currentDay}`);
            await load();
        } catch (e) {
            setFormError(form, e.message); // server message on 400 / 409
            if (e.status === 409) fieldError(form, 'email', 'Use a different email.');
        } finally {
            submit.disabled = false;
        }
    });

    rows.addEventListener('click', async (event) => {
        if (event.target.closest('[data-open-drawer]')) { openDrawer(); return; }
        const btn = event.target.closest('button[data-action]');
        if (!btn) return;
        const id = btn.dataset.id;
        try {
            if (btn.dataset.action === 'delete') {
                if (!confirm(`Delete ${btn.dataset.name} and their send history? This cannot be undone.`)) return;
                await api('DELETE', `/api/users/${id}`);
                const tr = rows.querySelector(`tr[data-row="${id}"]`);
                if (tr && !reduceMotion) { tr.classList.add('leaving'); await new Promise(r => setTimeout(r, 280)); }
                toast(`Deleted ${btn.dataset.name}`);
            } else {
                const status = btn.dataset.action === 'pause' ? 'PAUSED' : 'ACTIVE';
                const u = await api('PATCH', `/api/users/${id}/status`, { status });
                toast(status === 'PAUSED' ? `Paused ${u.name}` : `${u.name} resumes at Day ${u.currentDay}`);
            }
            rows.classList.remove('stagger');
            await load();
        } catch (e) {
            toast(e.message, true);
        }
    });

    rows.innerHTML = skeletonRows(5);
    await load();
}

// ============================================================ Templates

async function initTemplates() {
    const form = $('#template-form');
    const f = form.elements;
    const list = $('#template-rows');
    const submit = $('#template-submit');
    let templates = [];

    const sample = { name: 'Asha Rao', role: 'Product Manager' };
    const render = (text, day) => text.replace(/\{\{\s*(\w+)\s*}}/g, (match, key) => {
        const k = key.toLowerCase();
        if (k === 'name') return sample.name;
        if (k === 'role') return sample.role;
        if (k === 'day') return day || '?';
        return match; // unknown placeholders stay as written, like on the server
    });

    function updatePreview() {
        const day = f.dayNumber.value;
        $('#preview-day').textContent = `Day ${day || '--'}`;
        $('#preview-subject').textContent = f.subject.value ? render(f.subject.value, day) : 'Subject appears here';
        $('#preview-body').textContent = f.body.value ? render(f.body.value, day) : 'Start typing the body to see it rendered for Asha.';
        $('.switch-text', form).textContent = f.active.checked ? 'Active' : 'Off';
    }

    function clearErrors() {
        $$('.field-error', form).forEach(e => { e.textContent = ''; });
        $$('.invalid', form).forEach(e => e.classList.remove('invalid'));
        setFormError(form, '');
    }

    function highlight(id) {
        $$('.timeline-item', list).forEach(el => el.classList.toggle('selected', el.dataset.id === String(id)));
    }

    function newTemplate() {
        form.reset();
        f.id.value = '';
        f.active.checked = true;
        f.dayNumber.value = templates.length ? Math.max(...templates.map(t => t.dayNumber)) + 1 : 1;
        $('#template-form-eyebrow').textContent = 'New template';
        $('#template-form-title').textContent = `Add day ${f.dayNumber.value}`;
        submit.textContent = 'Add template';
        clearErrors();
        highlight(null);
        updatePreview();
    }

    function edit(id) {
        const t = templates.find(x => String(x.id) === String(id));
        if (!t) return;
        f.id.value = t.id;
        f.dayNumber.value = t.dayNumber;
        f.subject.value = t.subject;
        f.body.value = t.body;
        f.active.checked = t.active;
        $('#template-form-eyebrow').textContent = `Day ${t.dayNumber}`;
        $('#template-form-title').textContent = 'Edit template';
        submit.textContent = 'Save changes';
        clearErrors();
        highlight(t.id);
        updatePreview();
    }

    async function load() {
        try {
            templates = await api('GET', '/api/templates');
            if (templates.length === 0) {
                list.innerHTML = `<li class="empty compact"><b>No templates yet</b><p>Add Day 1 to start the sequence.</p></li>`;
            } else {
                list.classList.add('stagger');
                list.innerHTML = templates.map((t, i) => `
                    <li style="--i:${i}">
                        <button type="button" class="timeline-item ${t.active ? '' : 'off'}" data-id="${t.id}">
                            <span class="node">${t.dayNumber}</span>
                            <span class="timeline-text">
                                <b>${esc(render(t.subject, t.dayNumber))}</b>
                                <span>${t.active ? badge('ACTIVE') : '<span class="badge badge-OFF">Off</span>'}</span>
                            </span>
                        </button>
                    </li>`).join('');
            }
            highlight(f.id.value);
            showPageError('');
        } catch (e) {
            list.innerHTML = '';
            showPageError(`Could not load templates: ${e.message}`);
        }
    }

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!validate(form)) return;
        const payload = {
            dayNumber: Number(f.dayNumber.value),
            subject: f.subject.value.trim(),
            body: f.body.value,
            active: f.active.checked
        };
        submit.disabled = true;
        try {
            const id = f.id.value;
            const saved = id
                ? await api('PUT', `/api/templates/${id}`, payload)
                : await api('POST', '/api/templates', payload);
            toast(id ? `Saved day ${saved.dayNumber}` : `Added day ${saved.dayNumber}`);
            list.classList.remove('stagger');
            await load();
            edit(saved.id);
        } catch (e) {
            setFormError(form, e.message); // server message on 400 / 409
            if (e.status === 409) fieldError(form, 'dayNumber', 'Pick another day.');
        } finally {
            submit.disabled = false;
        }
    });

    form.addEventListener('input', (e) => {
        if (e.target.name) fieldError(form, e.target.name, '');
        setFormError(form, '');
        updatePreview();
    });
    list.addEventListener('click', (e) => {
        const item = e.target.closest('.timeline-item');
        if (item) edit(item.dataset.id);
    });
    $('#template-new').addEventListener('click', () => { newTemplate(); f.subject.focus(); });

    await load();
    if (templates.length) edit(templates[0].id); else newTemplate();
}

// ============================================================ Send log

async function initLogs() {
    const rows = $('#log-rows');
    const filterRoot = $('#log-filter');
    const params = new URLSearchParams(location.search);
    let filter = (params.get('status') || '').toUpperCase();
    let logs = [];

    function render() {
        const counts = { ALL: logs.length, SENT: 0, FAILED: 0, PENDING: 0 };
        logs.forEach(l => { counts[l.status]++; });
        setCounts(filterRoot, counts);

        const shown = filter ? logs.filter(l => l.status === filter) : logs;
        if (logs.length === 0) {
            rows.innerHTML = emptyRow(6, 'inbox', 'No send attempts yet',
                'Every email the job tries is recorded here. Run the job from the Overview page.',
                '<a class="btn btn-ghost" href="/">Go to Overview</a>');
            return;
        }
        if (shown.length === 0) {
            rows.innerHTML = emptyRow(6, 'filter', `No ${filter.toLowerCase()} sends`,
                filter === 'FAILED' ? 'Every attempt went through.' : 'Try another filter.');
            return;
        }
        rows.classList.add('stagger');
        rows.innerHTML = shown.map((l, i) => {
            const dots = [1, 2, 3].map(n => `<i class="${n <= l.attempts ? 'used' : ''}"></i>`).join('');
            return `<tr style="--i:${Math.min(i, 20)}">
                <td class="mono muted">${fmtDateTime(l.sentAt)}</td>
                <td><div class="person">${avatar(l.userName, l.userEmail, 'sm')}
                    <span class="person-text"><b>${esc(l.userName)}</b><span>${esc(l.userEmail)}</span></span></div></td>
                <td><span class="daytag">D${l.dayNumber}</span></td>
                <td>${badge(l.status)}</td>
                <td><span class="attempts ${l.status === 'FAILED' ? 'failed' : ''}" title="${l.attempts} of 3 attempts">${dots}<span class="mono">${l.attempts}/3</span></span></td>
                <td class="error-cell">${l.errorMessage ? esc(l.errorMessage) : ''}</td>
            </tr>`;
        }).join('');
    }

    segmented(filterRoot, filter, (s) => {
        filter = s;
        const url = new URL(location.href);
        if (s) url.searchParams.set('status', s); else url.searchParams.delete('status');
        history.replaceState(null, '', url);
        render();
    });

    rows.innerHTML = skeletonRows(6, 5);
    try {
        logs = await api('GET', '/api/logs');
        render();
        showPageError('');
    } catch (e) {
        rows.innerHTML = '';
        showPageError(`Could not load the send log: ${e.message}`);
    }
}

// ============================================================ boot

document.addEventListener('DOMContentLoaded', () => {
    startScheduleClock();
    const pages = { overview: initOverview, users: initUsers, templates: initTemplates, logs: initLogs };
    const init = pages[document.body.dataset.page];
    if (init) init();
});

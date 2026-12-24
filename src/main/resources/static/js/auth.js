// Log in and sign up on one page, plus one-click demo logins when the server offers them.

import { get, post, session } from '/js/api.js';
import { $, errorText, failure, h, homeFor, renderHeader, ROLE_NAMES, show, withBusy } from '/js/ui.js';

renderHeader('');

const host = $('#auth');
const params = new URLSearchParams(location.search);
let mode = params.get('mode') === 'register' ? 'register' : 'login';
// links such as "List your restaurant" choose the account type in advance (the server still refuses ADMIN)
const wantedRole = params.get('role') in ROLE_NAMES ? params.get('role') : 'CUSTOMER';

let demoAccounts = [];   // filled by loadDemoAccounts(); stays empty on a site without the demo

const DEMO_LABELS = {
    CUSTOMER: ['Customer', 'Browse, order and track food'],
    RESTAURANT_OWNER: ['Restaurant owner', 'Accept orders and edit menus'],
    DELIVERY_PARTNER: ['Delivery partner', 'Pick up and deliver orders'],
};

/**
 * Where to go after logging in. Only addresses on THIS site are accepted ("/orders.html", not "//evil.example" or
 * "https://evil.example"), otherwise a crafted link could send people to another website right after they log in.
 */
function safeNext(role) {
    const next = params.get('next');
    if (next && next.startsWith('/') && !next.startsWith('//') && !next.startsWith('/\\')) {
        return next;
    }
    return homeFor(role);
}

function field(id, label, attributes) {
    return h('div', { class: 'field' }, h('label', { for: id }, label), h('input', { id, name: id, ...attributes }));
}

/** One button per demo account: a click logs in, with nothing to type. */
function demoLogins() {
    if (mode !== 'login' || demoAccounts.length === 0) {
        return null;
    }
    return h('section', { class: 'demo-logins', 'aria-labelledby': 'demo-title' },
        h('h2', { id: 'demo-title' }, 'Just looking? Try a demo account'),
        demoAccounts.map((account) => {
            const [label, hint] = DEMO_LABELS[account.role];
            const button = h('button', { class: 'demo-login', type: 'button' }, h('strong', {}, label), h('span', { class: 'muted small' }, hint));
            button.addEventListener('click', () => withBusy(button, () => demoLogin(account)));
            return button;
        }));
}

async function demoLogin({ email, password }) {
    try {
        const auth = await post('/api/auth/login', { email, password }, { auth: false });
        session.save(auth);
        // The page someone came from is nearly always a customer page, so the other roles go to their own dashboard.
        location.href = auth.user.role === 'CUSTOMER' ? safeNext(auth.user.role) : homeFor(auth.user.role);
    } catch (error) {
        failure(error);
    }
}

async function loadDemoAccounts() {
    try {
        demoAccounts = await get('/api/auth/demo-accounts', { auth: false });
    } catch {
        return;   // the normal login works without them
    }
    const section = demoLogins();
    if (section) {
        host.append(section);   // added below the form, so nothing already typed is lost
    }
}

function render() {
    const message = params.get('expired') ? h('div', { class: 'notice warn' }, 'Your session expired. Please log in again.') : null;
    const error = h('div', { class: 'notice error hidden', role: 'alert', id: 'form-error' });

    const form = mode === 'login'
        ? h('form', { class: 'card', onsubmit: (event) => submit(event, '/api/auth/login') },
            h('h1', {}, 'Welcome back'),
            field('email', 'Email', { type: 'email', required: true, autocomplete: 'email' }),
            field('password', 'Password', { type: 'password', required: true, autocomplete: 'current-password' }),
            error,
            h('button', { class: 'btn block large', type: 'submit' }, 'Log in'))
        : h('form', { class: 'card', onsubmit: (event) => submit(event, '/api/auth/register') },
            h('h1', {}, 'Create your account'),
            field('fullName', 'Full name', { type: 'text', required: true, maxlength: 120, autocomplete: 'name' }),
            field('email', 'Email', { type: 'email', required: true, maxlength: 255, autocomplete: 'email' }),
            field('phone', 'Phone (optional)', { type: 'tel', maxlength: 20, autocomplete: 'tel' }),
            field('password', 'Password (8 characters or more)', { type: 'password', required: true, minlength: 8, maxlength: 72, autocomplete: 'new-password' }),
            h('div', { class: 'field' },
                h('label', { for: 'role' }, 'I want to'),
                h('select', { id: 'role', name: 'role' },
                    h('option', { value: 'CUSTOMER' }, 'Order food'),
                    h('option', { value: 'RESTAURANT_OWNER', selected: wantedRole === 'RESTAURANT_OWNER' }, 'Run a restaurant'),
                    h('option', { value: 'DELIVERY_PARTNER', selected: wantedRole === 'DELIVERY_PARTNER' }, 'Deliver orders'))),
            error,
            h('button', { class: 'btn block large', type: 'submit' }, 'Sign up'));

    const switcher = mode === 'login'
        ? h('p', { class: 'muted' }, 'New here? ', h('a', { href: '#', onclick: (event) => switchTo(event, 'register') }, 'Create an account'))
        : h('p', { class: 'muted' }, 'Already have an account? ', h('a', { href: '#', onclick: (event) => switchTo(event, 'login') }, 'Log in'));

    document.title = mode === 'login' ? 'Thali - Log in' : 'Thali - Sign up';
    show(host, message, form, switcher, demoLogins());
    $('input', form).focus();
}

function switchTo(event, newMode) {
    event.preventDefault();
    mode = newMode;
    render();
}

async function submit(event, url) {
    event.preventDefault();
    const form = event.currentTarget;
    const errorBox = $('#form-error', form);
    errorBox.classList.add('hidden');

    const data = Object.fromEntries(new FormData(form));
    for (const key of Object.keys(data)) {
        data[key] = String(data[key]).trim();
        if (data[key] === '') {
            delete data[key];
        }
    }
    if (data.password === undefined && form.elements.password) {
        data.password = form.elements.password.value;   // never trim or drop a password
    }

    try {
        await withBusy($('button[type="submit"]', form), async () => {
            const auth = await post(url, data, { auth: false });
            session.save(auth);
            location.href = safeNext(auth.user.role);
        });
    } catch (error) {
        errorBox.textContent = errorText(error);
        errorBox.classList.remove('hidden');
    }
}

render();
loadDemoAccounts();

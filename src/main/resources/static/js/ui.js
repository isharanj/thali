// Shared building blocks for every page: building elements safely, formatting, the header, toasts, login checks.
//
// SAFETY RULE: data from the server (restaurant names, notes, addresses...) was typed by users. It is ONLY ever put on
// the page as text (h() turns strings into text nodes), never as markup, so a name like "<script>" is just shown as text.

import { session, api } from '/js/api.js';

/** h('div', { class: 'card' }, 'text', otherElement) builds an element. Strings become text, null/false are skipped. */
export function h(tag, props = {}, ...children) {
    const element = document.createElement(tag);
    for (const [name, value] of Object.entries(props || {})) {
        if (value === null || value === undefined || value === false) {
            continue;
        }
        if (name === 'class') {
            element.className = value;
        } else if (name.startsWith('on') && typeof value === 'function') {
            element.addEventListener(name.slice(2).toLowerCase(), value);
        } else if (value === true) {
            element.setAttribute(name, '');
        } else {
            element.setAttribute(name, value);
        }
    }
    append(element, children);
    return element;
}

function append(parent, children) {
    for (const child of children.flat(Infinity)) {
        if (child === null || child === undefined || child === false) {
            continue;
        }
        parent.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
}

export const $ = (selector, root = document) => root.querySelector(selector);

/** Replaces everything inside `element` with `children`. */
export function show(element, ...children) {
    element.replaceChildren();
    append(element, children);
}

// ---------------------------------------------------------------- formatting

const rupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR' });
const wholeRupees = new Intl.NumberFormat('en-IN', { style: 'currency', currency: 'INR', maximumFractionDigits: 0 });

/** For bills: always two decimals, so columns line up. */
export const money = (amount) => rupees.format(Number(amount || 0));

/** For menus and cards: ₹240 instead of ₹240.00, but ₹240.50 stays exact. */
export const price = (amount) => (Number.isInteger(Number(amount || 0)) ? wholeRupees : rupees).format(Number(amount || 0));

/** `withYear` is for dates that can be far away, such as the end of a coupon. */
export function dateTime(iso, { withYear = false } = {}) {
    if (!iso) {
        return '';
    }
    return new Date(iso).toLocaleString('en-IN', { day: 'numeric', month: 'short', year: withYear ? 'numeric' : undefined, hour: '2-digit', minute: '2-digit' });
}

/** For reviews: the day and year matter, the minute does not. */
export const dateOnly = (iso) => new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'short', year: 'numeric' });

export const ROLE_NAMES = {
    CUSTOMER: 'customer',
    RESTAURANT_OWNER: 'restaurant owner',
    DELIVERY_PARTNER: 'delivery partner',
    ADMIN: 'admin',
};

export function homeFor(role) {
    return { RESTAURANT_OWNER: '/owner.html', DELIVERY_PARTNER: '/delivery.html', ADMIN: '/admin.html' }[role] || '/index.html';
}

// ---------------------------------------------------------------- status badges

const STATUS = {
    order: {
        PLACED: ['Placed', 'info'], ACCEPTED: ['Accepted', 'info'], PREPARING: ['Preparing', 'warn'],
        OUT_FOR_DELIVERY: ['Out for delivery', 'warn'], DELIVERED: ['Delivered', 'ok'], CANCELLED: ['Cancelled', 'bad'],
    },
    payment: {
        PENDING: ['Payment pending', 'warn'], PAID: ['Paid', 'ok'], FAILED: ['Payment failed', 'bad'],
        REFUNDED: ['Refunded', 'neutral'], CANCELLED: ['Payment cancelled', 'neutral'],
    },
    delivery: {
        ASSIGNED: ['Offered to partner', 'warn'], ACCEPTED: ['Partner accepted', 'info'], PICKED_UP: ['Picked up', 'info'],
        DELIVERED: ['Delivered', 'ok'], CANCELLED: ['Cancelled', 'bad'],
    },
    approval: { PENDING: ['Pending approval', 'warn'], APPROVED: ['Approved', 'ok'], REJECTED: ['Rejected', 'bad'] },
};

export function statusLabel(kind, value) {
    return (STATUS[kind][value] || [value])[0];
}

export function badge(kind, value) {
    const [label, tone] = STATUS[kind][value] || [value, 'neutral'];
    return h('span', { class: `badge ${tone}` }, label);
}

// ---------------------------------------------------------------- offers

/** "50% off up to ₹100", "₹75 off" or "Free delivery". Works for a public offer and for the admin's coupon. */
export function offerTitle(offer) {
    const limit = offer.maxDiscount ? ` up to ${price(offer.maxDiscount)}` : '';
    return {
        PERCENTAGE: `${Number(offer.discountValue)}% off${limit}`,
        FLAT: `${price(offer.discountValue)} off`,
        FREE_DELIVERY: 'Free delivery',
    }[offer.type] || offer.code;
}

/**
 * The coupon this shopper picked, remembered while the tab is open: chosen on the home page, used in the cart.
 * It is only a note to ourselves. The server checks the code again for every price and every order.
 */
export const chosenCoupon = {
    get: () => sessionStorage.getItem('thali.coupon') || '',
    set: (code) => (code ? sessionStorage.setItem('thali.coupon', code) : sessionStorage.removeItem('thali.coupon')),
};

// ---------------------------------------------------------------- icons and photos

// Outline icons drawn on a 24 x 24 grid; each entry is a list of SVG path strings.
const ICONS = {
    home: ['M3 11l9-8 9 8', 'M5 9.5V21h14V9.5', 'M10 21v-6h4v6'],
    bag: ['M5 8h14l1 13H4L5 8z', 'M8.5 8V7a3.5 3.5 0 0 1 7 0v1'],
    cart: ['M2.5 4H5l2.4 11.5h10.8L20.5 8H6', 'M9 20h.01', 'M17 20h.01'],
    chart: ['M4 20V10', 'M10 20V4', 'M16 20v-7', 'M21 20H3'],
    search: ['M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14z', 'M20.5 20.5L16 16'],
    pin: ['M12 21s7-6.2 7-11.5A7 7 0 0 0 5 9.5C5 14.8 12 21 12 21z', 'M12 7.5a2 2 0 1 0 0 4 2 2 0 0 0 0-4z'],
    left: ['M15 5l-7 7 7 7'],
    right: ['M9 5l7 7-7 7'],
    check: ['M5 12.5l4.5 4.5L19 7.5'],
    tag: ['M3 11.5V4h7.5L21 14.5 14.5 21 3 11.5z', 'M7.5 8h.01'],
    flame: ['M12 3c.6 4 6 5.6 6 11a6 6 0 0 1-12 0c0-2.2 1-3.7 2.2-4.8.2 1.9 1 2.9 2 3.1C10 9 10.2 6 12 3z'],
    scooter: ['M6 15a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z', 'M18 15a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z', 'M8.5 17.5h7L13.5 5H17', 'M3.5 12h6.5v5.5'],
    chat: ['M4 5h16v11H11l-5 4v-4H4V5z', 'M8.5 10.5h.01', 'M12 10.5h.01', 'M15.5 10.5h.01'],
    send: ['M4 12l16-8-5 16-3.5-6.5L4 12z'],
    close: ['M6 6l12 12', 'M18 6L6 18'],
    star: ['M12 3l2.8 5.8 6.2.9-4.5 4.4 1.1 6.3L12 17.4l-5.6 3 1.1-6.3L3 9.7l6.2-.9L12 3z'],
};

export function icon(name) {
    const namespace = 'http://www.w3.org/2000/svg';
    const svg = document.createElementNS(namespace, 'svg');
    svg.setAttribute('class', 'icon');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('aria-hidden', 'true');
    for (const d of ICONS[name]) {
        const path = document.createElementNS(namespace, 'path');
        path.setAttribute('d', d);
        svg.append(path);
    }
    return svg;
}

/** A photo of `name`. Without an address, or when the picture fails to load, a tile with the first letter takes its place. */
export function photo(url, name, { eager = false } = {}) {
    const tile = () => h('div', { class: 'photo none', 'aria-hidden': 'true' }, name.trim().charAt(0).toUpperCase());
    if (!url) {
        return tile();
    }
    const image = h('img', { class: 'photo', src: url, alt: name, loading: eager ? null : 'lazy', decoding: 'async' });
    image.addEventListener('error', () => image.replaceWith(tile()), { once: true });
    return image;
}

export function vegMark(vegetarian) {
    const label = vegetarian ? 'Vegetarian' : 'Non-vegetarian';
    return h('span', { class: vegetarian ? 'veg' : 'nonveg', title: label, role: 'img', 'aria-label': label });
}

/** A restaurant's average as a small green badge, or "New" while nobody has rated it. */
export function ratingBadge(restaurant) {
    if (!restaurant.ratingCount) {
        return h('span', { class: 'rating new' }, 'New');
    }
    const average = Number(restaurant.rating).toFixed(1);
    return h('span', { class: 'rating', role: 'img', 'aria-label': `Rated ${average} out of 5` }, icon('star'), average);
}

/** One review's stars: `count` filled, the rest empty. */
export function stars(count) {
    return h('span', { class: 'stars', role: 'img', 'aria-label': `${count} out of 5 stars` },
        [1, 2, 3, 4, 5].map((star) => h('span', { class: star <= count ? 'on' : '' }, icon('star'))));
}

/** The minus / number / plus control. `onChange` receives the new quantity (0 means "remove"). */
export function quantityControl(name, quantity, onChange, extraClass = '') {
    const host = h('div', { class: `qty ${extraClass}`.trim(), role: 'group', 'aria-label': `Quantity of ${name}` });
    const step = async (change) => {
        for (const button of host.querySelectorAll('button')) {
            button.disabled = true;   // one change at a time; the caller redraws this control afterwards
        }
        await onChange(quantity + change);
    };
    append(host, [
        h('button', { type: 'button', 'aria-label': `Remove one ${name}`, onclick: () => step(-1) }, '−'),
        h('span', { 'aria-live': 'polite' }, String(quantity)),
        h('button', { type: 'button', 'aria-label': `Add one ${name}`, onclick: () => step(1) }, '+'),
    ]);
    return host;
}

// ---------------------------------------------------------------- questions

/**
 * Asks the user something in a pop-up and waits for the answer. Returns null when they back out, otherwise
 * { text } with whatever they typed (empty when `inputLabel` is not given).
 */
export function ask({ title, message, yes, no = 'Go back', inputLabel = null }) {
    return new Promise((resolve) => {
        const input = inputLabel ? h('input', { id: 'ask-input', type: 'text', maxlength: 255 }) : null;
        const dialog = h('dialog', { class: 'ask', 'aria-labelledby': 'ask-title' },
            h('form', { method: 'dialog' },
                h('h2', { id: 'ask-title' }, title),
                message ? h('p', {}, message) : null,
                input ? [h('label', { for: 'ask-input' }, inputLabel), input] : null,
                h('div', { class: 'row' },
                    h('button', { class: 'btn secondary', type: 'button', onclick: () => dialog.close('no') }, no),
                    h('button', { class: 'btn', type: 'submit', value: 'yes' }, yes))));
        dialog.addEventListener('close', () => {
            dialog.remove();
            resolve(dialog.returnValue === 'yes' ? { text: input ? input.value.trim() : '' } : null);
        });
        document.body.append(dialog);
        dialog.showModal();
    });
}

// ---------------------------------------------------------------- messages

export function toast(message, kind = 'info') {
    let host = document.getElementById('toasts');
    if (!host) {
        host = h('div', { id: 'toasts', 'aria-live': 'polite' });
        document.body.append(host);
    }
    const item = h('div', { class: `toast ${kind}`, role: kind === 'error' ? 'alert' : 'status' }, message);
    host.append(item);
    setTimeout(() => item.remove(), kind === 'error' ? 6000 : 3500);
}

/** Shows a cart's item count in the header without asking the server again. */
export function setCartCount(count) {
    const badgeElement = document.getElementById('cart-count');
    if (badgeElement) {
        badgeElement.textContent = count;
        badgeElement.classList.toggle('hidden', !count);
    }
}

/** The server's message plus any field problems, e.g. "Validation failed: email: must be a well-formed email address". */
export function errorText(error) {
    const details = error && error.details && error.details.length ? `: ${error.details.join('; ')}` : '';
    return ((error && error.message) || 'Something went wrong') + details;
}

export const failure = (error) => toast(errorText(error), 'error');

export function emptyState(text) {
    return h('div', { class: 'empty' }, text);
}

/** Disables a button while an action runs, so a double click cannot send it twice. */
export async function withBusy(button, task) {
    button.disabled = true;
    try {
        return await task();
    } finally {
        button.disabled = false;
    }
}

// ---------------------------------------------------------------- header and login checks

export async function refreshCartCount() {
    try {
        setCartCount((await api('/api/cart')).itemCount);
    } catch {
        setCartCount(0);
    }
}

/** The links that depend on who is logged in, as [key, address, label, icon]. Guests have none. */
export function accountLinks(user) {
    return {
        CUSTOMER: [['orders', '/orders.html', 'My orders', 'bag'], ['cart', '/cart.html', 'Cart', 'cart']],
        RESTAURANT_OWNER: [['owner', '/owner.html', 'Dashboard', 'chart']],
        DELIVERY_PARTNER: [['delivery', '/delivery.html', 'Deliveries', 'bag']],
        ADMIN: [['admin', '/admin.html', 'Admin', 'chart']],
    }[user && user.role] || [];
}

export function navigation(links, active) {
    return h('nav', { class: 'nav', 'aria-label': 'Main' },
        links.map(([key, href, label, iconName]) => h('a', { href, 'aria-current': key === active ? 'page' : null },
            icon(iconName), label, key === 'cart' ? h('span', { class: 'count hidden', id: 'cart-count' }) : null)));
}

export const brand = () => h('a', { class: 'brand', href: '/' }, h('span', { class: 'brand-mark', 'aria-hidden': 'true' }), 'Thali');

export const searchForm = (props = {}) => h('form', { class: 'header-search', action: '/index.html', role: 'search', ...props }, icon('search'),
    h('input', { type: 'search', name: 'q', maxlength: 100, placeholder: 'Search for a dish or restaurant', 'aria-label': 'Search for a dish or restaurant' }));

/** Name and "Log out" for a user; for a guest whatever links the page wants to offer. */
export function userBox(user, ...guestLinks) {
    return h('div', { class: 'userbox' }, user
        ? [h('span', { class: 'avatar', 'aria-hidden': 'true' }, user.fullName.trim().charAt(0).toUpperCase()),
            h('span', { class: 'name' }, user.fullName),
            h('button', { class: 'btn secondary small', type: 'button', onclick: logout }, 'Log out')]
        : guestLinks);
}

/**
 * The header, plus the footer on every page. `active` is the key of the current link ('home', 'cart', ...).
 * Shoppers also get a search box; the restaurant list has its own, bigger one, so it is left out there.
 * The landing page has a header and footer of its own (tour-frame.js), built from the same pieces.
 */
export function renderHeader(active) {
    const user = session.user;
    const isShopper = !user || user.role === 'CUSTOMER';
    const next = encodeURIComponent(location.pathname + location.search);

    show(document.getElementById('site-header'), h('div', { class: 'inner' },
        brand(),
        isShopper && active !== 'home' ? searchForm() : null,
        navigation([['home', '/index.html', 'Restaurants', 'home'], ...accountLinks(user)], active),
        userBox(user, h('a', { class: 'btn small', href: `/auth.html?next=${next}` }, 'Log in'))));
    document.body.append(footer());
    if (user && user.role === 'CUSTOMER') {
        refreshCartCount();
    }
}

function footer() {
    return h('footer', { class: 'site-footer' }, h('div', { class: 'inner' },
        h('span', { class: 'brand' }, h('span', { class: 'brand-mark', 'aria-hidden': 'true' }), 'Thali'),
        h('nav', { 'aria-label': 'Footer' },
            h('a', { href: '/' }, 'Pick your craving'),
            h('a', { href: '/auth.html?mode=register&role=RESTAURANT_OWNER' }, 'List your restaurant'),
            h('a', { href: '/auth.html?mode=register&role=DELIVERY_PARTNER' }, 'Deliver with Thali'),
            h('a', { href: '/credits.html' }, 'Photo credits'))));
}

export function logout() {
    session.clear();
    chosenCoupon.set('');
    location.href = '/';
}

/**
 * Call at the top of a page that needs a login. Returns the user, or null after redirecting to the login page
 * (or showing a "wrong account type" message). Pages continue only when it returns a user.
 */
export function requireLogin(...roles) {
    const user = session.user;
    if (!user || !session.token) {
        location.replace(`/auth.html?next=${encodeURIComponent(location.pathname + location.search)}`);
        return null;
    }
    if (roles.length && !roles.includes(user.role)) {
        const wanted = roles.map((role) => ROLE_NAMES[role]).join(' or ');
        show($('main'), h('div', { class: 'container stack' },
            h('div', { class: 'notice error' }, `This page is for ${wanted} accounts. You are logged in as a ${ROLE_NAMES[user.role]}.`),
            h('a', { class: 'btn', href: homeFor(user.role) }, 'Go to your home page')));
        return null;
    }
    return user;
}

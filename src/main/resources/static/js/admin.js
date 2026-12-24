// Admin page: approve or reject restaurants, and manage discount coupons.

import { get, post } from '/js/api.js';
import { $, badge, dateTime, emptyState, errorText, failure, h, money, offerTitle, price, renderHeader, requireLogin, show, toast, withBusy } from '/js/ui.js';

renderHeader('admin');

const app = $('#app');
let tab = 'restaurants';
let approvalFilter = 'PENDING';

// ------------------------------------------------------------------ restaurants

async function decide(button, restaurant, decision) {
    if (decision === 'reject' && !confirm(`Reject ${restaurant.name}?`)) {
        return;
    }
    await withBusy(button, async () => {
        try {
            await post(`/api/admin/restaurants/${restaurant.id}/${decision}`);
            toast(decision === 'approve' ? `${restaurant.name} approved` : `${restaurant.name} rejected`, 'ok');
        } catch (error) {
            failure(error);
        }
        await loadRestaurants();
    });
}

function restaurantCard(restaurant) {
    const approve = h('button', { class: 'btn small', type: 'button' }, 'Approve');
    const reject = h('button', { class: 'btn small danger', type: 'button' }, 'Reject');
    approve.addEventListener('click', () => decide(approve, restaurant, 'approve'));
    reject.addEventListener('click', () => decide(reject, restaurant, 'reject'));
    return h('div', { class: 'card stack' },
        h('div', { class: 'row between' }, h('strong', {}, restaurant.name), badge('approval', restaurant.approvalStatus)),
        h('div', { class: 'muted small' }, [restaurant.cuisine, restaurant.addressLine, restaurant.city, restaurant.phone].filter(Boolean).join(' · ')),
        restaurant.description ? h('p', { class: 'small' }, restaurant.description) : null,
        h('div', { class: 'small muted' }, `Delivery ${money(restaurant.deliveryFee)} · Minimum order ${money(restaurant.minOrderAmount)}`),
        h('div', { class: 'row' },
            restaurant.approvalStatus !== 'APPROVED' ? approve : null,
            restaurant.approvalStatus !== 'REJECTED' ? reject : null));
}

async function loadRestaurants() {
    const box = $('#restaurants-list');
    if (!box) {
        return;
    }
    try {
        const list = await get(`/api/admin/restaurants?status=${approvalFilter}`);
        show(box, list.length ? list.map(restaurantCard) : emptyState('Nothing here.'));
    } catch (error) {
        show(box, h('div', { class: 'notice error' }, errorText(error)));
    }
}

function restaurantsTab() {
    const chips = h('div', { class: 'chips' }, ['PENDING', 'APPROVED', 'REJECTED'].map((status) => h('button', {
        class: 'chip', type: 'button', 'aria-pressed': String(status === approvalFilter),
        onclick: () => { approvalFilter = status; render(); },
    }, status.charAt(0) + status.slice(1).toLowerCase())));
    return [chips, h('div', { id: 'restaurants-list', class: 'stack' }, emptyState('Loading…'))];
}

// ------------------------------------------------------------------ coupons

function couponCard(coupon) {
    const deactivate = h('button', { class: 'btn small secondary', type: 'button' }, 'Deactivate');
    deactivate.addEventListener('click', () => withBusy(deactivate, async () => {
        try {
            await post(`/api/admin/coupons/${coupon.id}/deactivate`);
            toast(`${coupon.code} deactivated`, 'ok');
        } catch (error) {
            failure(error);
        }
        await loadCoupons();
    }));
    return h('div', { class: 'card stack' },
        h('div', { class: 'row between' }, h('strong', {}, coupon.code),
            h('span', {}, h('span', { class: coupon.publicOffer ? 'badge' : 'badge neutral' }, coupon.publicOffer ? 'Public offer' : 'Private code'), ' ',
                h('span', { class: coupon.active ? 'badge ok' : 'badge neutral' }, coupon.active ? 'Active' : 'Inactive'))),
        h('div', {}, `${offerTitle(coupon)} · min. order ${price(coupon.minOrderAmount)}`),
        coupon.description ? h('div', { class: 'muted small' }, coupon.description) : null,
        h('div', { class: 'muted small' }, `Valid ${dateTime(coupon.validFrom, { withYear: true })} – ${dateTime(coupon.validUntil, { withYear: true })}` +
            `${coupon.usageLimit ? ` · ${coupon.usageLimit} uses in total` : ''}${coupon.perUserLimit ? ` · ${coupon.perUserLimit} per customer` : ''}`),
        coupon.active ? deactivate : null);
}

async function loadCoupons() {
    const box = $('#coupons-list');
    if (!box) {
        return;
    }
    try {
        const list = await get('/api/admin/coupons');
        show(box, list.length ? list.map(couponCard) : emptyState('No coupons yet.'));
    } catch (error) {
        show(box, h('div', { class: 'notice error' }, errorText(error)));
    }
}

/** datetime-local gives "2026-11-03T10:30"; the server wants seconds as well. */
const withSeconds = (value) => (value.length === 16 ? `${value}:00` : value);

async function createCoupon(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const errorBox = $('#coupon-error', form);
    errorBox.classList.add('hidden');
    const body = { type: form.elements.type.value, publicOffer: form.elements.publicOffer.checked };
    for (const name of ['code', 'description']) {
        if (form.elements[name].value.trim()) {
            body[name] = form.elements[name].value.trim();
        }
    }
    for (const name of ['discountValue', 'minOrderAmount', 'maxDiscount', 'usageLimit', 'perUserLimit']) {
        if (form.elements[name].value.trim()) {
            body[name] = Number(form.elements[name].value);
        }
    }
    body.validFrom = withSeconds(form.elements.validFrom.value);
    body.validUntil = withSeconds(form.elements.validUntil.value);
    try {
        await withBusy($('button[type="submit"]', form), async () => {
            await post('/api/admin/coupons', body);
            toast('Coupon created', 'ok');
            form.reset();
            await loadCoupons();
        });
    } catch (error) {
        errorBox.textContent = errorText(error);
        errorBox.classList.remove('hidden');
    }
}

function couponForm() {
    const field = (name, label, attributes = {}) =>
        h('div', { class: 'field' }, h('label', { for: `c-${name}` }, label), h('input', { id: `c-${name}`, name, ...attributes }));
    const now = new Date();
    const local = (date) => new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    const nextMonth = new Date(now.getTime() + 30 * 24 * 3600 * 1000);
    return h('form', { class: 'card stack', onsubmit: createCoupon },
        h('h2', {}, 'New coupon'),
        h('div', { class: 'fields cols-2' },
            field('code', 'Code', { type: 'text', required: true, maxlength: 40, placeholder: 'WELCOME50' }),
            h('div', { class: 'field' }, h('label', { for: 'c-type' }, 'Type'),
                h('select', { id: 'c-type', name: 'type' },
                    h('option', { value: 'PERCENTAGE' }, 'Percentage off'),
                    h('option', { value: 'FLAT' }, 'Flat amount off'),
                    h('option', { value: 'FREE_DELIVERY' }, 'Free delivery'))),
            field('discountValue', 'Value (% or ₹; not used for free delivery)', { type: 'number', min: 0, step: '0.01' }),
            field('maxDiscount', 'Max discount ₹ (percentage only)', { type: 'number', min: 0, step: '0.01' }),
            field('minOrderAmount', 'Minimum order ₹', { type: 'number', min: 0, step: '0.01', value: 0 }),
            field('description', 'Description', { type: 'text', maxlength: 200 }),
            field('validFrom', 'Valid from', { type: 'datetime-local', required: true, value: local(now) }),
            field('validUntil', 'Valid until', { type: 'datetime-local', required: true, value: local(nextMonth) }),
            field('usageLimit', 'Total uses (blank = unlimited)', { type: 'number', min: 1, step: 1 }),
            field('perUserLimit', 'Uses per customer (blank = unlimited)', { type: 'number', min: 1, step: 1 })),
        h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'publicOffer' }),
            ' Show to everyone as an offer (otherwise only people who know the code can use it)'),
        h('div', { class: 'notice error hidden', id: 'coupon-error', role: 'alert' }),
        h('button', { class: 'btn', type: 'submit' }, 'Create coupon'));
}

function couponsTab() {
    return [couponForm(), h('h2', {}, 'All coupons'), h('div', { id: 'coupons-list', class: 'stack' }, emptyState('Loading…'))];
}

// ------------------------------------------------------------------ page

function render() {
    const tabs = h('div', { class: 'tabs', role: 'tablist' },
        [['restaurants', 'Restaurants'], ['coupons', 'Coupons']].map(([key, label]) => h('button', {
            class: 'tab', type: 'button', role: 'tab', 'aria-selected': String(key === tab),
            onclick: () => { tab = key; render(); },
        }, label)));
    show(app, h('h1', {}, 'Admin'), tabs, tab === 'restaurants' ? restaurantsTab() : couponsTab());
    if (tab === 'restaurants') {
        loadRestaurants();
    } else {
        loadCoupons();
    }
}

if (requireLogin('ADMIN')) {
    render();
}

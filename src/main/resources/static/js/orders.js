// Order history for the logged-in customer, newest first.

import { get } from '/js/api.js';
import { $, badge, dateTime, errorText, h, money, photo, renderHeader, requireLogin, show } from '/js/ui.js';

renderHeader('orders');

const list = $('#list');
const pager = $('#pager');
const PAGE_SIZE = 10;
let page = 0;

function orderCard(order) {
    return h('a', { class: 'card order-card', href: `/order.html?id=${order.id}` },
        h('div', { class: 'thumb' }, photo(order.restaurantImageUrl, order.restaurantName)),
        h('div', { class: 'grow' },
            h('div', { class: 'row between' }, h('strong', {}, order.restaurantName), badge('order', order.status)),
            h('div', { class: 'row between muted small' },
                h('span', {}, `Order #${order.id} · ${dateTime(order.placedAt)}`),
                h('span', {}, money(order.totalAmount)))));
}

function go(newPage) {
    page = newPage;
    load();
    window.scrollTo({ top: 0, behavior: 'smooth' });
}

async function load() {
    try {
        const data = await get(`/api/orders?page=${page}&size=${PAGE_SIZE}`);
        if (data.content.length === 0 && page === 0) {
            show(list, h('div', { class: 'blank' }, h('div', { class: 'plate', 'aria-hidden': 'true' }),
                h('h2', {}, 'No orders yet'), h('p', { class: 'muted' }, 'Your first one will show up here.'),
                h('a', { class: 'btn large', href: '/index.html' }, 'Browse restaurants')));
            show(pager);
            return;
        }
        show(list, data.content.map(orderCard));
        show(pager, data.totalPages > 1 ? [
            h('button', { class: 'btn secondary', type: 'button', disabled: page === 0, onclick: () => go(page - 1) }, 'Previous'),
            h('span', { class: 'muted' }, `Page ${data.page + 1} of ${data.totalPages}`),
            h('button', { class: 'btn secondary', type: 'button', disabled: page + 1 >= data.totalPages, onclick: () => go(page + 1) }, 'Next'),
        ] : null);
    } catch (error) {
        show(list, h('div', { class: 'notice error' }, errorText(error)));
    }
}

if (requireLogin('CUSTOMER')) {
    load();
}

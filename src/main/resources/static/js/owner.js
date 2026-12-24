// Restaurant owner dashboard: incoming orders (accept / reject / prepare) and restaurant + menu management.
// Orders refresh every few seconds so new ones show up without reloading the page.

import { get, patch, post, put } from '/js/api.js';
import { $, badge, dateTime, emptyState, errorText, failure, h, money, ratingBadge, renderHeader, requireLogin, show, stars, statusLabel, toast, withBusy } from '/js/ui.js';

renderHeader('owner');

const app = $('#app');
const REFRESH_MS = 10000;
const ORDER_FILTERS = ['PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED'];

let tab = 'orders';
let statusFilter = 'PLACED';
let timer = null;
let selectedRestaurantId = null;
let editingRestaurantId = null;   // null = the "new restaurant" form is shown when showRestaurantForm is true
let showRestaurantForm = false;
let editingItem = null;

// ------------------------------------------------------------------ helpers

/** Runs an API action from a button, then calls `after` to redraw. Errors become a toast. */
async function act(button, task, successMessage, after) {
    await withBusy(button, async () => {
        try {
            await task();
            if (successMessage) {
                toast(successMessage, 'ok');
            }
        } catch (error) {
            if (!error.silent) {
                failure(error);
            }
        }
        await after();
    });
}

function actionButton(label, className, task, successMessage, after) {
    const button = h('button', { class: `btn small ${className}`.trim(), type: 'button' }, label);
    button.addEventListener('click', () => act(button, task, successMessage, after));
    return button;
}

function field(name, label, attributes = {}, value = '') {
    return h('div', { class: 'field' }, h('label', { for: `f-${name}` }, label),
        h('input', { id: `f-${name}`, name, value: value ?? '', ...attributes }));
}

/** Reads a form into a plain object; empty strings are left out, numeric inputs become numbers. */
function formData(form) {
    const data = {};
    for (const element of form.elements) {
        if (!element.name) {
            continue;
        }
        if (element.type === 'checkbox') {
            data[element.name] = element.checked;
        } else if (element.value.trim() !== '') {
            data[element.name] = element.type === 'number' || element.dataset.number ? Number(element.value) : element.value.trim();
        }
    }
    return data;
}

// ------------------------------------------------------------------ orders tab

function orderCard(summary, order) {
    const who = summary.customerName;
    const reload = loadOrders;
    const buttons = [];
    if (summary.status === 'PLACED') {
        const waitingForPayment = order && order.payment && order.payment.razorpayOrderId && order.payment.status !== 'PAID';
        const accept = actionButton('Accept', '', () => post(`/api/owner/orders/${summary.id}/accept`), 'Order accepted', reload);
        if (waitingForPayment) {
            accept.disabled = true;
            accept.title = 'Waiting for the customer to pay online';
        }
        buttons.push(accept,
            actionButton('Reject', 'danger', async () => {
                const reason = prompt('Reason for rejecting (the customer will see it):');
                if (reason === null) {
                    throw Object.assign(new Error('Rejection cancelled'), { silent: true });
                }
                await post(`/api/owner/orders/${summary.id}/reject`, { reason: reason.trim() || null });
            }, 'Order rejected', reload));
    }
    if (summary.status === 'ACCEPTED') {
        buttons.push(actionButton('Start preparing', '', () => post(`/api/owner/orders/${summary.id}/start-preparing`), 'Marked as preparing', reload));
    }
    if (['ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY'].includes(summary.status) && order && (!order.delivery || order.delivery.status === 'CANCELLED')) {
        buttons.push(actionButton('Find delivery partner', 'secondary', () => post(`/api/owner/orders/${summary.id}/assign`), 'Offered to a delivery partner', reload));
    }

    return h('div', { class: 'card stack' },
        h('div', { class: 'row between' },
            h('strong', {}, `Order #${summary.id}`), badge('order', summary.status)),
        h('div', { class: 'row between muted small' },
            h('span', {}, `${who} · ${dateTime(summary.placedAt)}`), h('strong', {}, money(summary.totalAmount))),
        order ? [
            order.items.map((item) => h('div', { class: 'line small' }, h('span', {}, `${item.quantity} × ${item.name}`), h('span', {}, money(item.lineTotal)))),
            order.notes ? h('div', { class: 'small' }, h('strong', {}, 'Notes: '), order.notes) : null,
            order.payment ? h('div', { class: 'small' }, badge('payment', order.payment.status),
                ` ${order.payment.method.replaceAll('_', ' ').toLowerCase()}`) : null,
            order.delivery ? h('div', { class: 'small' }, badge('delivery', order.delivery.status),
                order.delivery.partnerName ? ` ${order.delivery.partnerName}` : '') : null,
            order.review ? h('div', { class: 'small' }, stars(order.review.rating), order.review.comment ? h('div', { class: 'review-text' }, order.review.comment) : null) : null,
        ] : null,
        buttons.length ? h('div', { class: 'row' }, buttons) : null);
}

async function loadOrders() {
    const box = $('#orders-list');
    if (!box) {
        return;
    }
    try {
        const data = await get(`/api/owner/orders?status=${statusFilter}&page=0&size=20`);
        // details (items, payment, delivery) are fetched for each row so the owner can decide without clicking through
        const details = await Promise.all(data.content.map((row) => get(`/api/owner/orders/${row.id}`).catch(() => null)));
        if (tab !== 'orders') {
            return;
        }
        show(box, data.content.length === 0
            ? emptyState(`No ${statusLabel('order', statusFilter).toLowerCase()} orders.`)
            : data.content.map((row, index) => orderCard(row, details[index])));
    } catch (error) {
        show(box, h('div', { class: 'notice error' }, errorText(error)));
    }
}

function ordersTab() {
    const chips = h('div', { class: 'chips' }, ORDER_FILTERS.map((status) => h('button', {
        class: 'chip', type: 'button', 'aria-pressed': String(status === statusFilter),
        onclick: () => { statusFilter = status; render(); },
    }, statusLabel('order', status))));
    return [chips, h('div', { id: 'orders-list', class: 'stack' }, emptyState('Loading orders…'))];
}

// ------------------------------------------------------------------ restaurants tab

function restaurantForm(restaurant) {
    const editing = Boolean(restaurant);
    const r = restaurant || {};
    const form = h('form', { class: 'card stack', onsubmit: (event) => saveRestaurant(event, restaurant) },
        h('h2', {}, editing ? `Edit ${r.name}` : 'New restaurant'),
        h('div', { class: 'fields cols-2' },
            field('name', 'Name', { required: true, maxlength: 120 }, r.name),
            field('cuisine', 'Cuisine', { maxlength: 60 }, r.cuisine),
            field('addressLine', 'Address', { required: true, maxlength: 200 }, r.addressLine),
            field('city', 'City', { required: true, maxlength: 80 }, r.city),
            field('phone', 'Phone', { type: 'tel', maxlength: 20 }, r.phone),
            field('deliveryFee', 'Delivery fee (₹)', { type: 'number', min: 0, step: '0.01', required: true }, r.deliveryFee ?? 0),
            field('minOrderAmount', 'Minimum order (₹)', { type: 'number', min: 0, step: '0.01', required: true }, r.minOrderAmount ?? 0),
            field('latitude', 'Latitude (for nearest-rider matching)', { type: 'number', step: 'any', min: -90, max: 90 }, r.latitude),
            field('longitude', 'Longitude', { type: 'number', step: 'any', min: -180, max: 180 }, r.longitude),
            field('imageUrl', 'Cover photo address (https://… or /images/…)', { maxlength: 255 }, r.imageUrl)),
        h('div', { class: 'field' }, h('label', { for: 'f-description' }, 'Description'),
            h('textarea', { id: 'f-description', name: 'description', rows: 2, maxlength: 500 }, r.description || '')),
        h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'open', checked: editing ? r.open : true }), ' Open for orders'),
        h('div', { class: 'notice error hidden', id: 'restaurant-error', role: 'alert' }),
        h('div', { class: 'row' },
            h('button', { class: 'btn', type: 'submit' }, editing ? 'Save changes' : 'Create restaurant'),
            h('button', { class: 'btn secondary', type: 'button', onclick: () => { showRestaurantForm = false; editingRestaurantId = null; render(); } }, 'Cancel')));
    return form;
}

async function saveRestaurant(event, restaurant) {
    event.preventDefault();
    const form = event.currentTarget;
    const errorBox = $('#restaurant-error', form);
    errorBox.classList.add('hidden');
    try {
        await withBusy($('button[type="submit"]', form), async () => {
            const body = formData(form);
            if (restaurant) {
                await put(`/api/owner/restaurants/${restaurant.id}`, body);
                toast('Restaurant updated', 'ok');
            } else {
                const created = await post('/api/owner/restaurants', body);
                selectedRestaurantId = created.id;
                toast('Restaurant created. An admin must approve it before customers can see it.', 'ok');
            }
            showRestaurantForm = false;
            editingRestaurantId = null;
            render();
        });
    } catch (error) {
        errorBox.textContent = errorText(error);
        errorBox.classList.remove('hidden');
    }
}

function itemForm(restaurantId, categories, item) {
    const i = item || {};
    const select = h('select', { id: 'f-categoryId', name: 'categoryId', required: true, 'data-number': '1' },
        categories.map((category) => h('option', { value: category.id, selected: i.categoryId === category.id }, category.name)));
    return h('form', { class: 'card stack', onsubmit: (event) => saveItem(event, restaurantId, item) },
        h('h3', {}, item ? `Edit ${item.name}` : 'Add a dish'),
        h('div', { class: 'fields cols-2' },
            h('div', { class: 'field' }, h('label', { for: 'f-categoryId' }, 'Category'), select),
            field('name', 'Dish name', { required: true, maxlength: 120 }, i.name),
            field('price', 'Price (₹)', { type: 'number', min: 0, step: '0.01', required: true }, i.price),
            field('imageUrl', 'Photo address (https://… or /images/…)', { maxlength: 255 }, i.imageUrl)),
        h('div', { class: 'field' }, h('label', { for: 'f-item-description' }, 'Description'),
            h('textarea', { id: 'f-item-description', name: 'description', rows: 2, maxlength: 500 }, i.description || '')),
        h('div', { class: 'row' },
            h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'vegetarian', checked: Boolean(i.vegetarian) }), ' Vegetarian'),
            h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'available', checked: item ? i.available : true }), ' Available')),
        h('div', { class: 'notice error hidden', id: 'item-error', role: 'alert' }),
        h('div', { class: 'row' },
            h('button', { class: 'btn', type: 'submit' }, item ? 'Save dish' : 'Add dish'),
            item ? h('button', { class: 'btn secondary', type: 'button', onclick: () => { editingItem = null; render(); } }, 'Cancel') : null));
}

async function saveItem(event, restaurantId, item) {
    event.preventDefault();
    const form = event.currentTarget;
    const errorBox = $('#item-error', form);
    errorBox.classList.add('hidden');
    try {
        await withBusy($('button[type="submit"]', form), async () => {
            const body = formData(form);
            if (item) {
                await put(`/api/owner/restaurants/${restaurantId}/menu-items/${item.id}`, body);
            } else {
                await post(`/api/owner/restaurants/${restaurantId}/menu-items`, body);
            }
            toast(item ? 'Dish saved' : 'Dish added', 'ok');
            editingItem = null;
            render();
        });
    } catch (error) {
        errorBox.textContent = errorText(error);
        errorBox.classList.remove('hidden');
    }
}

function categoryForm(restaurantId) {
    return h('form', {
        class: 'row',
        onsubmit: async (event) => {
            event.preventDefault();
            const form = event.currentTarget;
            const name = form.elements.name.value.trim();
            if (!name) {
                return;
            }
            try {
                await post(`/api/owner/restaurants/${restaurantId}/categories`, { name });
                toast('Category added', 'ok');
                render();
            } catch (error) {
                failure(error);
            }
        },
    }, h('input', { name: 'name', type: 'text', maxlength: 80, placeholder: 'New category, e.g. Starters', 'aria-label': 'New category name', required: true }),
    h('button', { class: 'btn secondary', type: 'submit' }, 'Add category'));
}

function menuSection(restaurantId, menu) {
    const categories = menu.categories;
    const toggle = (item) => actionButton(item.available ? 'Mark sold out' : 'Mark available', 'secondary',
        () => patch(`/api/owner/restaurants/${restaurantId}/menu-items/${item.id}/availability`, { available: !item.available }),
        null, render);
    return h('div', { class: 'stack' },
        h('h2', {}, `Menu — ${menu.restaurantName}`),
        categoryForm(restaurantId),
        categories.length === 0 ? emptyState('Add a category first, then add dishes to it.') : null,
        categories.map((category) => h('section', { class: 'card' },
            h('h3', {}, category.name),
            category.items.length === 0 ? h('p', { class: 'muted small' }, 'No dishes yet.') : null,
            category.items.map((item) => h('div', { class: 'menu-item' },
                h('div', { class: 'grow' },
                    h('div', {}, h('span', { class: item.vegetarian ? 'veg' : 'nonveg' }), h('strong', {}, item.name),
                        item.available ? null : h('span', { class: 'badge neutral' }, 'Sold out')),
                    item.description ? h('div', { class: 'muted small' }, item.description) : null),
                h('div', { class: 'right' }, h('div', { class: 'price' }, money(item.price)),
                    h('div', { class: 'row' }, toggle(item),
                        h('button', { class: 'btn small secondary', type: 'button', onclick: () => { editingItem = item; render(); } }, 'Edit'))))))),
        categories.length ? itemForm(restaurantId, categories, editingItem) : null);
}

async function restaurantsTab() {
    const box = h('div', { class: 'stack' }, emptyState('Loading…'));
    (async () => {
        try {
            const restaurants = await get('/api/owner/restaurants');
            if (!restaurants.some((r) => r.id === selectedRestaurantId)) {
                selectedRestaurantId = restaurants.length ? restaurants[0].id : null;
            }
            const selected = restaurants.find((r) => r.id === selectedRestaurantId);
            const menu = selected ? await get(`/api/owner/restaurants/${selected.id}/menu`) : null;
            show(box,
                h('div', { class: 'row between' }, h('h2', {}, 'Your restaurants'),
                    h('button', { class: 'btn small', type: 'button', onclick: () => { showRestaurantForm = true; editingRestaurantId = null; render(); } }, 'New restaurant')),
                showRestaurantForm && editingRestaurantId === null ? restaurantForm(null) : null,
                restaurants.length === 0 && !showRestaurantForm ? emptyState('You have not added a restaurant yet.') : null,
                restaurants.map((r) => h('div', { class: 'card stack' },
                    h('div', { class: 'row between' },
                        h('strong', {}, r.name), badge('approval', r.approvalStatus)),
                    h('div', { class: 'muted small' }, [r.cuisine, r.city, r.open ? 'Open' : 'Closed'].filter(Boolean).join(' · ')),
                    r.ratingCount ? h('div', { class: 'row small' }, ratingBadge(r),
                        h('a', { href: `/restaurant.html?id=${r.id}#reviews` }, r.ratingCount === 1 ? 'Read 1 review' : `Read ${r.ratingCount} reviews`)) : null,
                    r.approvalStatus === 'PENDING' ? h('div', { class: 'notice' }, 'Waiting for an admin to approve this restaurant. Customers cannot see it yet.') : null,
                    r.approvalStatus === 'REJECTED' ? h('div', { class: 'notice error' }, 'An admin rejected this restaurant.') : null,
                    h('div', { class: 'row' },
                        h('button', { class: `btn small ${r.id === selectedRestaurantId ? '' : 'secondary'}`, type: 'button', onclick: () => { selectedRestaurantId = r.id; editingItem = null; render(); } }, 'Manage menu'),
                        h('button', { class: 'btn small secondary', type: 'button', onclick: () => { showRestaurantForm = true; editingRestaurantId = r.id; render(); } }, 'Edit details')),
                    showRestaurantForm && editingRestaurantId === r.id ? restaurantForm(r) : null)),
                menu ? menuSection(selected.id, menu) : null);
        } catch (error) {
            show(box, h('div', { class: 'notice error' }, errorText(error)));
        }
    })();
    return box;
}

// ------------------------------------------------------------------ page

async function render() {
    clearInterval(timer);
    const tabs = h('div', { class: 'tabs', role: 'tablist' },
        [['orders', 'Orders'], ['restaurants', 'Restaurants & menu']].map(([key, label]) => h('button', {
            class: 'tab', type: 'button', role: 'tab', 'aria-selected': String(key === tab),
            onclick: () => { tab = key; render(); },
        }, label)));
    show(app, h('h1', {}, 'Dashboard'), tabs, tab === 'orders' ? ordersTab() : await restaurantsTab());
    if (tab === 'orders') {
        loadOrders();
        timer = setInterval(loadOrders, REFRESH_MS);
    }
}

if (requireLogin('RESTAURANT_OWNER')) {
    render();
}

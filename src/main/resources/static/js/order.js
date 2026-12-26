// Order tracking. The page loads the order over REST, then listens on a WebSocket (STOMP) topic for this order.
// The server only pushes "the status changed"; on every push we simply re-fetch the order, so the REST API stays the
// one source of truth. While the order is on its way the rider's position arrives on a second topic and moves the pin on the map
// directly. A slow poll runs as well, because some changes (payment, delivery partner) do not push a message,
// and because a dropped connection should not leave the page stale.

import { get, post, session } from '/js/api.js';
import { billLines } from '/js/bill.js';
import { needsOnlinePayment, payOnline } from '/js/payment.js';
import { StompClient } from '/js/stomp-lite.js';
import { TrackingMap } from '/js/tracking-map.js';
import { $, ask, badge, dateTime, errorText, failure, h, icon, money, renderHeader, requireLogin, show, stars, statusLabel, toast, withBusy } from '/js/ui.js';

renderHeader('orders');

const host = $('#order');
const orderId = new URLSearchParams(location.search).get('id');
const STEPS = ['PLACED', 'ACCEPTED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED'];
const POLL_MS = 20000;
const RECONNECT_MS = 5000;

let current = null;
let liveBadge = null;
let client = null;
let reconnectTimer = null;
let tracking = null;   // the map; made once, because render() rebuilds everything else

function stepper(status) {
    if (status === 'CANCELLED') {
        return h('div', { class: 'notice error' }, 'This order was cancelled.');
    }
    const reached = STEPS.indexOf(status);
    return h('ol', { class: 'stepper', 'aria-label': 'Order progress' },
        STEPS.map((step, index) => h('li', {
            class: index < reached ? 'done' : index === reached ? 'done current' : '',
            'aria-current': index === reached ? 'step' : null,
        }, h('span', { class: 'dot' }, index < reached ? icon('check') : null), statusLabel('order', step))));
}

function timeline(history) {
    return h('ul', { class: 'timeline' }, history.map((entry) => h('li', {},
        h('strong', {}, statusLabel('order', entry.to)),
        h('div', { class: 'muted small' }, `${dateTime(entry.at)}${entry.changedByRole ? ` · by ${entry.changedByRole.toLowerCase().replaceAll('_', ' ')}` : ''}`),
        entry.note ? h('div', { class: 'small' }, entry.note) : null)));
}

async function cancelOrder(button) {
    const answer = await ask({
        title: 'Cancel this order?', message: 'The restaurant will be told straight away.',
        inputLabel: 'Reason (optional)', yes: 'Cancel order', no: 'Keep order',
    });
    if (!answer) {
        return;
    }
    const reason = answer.text || null;
    await withBusy(button, async () => {
        try {
            current = await post(`/api/orders/${orderId}/cancel`, { reason });
            toast('Order cancelled', 'ok');
            render();
        } catch (error) {
            failure(error);
        }
    });
}

async function payNow(button) {
    await withBusy(button, async () => {
        try {
            if (await payOnline(current)) {
                toast('Payment received. Thank you!', 'ok');
            }
        } catch (error) {
            failure(error);
        }
        await refresh();
    });
}

function actions(order) {
    const buttons = [];
    if (needsOnlinePayment(order)) {
        const pay = h('button', { class: 'btn', type: 'button' }, `Pay ${money(order.payment.amount)} now`);
        pay.addEventListener('click', () => payNow(pay));
        buttons.push(pay);
    }
    if (order.status === 'PLACED' || order.status === 'ACCEPTED') {
        const cancel = h('button', { class: 'btn secondary', type: 'button' }, 'Cancel order');
        cancel.addEventListener('click', () => cancelOrder(cancel));
        buttons.push(cancel);
    }
    return buttons.length ? h('div', { class: 'row' }, buttons) : null;
}

const RATING_WORDS = ['', 'Bad', 'Not great', 'Okay', 'Good', 'Excellent'];

/** Radio buttons drawn as stars, so they also work with the arrow keys and with screen readers. */
function reviewForm(order) {
    const word = h('span', { class: 'muted', 'aria-hidden': 'true' }, 'Tap a star');
    const pick = (value) => [
        h('input', { type: 'radio', name: 'rating', id: `star-${value}`, value, required: true, onchange: () => { word.textContent = RATING_WORDS[value]; } }),
        h('label', { for: `star-${value}`, 'aria-label': `${value} out of 5, ${RATING_WORDS[value]}` }, icon('star')),
    ];
    const submit = h('button', { class: 'btn', type: 'submit' }, 'Send review');
    return h('form', {
        class: 'card stack', onsubmit: (event) => {
            event.preventDefault();
            sendReview(event.currentTarget, submit);
        },
    },
    h('h2', {}, `How was ${order.restaurantName}?`),
    h('div', { class: 'row' },
        h('fieldset', { class: 'star-input' }, h('legend', { class: 'sr-only' }, 'Your rating'), [1, 2, 3, 4, 5].map(pick)), word),
    h('div', { class: 'field' }, h('label', { for: 'comment' }, 'Tell others about it (optional)'),
        h('textarea', { id: 'comment', name: 'comment', rows: 3, maxlength: 1000, placeholder: 'The food, the packing, the portion size…' })),
    h('p', { class: 'muted small' }, 'Everyone can read reviews. They show your first name only, with the first letter of your surname.'),
    h('div', {}, submit));
}

async function sendReview(form, button) {
    await withBusy(button, async () => {
        try {
            await post(`/api/orders/${orderId}/review`, { rating: Number(form.elements.rating.value), comment: form.elements.comment.value.trim() || null });
            toast('Thank you for your review!', 'ok');
            await refresh();
        } catch (error) {
            failure(error);
        }
    });
}

function reviewCard(order) {
    if (order.status !== 'DELIVERED') {
        return null;
    }
    return order.review
        ? h('div', { class: 'card stack' }, h('h2', {}, 'Your review'), stars(order.review.rating), order.review.comment ? h('p', { class: 'review-text' }, order.review.comment) : null)
        : reviewForm(order);
}

function render() {
    const order = current;
    const onTheWay = order.status === 'OUT_FOR_DELIVERY';
    if (onTheWay && !tracking) {
        tracking = new TrackingMap({ restaurant: order.restaurantName, rider: order.delivery?.partnerName || 'Your rider' });
    }
    const address = order.deliveryAddress;
    const payment = order.payment;
    liveBadge = h('span', { class: 'live', id: 'live' }, 'Connecting…');
    updateLiveBadge();

    document.title = `Order #${order.id} - Thali`;
    show(host,
        h('a', { href: '/orders.html' }, '← My orders'),
        h('div', { class: 'card stack' },
            h('div', { class: 'row between' }, h('h1', {}, `Order #${order.id}`), badge('order', order.status)),
            h('div', { class: 'row between' },
                h('span', { class: 'muted' }, `${order.restaurantName} · placed ${dateTime(order.placedAt)}`), liveBadge),
            stepper(order.status),
            order.delivery ? h('div', {}, badge('delivery', order.delivery.status),
                order.delivery.partnerName ? ` ${order.delivery.partnerName} is delivering your order` : '') : null,
            actions(order)),
        onTheWay ? tracking.element : null,
        reviewCard(order),
        h('div', { class: 'two-col' }, h('div', { class: 'card stack' },
            h('h2', {}, 'Your order'),
            order.items.map((item) => h('div', { class: 'line' },
                h('span', {}, `${item.quantity} × ${item.name}`), h('span', {}, money(item.lineTotal)))),
            billLines(order.breakdown)),
        h('div', { class: 'stack' }, h('div', { class: 'card stack' },
            h('h2', {}, 'Delivery and payment'),
            h('div', {}, h('strong', {}, 'Deliver to: '), typeof address === 'string' ? address : formatAddress(address)),
            order.notes ? h('div', {}, h('strong', {}, 'Your notes: '), order.notes) : null,
            payment ? h('div', {}, h('strong', {}, 'Payment: '), `${payment.method.replaceAll('_', ' ').toLowerCase()} `, badge('payment', payment.status)) : null,
            payment && payment.failureReason ? h('div', { class: 'small text-bad' }, payment.failureReason) : null),
        h('div', { class: 'card stack' }, h('h2', {}, 'History'), timeline(order.history)))));
}

function formatAddress(address) {
    if (!address) {
        return '';
    }
    return [address.line1, address.line2, address.city, address.postalCode].filter(Boolean).join(', ');
}

function updateLiveBadge() {
    if (!liveBadge) {
        return;
    }
    const live = Boolean(client && client.connected);
    liveBadge.classList.toggle('on', live);
    liveBadge.textContent = live ? 'Live updates on' : 'Live updates off, refreshing every 20 s';
}

/** Draws the map the first time. Later it only fills in for the live connection while that is down. */
async function refreshMap() {
    if (tracking.map && client?.connected) {
        return;
    }
    try {
        const points = await get(`/api/orders/${orderId}/tracking`);
        if (!tracking.map) {
            tracking.draw(points);
        } else if (points.rider) {
            tracking.moveRider(points.rider);
        }
    } catch {
        // The map is an extra: the page works without it, and the next refresh tries again.
    }
}

/** @param announce true when a status change should pop up a message (live push or poll, not the first load) */
async function refresh(announce = false) {
    try {
        const order = await get(`/api/orders/${orderId}`);
        const changed = !current || order.status !== current.status;
        current = order;
        render();
        if (order.status === 'OUT_FOR_DELIVERY') {
            refreshMap();
        }
        if (changed && announce && current) {
            toast(`Order is now ${statusLabel('order', order.status).toLowerCase()}`, 'info');
        }
    } catch (error) {
        if (!current) {
            show(host, h('div', { class: 'notice error' }, error.status === 404 ? 'We could not find this order.' : errorText(error)),
                h('a', { class: 'btn', href: '/orders.html' }, 'My orders'));
        }
    }
}

async function connectLive() {
    clearTimeout(reconnectTimer);
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws';
    client = new StompClient(`${scheme}://${location.host}/ws`);
    client.onClose = () => {
        updateLiveBadge();
        reconnectTimer = setTimeout(connectLive, RECONNECT_MS);
    };
    try {
        await client.connect(session.token);
        client.subscribe(`/topic/orders/${orderId}`, () => refresh(true));
        client.subscribe(`/topic/orders/${orderId}/rider`, (body) => tracking?.moveRider(JSON.parse(body)));
    } catch {
        client.disconnect();
        client = null;
        reconnectTimer = setTimeout(connectLive, RECONNECT_MS);
    }
    updateLiveBadge();
}

async function start() {
    if (!/^\d+$/.test(orderId || '')) {
        show(host, h('div', { class: 'notice error' }, 'No order selected.'), h('a', { class: 'btn', href: '/orders.html' }, 'My orders'));
        return;
    }
    await refresh();
    if (!current) {
        return;
    }
    connectLive();
    setInterval(() => {
        if (current && current.status !== 'DELIVERED' && current.status !== 'CANCELLED') {
            refresh(true);
        }
    }, POLL_MS);
    window.addEventListener('beforeunload', () => client && client.disconnect());
}

if (requireLogin()) {
    start();
}

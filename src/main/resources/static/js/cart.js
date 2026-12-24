// Cart and checkout on one page: change quantities, use an offer or a coupon, pick an address and a payment method, place the order.

import { del, get, post, put } from '/js/api.js';
import { billLines } from '/js/bill.js';
import { needsOnlinePayment, payOnline } from '/js/payment.js';
import { $, ask, chosenCoupon, errorText, failure, h, icon, money, offerTitle, photo, price, quantityControl, refreshCartCount, renderHeader, requireLogin, show, toast, vegMark, withBusy } from '/js/ui.js';

renderHeader('cart');

const host = $('#cart');
let couponCode = chosenCoupon.get();   // perhaps already picked on the home page
let addresses = [];
let selectedAddressId = null;
let paymentMethod = 'CASH_ON_DELIVERY'; // works even when no Razorpay keys are configured
let notes = '';   // kept here because load() redraws the page after every change

const PAYMENT_CHOICES = [
    ['UPI', 'UPI', 'Pay online with any UPI app'],
    ['CARD', 'Card', 'Credit or debit card'],
    ['CASH_ON_DELIVERY', 'Cash on delivery', 'Pay the delivery partner when the food arrives'],
];

async function changeQuantity(item, quantity) {
    try {
        if (quantity <= 0) {
            await del(`/api/cart/items/${item.menuItemId}`);
        } else {
            await put(`/api/cart/items/${item.menuItemId}`, { quantity });
        }
    } catch (error) {
        failure(error);
    }
    await load();
    refreshCartCount();
}

function itemRow(item) {
    return h('div', { class: 'cart-line' },
        h('div', { class: 'thumb' }, photo(item.imageUrl, item.name)),
        h('div', { class: 'grow' },
            h('div', {}, vegMark(item.vegetarian), h('strong', {}, item.name)),
            h('div', { class: 'muted small' }, `${price(item.unitPrice)} each`),
            item.available ? null : h('div', { class: 'small text-bad' }, 'No longer available. Remove it to continue.')),
        quantityControl(item.name, item.quantity, (quantity) => changeQuantity(item, quantity), 'small'),
        h('div', { class: 'price' }, price(item.lineTotal)));
}

async function clearCart() {
    if (!await ask({ title: 'Empty your cart?', message: 'This removes every dish in it.', yes: 'Empty cart', no: 'Keep it' })) {
        return;
    }
    try {
        await del('/api/cart');
    } catch (error) {
        failure(error);
    }
    await load();
    refreshCartCount();
}

function setCoupon(code) {
    couponCode = code;
    chosenCoupon.set(code);
}

/** Every public offer with what it does to this cart. Not worth breaking the checkout for, so a failure means "no offers". */
const loadOffers = () => get('/api/cart/offers').catch(() => []);

/** The server prices everything. If the coupon is rejected we say why and show the price without it. */
async function loadQuote() {
    const query = couponCode ? `?couponCode=${encodeURIComponent(couponCode)}` : '';
    try {
        return { quote: await get(`/api/cart/quote${query}`), couponError: null };
    } catch (error) {
        if (couponCode && error.code === 'INVALID_COUPON') {
            setCoupon('');
            return { quote: await get('/api/cart/quote'), couponError: errorText(error) };
        }
        throw error;
    }
}

function couponBox(couponError) {
    const input = h('input', { id: 'coupon', type: 'text', maxlength: 40, placeholder: 'Coupon code', value: couponCode, autocomplete: 'off' });
    const apply = () => {
        setCoupon(input.value.trim().toUpperCase());
        load();
    };
    input.addEventListener('keydown', (event) => event.key === 'Enter' && apply());
    return h('div', { class: 'stack' },
        h('label', { for: 'coupon' }, 'Have a coupon?'),
        h('div', { class: 'coupon' }, input,
            couponCode
                ? h('button', { class: 'btn secondary', type: 'button', onclick: () => { setCoupon(''); load(); } }, 'Remove')
                : h('button', { class: 'btn secondary', type: 'button', onclick: apply }, 'Apply')),
        couponError ? h('div', { class: 'notice error', role: 'alert' }, couponError) : null);
}

/** The best offer comes first (the server sorts them). One that does not fit yet says what is missing. */
function offerRow(cartOffer, subtotal) {
    const { offer } = cartOffer;
    const missing = Number(offer.minOrderAmount) - Number(subtotal);
    const applied = offer.code === couponCode;
    const hint = cartOffer.usable ? `Saves ${price(cartOffer.saving)}`
        : missing > 0 ? `Add ${price(missing)} more to use this` : cartOffer.reason;
    return h('li', { class: cartOffer.usable ? '' : 'locked' },
        h('div', { class: 'grow' },
            h('div', {}, h('span', { class: 'code' }, offer.code), h('strong', {}, offerTitle(offer))),
            h('div', { class: cartOffer.usable ? 'small text-ok' : 'small muted' }, hint)),
        applied ? h('span', { class: 'badge ok' }, 'Applied')
            : cartOffer.usable ? h('button', {
                class: 'btn small secondary', type: 'button', 'aria-label': `Apply ${offer.code}`,
                onclick: () => { setCoupon(offer.code); load(); },
            }, 'Apply') : null);
}

/** Fills the hidden latitude and longitude, which let the server find the nearest rider. The address works without them. */
function locationButton() {
    const button = h('button', { class: 'btn secondary', type: 'button' }, icon('pin'), 'Pin my current location (optional)');
    button.addEventListener('click', () => {
        if (!navigator.geolocation) {
            toast('This browser cannot share a location. You can save the address without it.', 'info');
            return;
        }
        button.disabled = true;
        navigator.geolocation.getCurrentPosition(({ coords }) => {
            const { latitude, longitude } = button.form.elements;
            latitude.value = coords.latitude.toFixed(6);
            longitude.value = coords.longitude.toFixed(6);
            show(button, icon('check'), 'Location pinned');
        }, () => {
            button.disabled = false;
            toast('Could not get your location. You can save the address without it.', 'info');
        }, { timeout: 10000 });
    });
    return button;
}

function addressForm() {
    const field = (name, label, attributes = {}) =>
        h('div', { class: 'field' }, h('label', { for: `a-${name}` }, label), h('input', { id: `a-${name}`, name, ...attributes }));
    const form = h('form', { class: 'stack', onsubmit: saveAddress },
        h('div', { class: 'fields cols-2' },
            field('label', 'Label (Home, Work…)', { type: 'text', required: true, maxlength: 40 }),
            field('postalCode', 'PIN code', { type: 'text', required: true, maxlength: 10, inputmode: 'numeric' }),
            field('line1', 'Address line 1', { type: 'text', required: true, maxlength: 150 }),
            field('line2', 'Address line 2 (optional)', { type: 'text', maxlength: 150 }),
            field('city', 'City', { type: 'text', required: true, maxlength: 80 })),
        h('input', { type: 'hidden', name: 'latitude' }),
        h('input', { type: 'hidden', name: 'longitude' }),
        locationButton(),
        h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'makeDefault' }), ' Use as my default address'),
        h('div', { class: 'notice error hidden', id: 'address-error', role: 'alert' }),
        h('button', { class: 'btn', type: 'submit' }, 'Save address'));
    return h('details', { class: 'stack', open: addresses.length === 0 },
        h('summary', {}, addresses.length === 0 ? 'Add a delivery address' : 'Add a new address'), form);
}

async function saveAddress(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = {};
    for (const [key, value] of new FormData(form)) {
        const text = String(value).trim();
        if (text !== '') {
            data[key] = key === 'latitude' || key === 'longitude' ? Number(text) : text;
        }
    }
    data.makeDefault = Boolean(form.elements.makeDefault.checked);
    const errorBox = $('#address-error', form);
    errorBox.classList.add('hidden');
    try {
        await withBusy($('button[type="submit"]', form), async () => {
            const saved = await post('/api/addresses', data);
            selectedAddressId = saved.id;
            await load();
        });
    } catch (error) {
        errorBox.textContent = errorText(error);
        errorBox.classList.remove('hidden');
    }
}

function addressList() {
    return addresses.map((address) => h('label', { class: 'choice' },
        h('input', {
            type: 'radio', name: 'address', value: address.id, checked: address.id === selectedAddressId,
            onchange: () => { selectedAddressId = address.id; },
        }),
        h('span', {},
            h('strong', {}, address.label), address.defaultAddress ? ' (default)' : '',
            h('div', { class: 'muted small' }, [address.line1, address.line2, address.city, address.postalCode].filter(Boolean).join(', ')))));
}

function paymentChoices() {
    return PAYMENT_CHOICES.map(([value, label, hint]) => h('label', { class: 'choice' },
        h('input', { type: 'radio', name: 'payment', value, checked: value === paymentMethod, onchange: () => { paymentMethod = value; } }),
        h('span', {}, h('strong', {}, label), h('div', { class: 'muted small' }, hint))));
}

async function placeOrder(button, cart) {
    if (!selectedAddressId) {
        toast('Choose or add a delivery address first.', 'error');
        return;
    }
    if (cart.items.some((item) => !item.available)) {
        toast('Remove the unavailable dishes from your cart first.', 'error');
        return;
    }
    await withBusy(button, async () => {
        let order;
        try {
            order = await post('/api/orders', {
                addressId: selectedAddressId,
                paymentMethod,
                notes: notes.trim() || null,
                couponCode: couponCode || null,
            });
        } catch (error) {
            failure(error);
            return;
        }
        chosenCoupon.set('');
        refreshCartCount();
        if (needsOnlinePayment(order)) {
            try {
                if (await payOnline(order)) {
                    toast('Payment received. Thank you!', 'ok');
                } else {
                    toast('Payment not completed. You can pay from the order page.', 'info');
                }
            } catch (error) {
                failure(error);
            }
        }
        location.href = `/order.html?id=${order.id}`;
    });
}

async function load() {
    let cart;
    try {
        cart = await get('/api/cart');
    } catch (error) {
        show(host, h('div', { class: 'notice error' }, errorText(error)));
        return;
    }
    if (!cart.items || cart.items.length === 0) {
        show(host, h('div', { class: 'blank' }, h('div', { class: 'plate', 'aria-hidden': 'true' }),
            h('h2', {}, 'Your plate is empty'),
            h('p', { class: 'muted' }, 'Pick a restaurant and add a dish to get started.'),
            h('a', { class: 'btn large', href: '/index.html' }, 'Find something to eat')));
        return;
    }

    let result;
    let offers;
    try {
        [result, addresses, offers] = await Promise.all([loadQuote(), get('/api/addresses'), loadOffers()]);
    } catch (error) {
        show(host, h('div', { class: 'notice error' }, errorText(error)));
        return;
    }
    if (!addresses.some((address) => address.id === selectedAddressId)) {
        const preferred = addresses.find((address) => address.defaultAddress) || addresses[0];
        selectedAddressId = preferred ? preferred.id : null;
    }

    const placeButton = h('button', { class: 'btn block large', type: 'button' }, `Place order · ${money(result.quote.breakdown.total)}`);
    placeButton.addEventListener('click', () => placeOrder(placeButton, cart));

    show(host, h('div', { class: 'two-col' },
        h('div', { class: 'stack' },
            h('section', { class: 'card stack' }, h('h2', {}, 'Where should it go?'),
                addresses.length ? h('div', { class: 'choices' }, addressList()) : null, addressForm()),
            h('section', { class: 'card stack' }, h('h2', {}, 'How will you pay?'), h('div', { class: 'choices' }, paymentChoices())),
            h('section', { class: 'card' }, h('label', { for: 'notes' }, 'Notes for the restaurant (optional)'),
                h('textarea', {
                    id: 'notes', maxlength: 500, rows: 2, placeholder: 'Less spicy, no onions…',
                    oninput: (event) => { notes = event.target.value; },
                }, notes))),
        h('section', { class: 'card stack sticky', 'aria-label': 'Your order' },
            h('div', { class: 'row between' },
                h('h2', {}, h('a', { href: `/restaurant.html?id=${cart.restaurantId}` }, cart.restaurantName)),
                h('button', { class: 'btn secondary small', type: 'button', onclick: clearCart }, 'Empty cart')),
            h('div', {}, cart.items.map(itemRow)),
            couponBox(result.couponError),
            offers.length ? h('ul', { class: 'offer-rows', 'aria-label': 'Offers' }, offers.map((offer) => offerRow(offer, result.quote.breakdown.subtotal))) : null,
            billLines(result.quote.breakdown),
            placeButton)));
}

if (requireLogin('CUSTOMER')) {
    load();
}

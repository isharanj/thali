// A restaurant's page: its dishes, a menu search, a veg switch, the cart beside it (a bar at the bottom on phones), and what customers said.

import { api, del, get, post, put, session } from '/js/api.js';
import { $, ask, dateOnly, emptyState, errorText, failure, h, icon, money, photo, price, quantityControl, ratingBadge, renderHeader, setCartCount, show, stars, vegMark } from '/js/ui.js';

renderHeader('menu');

const host = $('#restaurant');
const restaurantId = new URLSearchParams(location.search).get('id');
const user = session.user;
const isCustomer = Boolean(user && user.role === 'CUSTOMER');

let restaurant = null;
let sections = [];
let cart = { items: [], itemCount: 0, subtotal: 0, restaurantId: null };
const filter = { text: '', vegOnly: false };
let sectionWatcher = null;

const quantityInCart = (itemId) => (cart.items.find((line) => line.menuItemId === itemId) || { quantity: 0 }).quantity;

// ------------------------------------------------------------------ cart

/** Sets how many of a dish are in the cart. The server answers with the whole new cart, which is then redrawn. */
async function setQuantity(itemId, name, quantity) {
    if (!user) {
        location.href = `/auth.html?next=${encodeURIComponent(location.pathname + location.search)}`;
        return;
    }
    try {
        if (quantity <= 0) {
            cart = await del(`/api/cart/items/${itemId}`);
        } else if (quantityInCart(itemId) > 0) {
            cart = await put(`/api/cart/items/${itemId}`, { quantity });
        } else {
            cart = await addNew(itemId, quantity);
        }
    } catch (error) {
        failure(error);
    }
    renderCart();
    refreshAddButtons();
}

/** A cart holds one restaurant's food. If it has another's, the server answers CART_RESTAURANT_CONFLICT; we ask, then retry. */
async function addNew(menuItemId, quantity) {
    try {
        return await post('/api/cart/items', { menuItemId, quantity });
    } catch (error) {
        if (error.code !== 'CART_RESTAURANT_CONFLICT') {
            throw error;
        }
        const answer = await ask({
            title: 'Start a new cart?',
            message: `Your cart has food from ${cart.restaurantName || 'another restaurant'}. Adding this will empty it.`,
            yes: 'Start new cart', no: 'Keep my cart',
        });
        return answer ? post('/api/cart/items', { menuItemId, quantity, replaceCart: true }) : cart;
    }
}

function renderCart() {
    setCartCount(cart.itemCount);
    const side = $('#menu-side');
    const bar = $('#cart-bar');
    const count = `${cart.itemCount} item${cart.itemCount === 1 ? '' : 's'}`;
    if (!cart.itemCount) {
        show(side, h('div', { class: 'card flat' }, h('h2', {}, 'Your cart'), h('p', { class: 'muted' }, 'Dishes you add will show up here.')));
        show(bar);
        return;
    }
    const isHere = String(cart.restaurantId) === restaurantId;
    const missing = isHere ? Number(restaurant.minOrderAmount) - Number(cart.subtotal) : 0;
    show(side, h('div', { class: 'card flat' },
        h('h2', {}, 'Your cart'),
        isHere ? null : h('p', { class: 'muted' }, `From ${cart.restaurantName}`),
        cart.items.map((line) => h('div', { class: 'mini-line' },
            h('span', { class: 'name' }, line.name),
            quantityControl(line.name, line.quantity, (quantity) => setQuantity(line.menuItemId, line.name, quantity), 'small'))),
        h('div', { class: 'line total' }, h('span', {}, 'Subtotal'), h('span', {}, money(cart.subtotal))),
        missing > 0
            ? h('p', { class: 'notice warn' }, `Add ${price(missing)} more to reach the minimum order.`)
            : h('p', { class: 'muted small' }, 'Delivery and GST are added at checkout.'),
        h('a', { class: 'btn block', href: '/cart.html' }, 'Go to checkout')));
    show(bar, h('a', { class: 'cart-bar', href: '/cart.html' },
        h('span', {}, `${count} · ${money(cart.subtotal)}`), h('span', { class: 'row' }, 'View cart', icon('right'))));
}

// ------------------------------------------------------------------ menu

function addControl(item) {
    const quantity = quantityInCart(item.id);
    if (quantity > 0) {
        return quantityControl(item.name, quantity, (next) => setQuantity(item.id, item.name, next));
    }
    const button = h('button', { class: 'btn', type: 'button', 'aria-label': `Add ${item.name}` }, 'Add');
    button.addEventListener('click', async () => {
        button.disabled = true;
        await setQuantity(item.id, item.name, 1);
        button.disabled = false;
    });
    return button;
}

function refreshAddButtons() {
    const hadFocus = document.activeElement ? document.activeElement.closest('[data-item]') : null;
    for (const section of sections) {
        for (const item of section.items) {
            const slot = $(`[data-item="${item.id}"]`);
            if (slot) {
                show(slot, addControl(item));
            }
        }
    }
    if (hadFocus) {   // redrawing removes the pressed button, so put keyboard users back where they were
        $('button:last-of-type', hadFocus).focus();
    }
}

function dish(item) {
    const canAdd = restaurant.open && (!user || isCustomer);
    return h('article', { class: 'dish' },
        h('div', { class: 'grow' },
            vegMark(item.vegetarian),
            h('h3', {}, item.name),
            h('div', { class: 'price' }, price(item.price)),
            item.description ? h('p', {}, item.description) : null),
        h('div', { class: 'dish-photo' }, photo(item.imageUrl, item.name),
            canAdd ? h('div', { class: 'add', 'data-item': item.id }, addControl(item)) : null));
}

function visibleSections() {
    const text = filter.text.toLowerCase();
    return sections
        .map((section) => ({
            ...section,
            items: section.items.filter((item) => (!filter.vegOnly || item.vegetarian)
                && (!text || item.name.toLowerCase().includes(text) || (item.description || '').toLowerCase().includes(text))),
        }))
        .filter((section) => section.items.length > 0);
}

function renderMenu() {
    const visible = visibleSections();
    show($('#menu'), visible.length === 0
        ? emptyState(sections.length === 0 ? 'This restaurant has not added any dishes yet.' : 'No dishes match. Try another word or turn off the veg filter.')
        : visible.map((section) => h('section', { class: 'dishes', id: `section-${section.id}` }, h('h2', {}, section.name), section.items.map(dish))));
    show($('#menu-nav'), visible.map((section, index) => h('button', {
        class: 'chip', type: 'button', 'aria-pressed': String(index === 0), 'data-section': `section-${section.id}`,
        onclick: () => document.getElementById(`section-${section.id}`).scrollIntoView({ behavior: 'smooth' }),
    }, section.name)));
    highlightCurrentSection();
}

/** While scrolling, marks the category you are looking at. */
function highlightCurrentSection() {
    if (sectionWatcher) {
        sectionWatcher.disconnect();
    }
    sectionWatcher = new IntersectionObserver((entries) => {
        const current = entries.find((entry) => entry.isIntersecting);
        if (current) {
            for (const button of document.querySelectorAll('[data-section]')) {
                button.setAttribute('aria-pressed', String(button.dataset.section === current.target.id));
            }
        }
    }, { rootMargin: '-30% 0px -65% 0px' });
    document.querySelectorAll('.dishes').forEach((section) => sectionWatcher.observe(section));
}

function vegSwitch() {
    const button = h('button', { class: 'chip', type: 'button', 'aria-pressed': 'false' }, 'Veg only');
    button.addEventListener('click', () => {
        filter.vegOnly = !filter.vegOnly;
        button.setAttribute('aria-pressed', String(filter.vegOnly));
        renderMenu();
    });
    return button;
}

// ------------------------------------------------------------------ reviews

const REVIEWS_PER_PAGE = 5;

function reviewCard(review) {
    return h('li', { class: 'review' },
        h('div', { class: 'row between' }, h('strong', {}, review.customerName), h('span', { class: 'muted small' }, dateOnly(review.createdAt))),
        stars(review.rating),
        review.comment ? h('p', {}, review.comment) : null);
}

/** Loads one page of reviews under the ones already shown. Reviews are extra: if they fail to load, the menu still works. */
async function loadReviews(page) {
    const list = $('#review-list');
    const more = $('#review-more');
    try {
        const data = await get(`/api/restaurants/${restaurantId}/reviews?page=${page}&size=${REVIEWS_PER_PAGE}`, { auth: false });
        list.append(...data.content.map(reviewCard));
        const hasMore = data.page + 1 < data.totalPages;
        show(more, hasMore ? h('button', { class: 'btn secondary', type: 'button', onclick: (event) => {
            event.currentTarget.disabled = true;
            loadReviews(page + 1);
        } }, 'Show more reviews') : null);
    } catch (error) {
        show(more, h('p', { class: 'muted' }, 'The reviews could not be loaded. ', errorText(error)));
    }
}

function reviewSection() {
    return h('section', { class: 'reviews', id: 'reviews' },
        h('div', { class: 'reviews-head' }, h('h2', {}, 'Ratings and reviews'),
            restaurant.ratingCount ? [ratingBadge(restaurant), h('span', { class: 'muted' }, ratingCountText())] : null),
        restaurant.ratingCount ? null : h('p', { class: 'muted' }, 'Nobody has rated this restaurant yet. You can rate it after your order is delivered.'),
        h('ul', { id: 'review-list' }), h('div', { id: 'review-more' }));
}

const ratingCountText = () => `${restaurant.ratingCount} rating${restaurant.ratingCount === 1 ? '' : 's'}`;

// ------------------------------------------------------------------ page

function fact(label, value) {
    return h('div', {}, h('dt', {}, label), h('dd', {}, value));
}

function renderPage() {
    const hasMixedMenu = new Set(sections.flatMap((section) => section.items.map((item) => item.vegetarian))).size > 1;
    show(host,
        h('div', { class: 'place-head' },
            h('div', { class: 'cover' }, photo(restaurant.imageUrl, restaurant.name, { eager: true })),
            h('div', {},
                h('h1', {}, restaurant.name),
                h('div', { class: 'muted' }, [restaurant.cuisine, restaurant.addressLine, restaurant.city].filter(Boolean).join(' · ')),
                restaurant.description ? h('p', {}, restaurant.description) : null,
                h('dl', { class: 'place-facts' },
                    fact(restaurant.ratingCount ? ratingCountText() : 'No ratings yet', h('a', { href: '#reviews' }, ratingBadge(restaurant))),
                    fact('Delivery fee', Number(restaurant.deliveryFee) === 0 ? 'Free' : price(restaurant.deliveryFee)),
                    fact('Minimum order', price(restaurant.minOrderAmount)),
                    fact('Status', restaurant.open ? 'Open now' : 'Closed'),
                    restaurant.phone ? fact('Phone', restaurant.phone) : null))),
        user && !isCustomer ? h('div', { class: 'notice' }, 'You are logged in with a work account. Log in as a customer to order.') : null,
        restaurant.open ? null : h('div', { class: 'notice warn' }, 'This restaurant is closed right now. You can look at the menu, but not order.'),
        sections.length === 0 ? null : h('div', { class: 'menu-tools' },
            h('label', { class: 'header-search' }, icon('search'),
                h('input', {
                    type: 'search', placeholder: `Search ${restaurant.name}`, 'aria-label': 'Search this menu',
                    oninput: (event) => { filter.text = event.target.value.trim(); renderMenu(); },
                })),
            hasMixedMenu ? vegSwitch() : null),
        h('div', { class: 'menu-layout' },
            h('nav', { class: 'menu-nav', id: 'menu-nav', 'aria-label': 'Menu categories' }),
            h('div', { id: 'menu' }),
            h('aside', { class: 'menu-side', id: 'menu-side', 'aria-label': 'Your cart' })),
        reviewSection(),
        h('div', { id: 'cart-bar' }));
    renderMenu();
    renderCart();
    if (restaurant.ratingCount) {
        loadReviews(0);
    }
}

async function start() {
    if (!/^\d+$/.test(restaurantId || '')) {
        show(host, h('div', { class: 'notice error' }, 'No restaurant selected.'), h('p', {}, h('a', { class: 'btn', href: '/index.html' }, 'Browse restaurants')));
        return;
    }
    try {
        const [details, menu, currentCart] = await Promise.all([
            api(`/api/restaurants/${restaurantId}`, { auth: false }),
            api(`/api/restaurants/${restaurantId}/menu`, { auth: false }),
            isCustomer ? get('/api/cart').catch(() => cart) : cart,
        ]);
        restaurant = details;
        sections = menu.categories.filter((category) => category.items.length > 0);
        cart = currentCart;
        document.title = `${restaurant.name} - Thali`;
        renderPage();
    } catch (error) {
        show(host,
            h('div', { class: 'notice error' }, error.status === 404 ? 'This restaurant is not available.' : errorText(error)),
            h('p', {}, h('a', { class: 'btn', href: '/index.html' }, 'Browse restaurants')));
    }
}

start();

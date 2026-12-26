// Home: search, cravings, offers, filters and the restaurant cards.
// `search` below is the single source of truth. Every change goes: update `search` -> load() -> redraw, and load() also writes
// it to the address bar, so a search can be bookmarked, shared and survives the Back button.

import { get, session } from '/js/api.js';
import { findNearestCity, myCity } from '/js/my-city.js';
import { $, chosenCoupon, errorText, h, icon, offerTitle, photo, price, ratingBadge, renderHeader, show, toast } from '/js/ui.js';

renderHeader('home');

const form = $('#search');
const results = $('#results');
const pager = $('#pager');
const title = $('#results-title');
const filters = $('#filters');
const PAGE_SIZE = 12;

const CRAVINGS = [
    ['Biryani', 'biryani', 'chicken-biryani'], ['Dosa', 'dosa', 'masala-dosa'], ['Pizza', 'pizza', 'margherita'],
    ['Burgers', 'burger', 'cheese-burger'], ['Rolls', 'roll', 'chicken-kathi-roll'], ['Paneer', 'paneer', 'paneer-tikka'],
    ['Noodles', 'noodles', 'hakka-noodles'], ['Samosa', 'samosa', 'samosa'], ['Idli', 'idli', 'idli-sambar'],
    ['Momos', 'momos', 'veg-momos'], ['Salads', 'salad', 'greek-salad'], ['Cakes', 'cake', 'red-velvet-cake'],
    ['Gulab jamun', 'gulab jamun', 'gulab-jamun'], ['Lassi', 'lassi', 'sweet-lassi'],
];

// label -> what the API needs. "Newest" sorts by date, so newest first means descending; the same goes for the best rating.
const SORTS = {
    name: ['Sort: A to Z', { sortBy: 'NAME' }],
    rating: ['Rating: high to low', { sortBy: 'RATING', descending: 'true' }],
    fee: ['Delivery fee: low to high', { sortBy: 'DELIVERY_FEE' }],
    minimum: ['Minimum order: low to high', { sortBy: 'MIN_ORDER' }],
    newest: ['Newest first', { sortBy: 'NEWEST', descending: 'true' }],
};

const PRICES = { low: ['Dishes under ₹150', { maxPrice: '150' }], mid: ['₹150 to ₹300', { minPrice: '150', maxPrice: '300' }], high: ['Over ₹300', { minPrice: '300' }] };

const TOP_RATED = '4';   // the "Rated 4.0+" chip

const search = { q: '', city: '', sort: 'name', price: '', veg: false, top: false, page: 0 };

/** The city to look in: the one that was searched for, else the customer's own (found or typed earlier, see my-city.js). */
const cityInUse = () => search.city || myCity.get() || '';

function readUrl() {
    const params = new URLSearchParams(location.search);
    search.q = params.get('q') || '';
    search.city = params.get('city') || '';
    search.sort = params.get('sort') in SORTS ? params.get('sort') : 'name';
    search.price = params.get('price') in PRICES ? params.get('price') : '';
    search.veg = params.get('veg') === 'true';
    search.top = params.get('top') === 'true';
    search.page = Math.max(0, Number.parseInt(params.get('page') || '0', 10) || 0);
}

/** Only what differs from the plain home page, so the normal address stays short. */
function pageUrl() {
    const params = new URLSearchParams();
    for (const [key, value] of Object.entries(search)) {
        if (value && !(key === 'sort' && value === 'name')) {
            params.set(key, String(value));
        }
    }
    return params.size ? `/index.html?${params}` : '/index.html';
}

function apiUrl() {
    const params = new URLSearchParams({ ...SORTS[search.sort][1], ...(search.price ? PRICES[search.price][1] : {}) });
    if (search.q) {
        params.set('q', search.q);
    }
    if (cityInUse()) {
        params.set('city', cityInUse());
    }
    if (search.veg) {
        params.set('vegOnly', 'true');
    }
    if (search.top) {
        params.set('minRating', TOP_RATED);
    }
    params.set('page', String(search.page));
    params.set('size', String(PAGE_SIZE));
    return `/api/restaurants?${params}`;
}

/** Changes part of the search, goes back to the first page (unless told otherwise) and reloads. */
function update(change) {
    Object.assign(search, { page: 0 }, change);
    history.pushState(null, '', pageUrl());
    load();
}

function placeCard(restaurant) {
    const fee = Number(restaurant.deliveryFee) === 0 ? 'Free delivery' : `${price(restaurant.deliveryFee)} delivery`;
    return h('a', { class: `place-card ${restaurant.open ? '' : 'closed'}`.trim(), href: `/restaurant.html?id=${restaurant.id}` },
        h('div', { class: 'place-photo' }, photo(restaurant.imageUrl, restaurant.name),
            h('span', { class: 'place-tag' }, restaurant.open ? fee : 'Closed now')),
        h('div', { class: 'place-title' }, h('h3', {}, restaurant.name), ratingBadge(restaurant)),
        h('div', { class: 'facts' }, [restaurant.cuisine, restaurant.city].filter(Boolean).join(' · ')),
        h('div', { class: 'facts' }, Number(restaurant.minOrderAmount) > 0 ? `${price(restaurant.minOrderAmount)} minimum order` : 'No minimum order'));
}

function renderFilters() {
    const sort = h('select', { 'aria-label': 'Sort restaurants', onchange: (event) => update({ sort: event.target.value }) },
        Object.entries(SORTS).map(([key, [label]]) => h('option', { value: key, selected: key === search.sort }, label)));
    const chip = (label, pressed, change) => h('button', { class: 'chip', type: 'button', 'aria-pressed': String(pressed), onclick: () => update(change) }, label);
    const filtered = search.veg || search.top || search.price || search.sort !== 'name';
    show(filters, sort,
        chip('Rated 4.0+', search.top, { top: !search.top }),
        chip('Pure veg', search.veg, { veg: !search.veg }),
        Object.entries(PRICES).map(([key, [label]]) => chip(label, search.price === key, { price: search.price === key ? '' : key })),
        filtered ? h('button', { class: 'btn secondary small', type: 'button', onclick: () => update({ veg: false, top: false, price: '', sort: 'name' }) }, 'Clear filters') : null);
}

function renderCravings() {
    const list = $('#craving-list');
    show(list, CRAVINGS.map(([label, q, image]) => h('a', {
        class: 'craving', href: `/index.html?q=${encodeURIComponent(q)}`,
        onclick: (event) => {
            if (!event.ctrlKey && !event.metaKey && !event.shiftKey) {   // let "open in a new tab" work as usual
                event.preventDefault();
                update({ q });
                window.scrollTo({ top: 0 });
            }
        },
    }, photo(`/images/food/${image}.jpg`, ''), label)));
    const scroll = (direction) => list.scrollBy({ left: direction * list.clientWidth * 0.8, behavior: 'smooth' });
    show($('#craving-buttons'),
        h('button', { type: 'button', 'aria-label': 'Previous dishes', onclick: () => scroll(-1) }, icon('left')),
        h('button', { type: 'button', 'aria-label': 'More dishes', onclick: () => scroll(1) }, icon('right')));
}

/** What the ticket shouts: the amount in big letters, the rest small. */
function offerStub(offer) {
    const [big, small] = {
        PERCENTAGE: [`${Number(offer.discountValue)}%`, 'off'],
        FLAT: [price(offer.discountValue), 'off'],
        FREE_DELIVERY: ['Free', 'delivery'],
    }[offer.type] || [offer.code, ''];
    return h('div', { class: 'offer-stub', 'aria-hidden': 'true' }, h('strong', {}, big), small);
}

function offerTicket(offer, redraw) {
    const chosen = chosenCoupon.get() === offer.code;
    const choose = () => {
        chosenCoupon.set(chosen ? '' : offer.code);
        toast(chosen ? `${offer.code} removed` : `${offer.code} is saved. We will apply it in your cart.`, chosen ? 'info' : 'ok');
        redraw(offer.code);
    };
    return h('article', { class: 'offer' }, offerStub(offer),
        h('div', { class: 'offer-body' },
            h('h3', {}, offerTitle(offer)),
            h('p', { class: 'muted small' }, Number(offer.minOrderAmount) > 0 ? `On orders from ${price(offer.minOrderAmount)}` : 'On any order',
                offer.description ? h('span', {}, offer.description) : null),
            h('div', { class: 'row between' },
                h('span', { class: 'code' }, offer.code),
                h('button', {
                    class: 'btn small secondary', type: 'button', 'aria-pressed': String(chosen), 'data-code': offer.code,
                    'aria-label': `Use offer ${offer.code}`, onclick: choose,
                }, chosen ? [icon('check'), 'Saved'] : 'Use offer'))));
}

/** Only shoppers can use offers, so the section stays hidden for other accounts, and when there is nothing to show. */
async function loadOffers() {
    if (session.user && session.user.role !== 'CUSTOMER') {
        return;
    }
    let offers;
    try {
        offers = await get('/api/offers', { auth: false });
    } catch {
        return;   // the page works fine without offers
    }
    const list = $('#offer-list');
    const redraw = (focusCode) => {
        show(list, offers.map((offer) => offerTicket(offer, redraw)));
        if (focusCode) {   // the clicked button was replaced, so give its successor the keyboard focus
            list.querySelector(`[data-code="${CSS.escape(focusCode)}"]`).focus({ preventScroll: true });
        }
    };
    redraw();
    $('#offers').classList.toggle('hidden', offers.length === 0);
}

function renderPager(data) {
    show(pager, data.totalPages <= 1 ? null : [
        h('button', { class: 'btn secondary', type: 'button', disabled: data.page === 0, onclick: () => goToPage(data.page - 1) }, 'Previous'),
        h('span', { class: 'muted' }, `Page ${data.page + 1} of ${data.totalPages}`),
        h('button', { class: 'btn secondary', type: 'button', disabled: data.page + 1 >= data.totalPages, onclick: () => goToPage(data.page + 1) }, 'Next'),
    ]);
}

function goToPage(page) {
    update({ page });
    title.scrollIntoView({ behavior: 'smooth', block: 'center' });
}

function heading(count) {
    const places = count === 1 ? '1 restaurant' : `${count} restaurants`;
    const where = cityInUse() ? ` in ${cityInUse()}` : '';
    return search.q ? `${places}${where} for “${search.q}”` : `${places} to order from${where}`;
}

// ---------------------------------------------------------------- the customer's city

let place = 'idle';      // 'idle', 'asking' (waiting for the browser) or 'far' (no restaurant near the customer)
let closestCity = '';
let searches = 0;         // counts pressed searches, so a slow location answer can tell that it comes too late

/** The line under the search box: what we know about the customer's city and what they can do about it. */
function renderPlaceNote() {
    const link = (label, onclick) => h('button', { class: 'text-button', type: 'button', onclick }, label);
    const city = myCity.get();
    show($('#place-note'),
        place === 'asking' ? 'Allow location access and we will fill in your city.'
            : city ? [`Showing restaurants in ${city}. `, link('Show every city', () => { myCity.set(''); update({ city: '' }); })]
                : place === 'far' ? `We do not deliver near you yet. Our closest city is ${closestCity}.`
                    : link('Use my location to find my city', () => detectCity({ asked: true })));
}

/**
 * Fills in the city from the customer's position. The page does this once by itself; `asked` means they pressed the button.
 * Only then a refusal gets a message: somebody who just said no to the browser does not need to hear it again.
 */
async function detectCity({ asked = false } = {}) {
    const cityField = form.elements.city;
    const before = cityField.value;
    const searchesBefore = searches;
    place = 'asking';
    renderPlaceNote();
    try {
        const nearest = await findNearestCity();
        if (cityField.value !== before || searches !== searchesBefore) {   // they typed or searched meanwhile: that counts more
            place = 'idle';
            renderPlaceNote();
            return;
        }
        place = nearest.nearby ? 'idle' : 'far';
        closestCity = nearest.city;
        myCity.set(nearest.nearby ? nearest.city : '');
        Object.assign(search, { city: '', page: 0 });
        history.replaceState(null, '', pageUrl());
        load();
    } catch (error) {
        place = 'idle';
        if (myCity.get() === null) {
            myCity.set('');   // do not ask again on every page they open
        }
        renderPlaceNote();
        if (asked) {
            toast(error.code === 1   // GeolocationPositionError.PERMISSION_DENIED
                ? 'Location is switched off for this site. Allow it in your browser, or type your city.'
                : 'We could not find your city. Please type it.', 'info');
        }
    }
}

let latest = 0;

async function load() {
    const request = ++latest;   // a slow answer to an old search must not overwrite a newer one
    form.elements.q.value = search.q;
    form.elements.city.value = cityInUse();
    renderPlaceNote();
    document.body.classList.toggle('searching', Boolean(search.q || search.city));
    renderFilters();
    show(results, Array.from({ length: 4 }, () => h('div', { class: 'skeleton', 'aria-hidden': 'true' })));
    try {
        const data = await get(apiUrl(), { auth: false });
        if (request !== latest) {
            return;
        }
        title.textContent = heading(data.totalElements);
        show(results, data.content.map(placeCard));
        if (data.content.length === 0) {
            show(results, h('div', { class: 'stack' },
                h('p', { class: 'muted' }, 'Nothing matches that search yet. Try a different dish, or see everything.'),
                h('button', { class: 'btn', type: 'button', onclick: () => { myCity.set(''); update({ q: '', city: '', veg: false, top: false, price: '', sort: 'name' }); } }, 'See all restaurants')));
        }
        renderPager(data);
    } catch (error) {
        if (request !== latest) {
            return;
        }
        title.textContent = 'Restaurants';
        show(results, h('div', { class: 'notice error', role: 'alert' }, errorText(error)));
        show(pager);
    }
}

form.addEventListener('submit', (event) => {
    event.preventDefault();
    searches += 1;
    const city = form.elements.city.value.trim();
    myCity.set(city);   // an emptied field counts too: they want every city
    update({ q: form.elements.q.value.trim(), city });
});

window.addEventListener('popstate', () => {   // Back and Forward buttons
    readUrl();
    load();
});

$('#place-label').prepend(icon('pin'));
$('#what-label').prepend(icon('search'));
readUrl();
renderCravings();
loadOffers();
load();
if (myCity.get() === null && !search.city && (!session.user || session.user.role === 'CUSTOMER')) {
    detectCity();
}

// The landing page: one dish fills the screen, then the craving wall, the brand band and the offers.
// tour-stage.js moves things, tour-worlds.js says what they are; this file connects them to the real menu, cart and offers.

import { addToCart, goToLogin } from '/js/add-to-cart.js';
import { get, session } from '/js/api.js';
import { myCity } from '/js/my-city.js';
import { hideOfferLinks, renderFrame } from '/js/tour-frame.js';
import { startStage, animated } from '/js/tour-stage.js';
import { WORLDS } from '/js/tour-worlds.js';
import { $, chosenCoupon, failure, h, icon, offerTitle, price, setCartCount, show, toast, vegMark, withBusy } from '/js/ui.js';

const gsap = window.gsap;
const user = session.user;
const canOrder = !user || user.role === 'CUSTOMER';

const imageOf = (world, props = {}) => h('img', {
    src: `/images/tour/${world.image.name}.webp`, width: world.image.width, height: world.image.height,
    alt: '', loading: 'lazy', decoding: 'async', draggable: 'false', ...props,
});
const searchFor = (world) => `/index.html?q=${encodeURIComponent(world.search)}`;

// ------------------------------------------------------------------ the dish behind each world

const lookups = new Map();
const refills = [];   // fills in one dish again; the stage and every tile add theirs

/** The customer's city was found: prices and restaurants now have to come from there. */
function lookAgain() {
    lookups.clear();
    refills.forEach((fill) => fill());
}

/** Finds the dish on a real menu: { item, restaurant }, or null when no restaurant sells it. Every dish is looked up once per city. */
function lookup(world) {
    if (!lookups.has(world.key)) {
        const promise = findOnMenus(world);
        promise.catch(() => lookups.delete(world.key));   // no answer from the server: the next try asks again
        lookups.set(world.key, promise);
    }
    return lookups.get(world.key);
}

async function findOnMenus(world) {
    const query = new URLSearchParams({ q: world.dish, size: 5 });
    if (myCity.get()) {
        query.set('city', myCity.get());
    }
    const found = await get(`/api/restaurants?${query}`, { auth: false });
    const openFirst = [...found.content].sort((a, b) => Number(b.open) - Number(a.open));
    for (const restaurant of openFirst) {
        const menu = await get(`/api/restaurants/${restaurant.id}/menu`, { auth: false });
        const item = menu.categories.flatMap((category) => category.items).find((each) => each.name === world.dish);
        if (item) {
            return { item, restaurant };
        }
    }
    return null;
}

/** What the button under a dish can do right now, in the words that stand on it. */
function offerToBuy(world, found) {
    if (!found) {
        return { label: `Find ${world.label.toLowerCase()} near you`, href: searchFor(world) };
    }
    if (!canOrder) {
        return { label: 'See the menu', href: `/restaurant.html?id=${found.restaurant.id}` };
    }
    if (!found.restaurant.open) {
        return { label: 'Closed now. See others', href: searchFor(world) };
    }
    return { label: 'Add to cart', href: null };
}

/** Fills a price, a "from ..." line and a button; used by the stage and by the craving wall. `isCurrent` drops late answers. */
async function fillIn({ world, priceHost, fromHost, button, isCurrent = () => true }) {
    const answer = lookup(world);
    let found;
    try {
        found = await answer;
    } catch {
        return;   // the button still works: pressing it tries again and shows the error
    }
    if (!isCurrent() || lookups.get(world.key) !== answer) {   // another dish by now, or another city
        return;
    }
    show(priceHost, found ? price(found.item.price) : null);
    show(fromHost, found
        ? [vegMark(found.item.vegetarian), 'from ', h('a', { href: `/restaurant.html?id=${found.restaurant.id}` }, found.restaurant.name)]
        : 'Not on a menu here yet');
    const { label } = offerToBuy(world, found);
    show(button, label);
    button.setAttribute('aria-label', label === 'Add to cart' ? `Add ${world.dish} to cart` : label);
}

async function buy(world, button, dishImage) {
    try {
        const found = await lookup(world);
        const { href } = offerToBuy(world, found);
        if (href) {
            location.href = href;
            return;
        }
        if (!user) {
            goToLogin(`/?dish=${world.key}`);
            return;
        }
        const cart = await addToCart(found.item.id);
        if (cart) {
            await flyToCart(dishImage);
            setCartCount(cart.itemCount);
            toast(`${world.dish} is in your cart.`, 'ok');
        }
    } catch (error) {
        failure(error);
    }
}

/** A small copy of the dish jumps into the cart link. Only for show: the server has already said yes. */
async function flyToCart(dishImage) {
    const cartLink = $('.nav a[href="/cart.html"]');
    if (!animated() || !cartLink) {
        return;
    }
    const from = dishImage.getBoundingClientRect();
    const to = cartLink.getBoundingClientRect();
    const size = Math.min(from.width, 260);
    const flyer = h('img', { class: 'flyer', src: dishImage.currentSrc || dishImage.src, alt: '', width: Math.round(size) });
    flyer.style.left = `${from.left + from.width / 2 - size / 2}px`;
    flyer.style.top = `${from.top + from.height / 2 - size / 2}px`;
    document.body.append(flyer);
    const x = to.left + to.width / 2 - (from.left + from.width / 2);
    const y = to.top + to.height / 2 - (from.top + from.height / 2);
    // sideways at an even pace, up or down slowly first: together that makes a curve
    await gsap.timeline()
        .to(flyer, { x, duration: .75, ease: 'power1.inOut' }, 0)
        .to(flyer, { y, duration: .75, ease: y < 0 ? 'power2.out' : 'back.in(1.6)' }, 0)
        .to(flyer, { scale: .12, rotation: 200, duration: .75, ease: 'power2.in' }, 0)
        .to(flyer, { autoAlpha: 0, duration: .12 }, .68);
    flyer.remove();
    gsap.fromTo(cartLink, { scale: 1.25 }, { scale: 1, duration: .6, ease: 'elastic.out(1, .4)', clearProps: 'transform' });
}

// ------------------------------------------------------------------ the stage

function setUpStage() {
    const button = $('#buy-button');
    let shown = null;
    const fill = () => {
        const world = shown;
        return fillIn({ world, priceHost: $('#dish-price'), fromHost: $('#dish-from'), button, isCurrent: () => shown === world });
    };

    const stage = startStage(WORLDS, {
        first: Math.max(0, WORLDS.findIndex((world) => world.key === new URLSearchParams(location.search).get('dish'))),
        onShow(world) {
            shown = world;
            $('#dish-name').textContent = world.dish;
            $('#dish-text').textContent = world.text;
            show($('#dish-price'));
            show($('#dish-from'));
            show(button, 'Add to cart');
            button.setAttribute('aria-label', `Add ${world.dish} to cart`);
            $('meta[name="theme-color"]').content = getComputedStyle(document.body).getPropertyValue('--world').trim();
            fill();
        },
    });
    refills.push(fill);
    button.addEventListener('click', () => {
        const world = shown;
        withBusy(button, () => buy(world, button, $(`.stage-dish[data-world="${world.key}"]`)));
    });
    return stage;
}

// ------------------------------------------------------------------ the craving wall

function cravingTile(world) {
    const image = imageOf(world, { class: 'pick-dish' });
    const priceHost = h('span', { class: 'pick-price' });
    const fromHost = h('p', { class: 'pick-from' });
    const button = h('button', { class: 'pill', type: 'button', 'aria-label': `Add ${world.dish} to cart` }, 'Add to cart');
    button.addEventListener('click', () => withBusy(button, () => buy(world, button, image)));

    const ingredients = [...new Set(world.pieces.map((item) => item.name))].slice(0, 4);
    const tile = h('article', { class: 'pick', 'data-world': world.key },
        h('div', { class: 'pick-back', 'data-world': world.key, 'aria-hidden': 'true' }, h('div', { class: 'pattern' })),
        h('div', { class: 'pick-picture', 'aria-hidden': 'true' },
            ingredients.map((name) => h('img', { class: 'pick-piece', src: `/images/tour/pieces/${name}.svg`, alt: '', loading: 'lazy' })), image),
        h('div', { class: 'pick-text' }, h('h3', {}, world.label),
            world.dish.toLowerCase() === world.label.toLowerCase() ? null : h('p', {}, world.dish), fromHost,
            h('div', { class: 'pick-buy' }, priceHost, button)));
    tilt(tile);
    const fill = () => fillIn({ world, priceHost, fromHost, button });
    refills.push(fill);
    fill();
    return tile;
}

/** With a mouse, the tile leans towards the pointer. CSS does the drawing; this only says where the pointer is (-1 to 1). */
function tilt(tile) {
    tile.addEventListener('pointermove', (event) => {
        if (event.pointerType !== 'mouse') {
            return;
        }
        const box = tile.getBoundingClientRect();
        tile.style.setProperty('--lean-x', ((event.clientX - box.left) / box.width * 2 - 1).toFixed(3));
        tile.style.setProperty('--lean-y', ((event.clientY - box.top) / box.height * 2 - 1).toFixed(3));
    });
    tile.addEventListener('pointerleave', () => {
        tile.style.removeProperty('--lean-x');
        tile.style.removeProperty('--lean-y');
    });
}

// ------------------------------------------------------------------ offers

/** Three dishes per poster, taken in turn from the five. They decorate the offer; every offer is valid for any dish. */
function offerPoster(offer, index, redraw) {
    const dishes = [0, 1, 2].map((step) => WORLDS[(index * 2 + step) % WORLDS.length]);
    const chosen = chosenCoupon.get() === offer.code;
    const choose = () => {
        chosenCoupon.set(chosen ? '' : offer.code);
        toast(chosen ? `${offer.code} removed` : `${offer.code} is saved. We will apply it in your cart.`, chosen ? 'info' : 'ok');
        redraw(offer.code);
    };
    return h('article', { class: 'poster', 'data-world': WORLDS[(index * 2 + 1) % WORLDS.length].key },
        h('h3', {}, offerTitle(offer)),
        h('p', {}, Number(offer.minOrderAmount) > 0 ? `On orders from ${price(offer.minOrderAmount)}` : 'On any order',
            offer.description ? h('span', {}, offer.description) : null),
        h('div', { class: 'poster-buy' },
            h('button', { class: 'pill', type: 'button', 'aria-pressed': String(chosen), 'data-code': offer.code, 'aria-label': `Use offer ${offer.code}`, onclick: choose },
                chosen ? [icon('check'), 'Saved'] : 'Use offer'),
            h('span', { class: 'poster-code' }, offer.code)),
        h('div', { class: 'poster-dishes', 'aria-hidden': 'true' }, dishes.map((world) => imageOf(world))));
}

async function showOffers() {
    if (!canOrder) {
        return;   // their header and footer have no offer links
    }
    let offers;
    try {
        offers = (await get('/api/offers', { auth: false })).slice(0, 3);
    } catch {
        offers = [];   // the page works fine without offers
    }
    if (offers.length === 0) {
        hideOfferLinks();
        return;
    }
    const redraw = (focusCode) => {
        show($('#posters'), offers.map((offer, index) => offerPoster(offer, index, redraw)));
        if (focusCode) {
            $(`#posters [data-code="${CSS.escape(focusCode)}"]`).focus();   // redrawing removed the pressed button
        }
    };
    redraw();
    $('#deals').classList.remove('hidden');
    if (window.ScrollTrigger) {
        window.ScrollTrigger.refresh();   // the page became longer
    }
}

// ------------------------------------------------------------------ movement while scrolling

/** `scrub` ties a movement to the scrollbar: it plays forward and backward as you scroll. matchMedia undoes it for reduced motion. */
function moveWithScroll() {
    if (!gsap || !window.ScrollTrigger) {
        return;
    }
    gsap.registerPlugin(window.ScrollTrigger);
    gsap.matchMedia().add('(prefers-reduced-motion: no-preference)', () => {
        const through = (trigger) => ({ trigger, start: 'top bottom', end: 'bottom top', scrub: .6 });
        gsap.fromTo('.band-line:nth-child(1)', { xPercent: 6 }, { xPercent: -6, ease: 'none', scrollTrigger: through('.band') });
        gsap.fromTo('.band-line:nth-child(2)', { xPercent: -4 }, { xPercent: 4, ease: 'none', scrollTrigger: through('.band') });
        gsap.utils.toArray('.band-dish').forEach((dish, index) => {
            const distance = [190, 90, 260][index % 3] * (innerWidth < 720 ? .25 : 1);
            gsap.fromTo(dish, { y: distance, rotation: index % 2 ? 24 : -24 }, { y: -distance, rotation: index % 2 ? -24 : 24, ease: 'none', scrollTrigger: through('.band') });
        });
        gsap.utils.toArray('.pick-picture').forEach((picture) => {
            gsap.fromTo(picture, { y: 46 }, { y: -26, ease: 'none', scrollTrigger: through(picture.parentElement) });
        });
        // leaving the first screen: the big word stays behind a little
        gsap.to('.stage-inner', { yPercent: 14, ease: 'none', scrollTrigger: { trigger: '#stage', start: 'top top', end: 'bottom top', scrub: true } });
    });
}

// ------------------------------------------------------------------ start

renderFrame({ onCity: lookAgain });
setUpStage();
show($('#picks'), WORLDS.map(cravingTile));
moveWithScroll();
showOffers();

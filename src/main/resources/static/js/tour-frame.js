// Header and footer of the landing page. The header lies see-through over the first dish and becomes a solid bar further down.
// Its pieces (logo, links, search, account) are the same ones every other page uses, see js/ui.js.

import { session } from '/js/api.js';
import { findNearestCity, myCity } from '/js/my-city.js';
import { $, accountLinks, brand, h, icon, navigation, refreshCartCount, searchForm, show, toast, userBox, withBusy } from '/js/ui.js';

const user = session.user;
const isShopper = !user || user.role === 'CUSTOMER';

/** `onCity` is called when the customer's city was found, so the page can look for its dishes there. */
export function renderFrame({ onCity }) {
    const header = $('#site-header');
    const search = searchForm({ id: 'top-search' });
    show(header, h('div', { class: 'inner' },
        brand(),
        isShopper ? cityButton(onCity) : null,
        navigation([
            ['home', '/index.html', 'Restaurants', 'home'],
            ['cravings', '#cravings', 'Cravings', 'flame'],
            isShopper ? ['offers', '#deals', 'Offers', 'tag'] : null,
            ...accountLinks(user),
        ].filter(Boolean)),
        isShopper ? [searchToggle(search), search] : null,
        userBox(user, h('a', { class: 'sign-up', href: '/auth.html?mode=register' }, 'Sign up'), h('a', { class: 'btn small', href: '/auth.html' }, 'Log in'))));

    turnSolid(header);
    fillFooter();
    if (user && user.role === 'CUSTOMER') {
        refreshCartCount();
    }
}

/** Links to the offers make no sense when there are none. */
export function hideOfferLinks() {
    document.querySelectorAll('a[href="#deals"]').forEach((link) => link.classList.add('hidden'));
}

// ------------------------------------------------------------------ city

/** Knows the city: a link to its restaurants. Does not know it: a button that finds it. */
function cityButton(onCity) {
    const host = h('div', { class: 'city' });

    const render = () => {
        const city = myCity.get();
        if (city) {
            show(host, h('a', { href: '/index.html', 'aria-label': `Restaurants in ${city}` }, icon('pin'), h('span', {}, city)));
            return;
        }
        const button = h('button', { type: 'button' }, icon('pin'), h('span', {}, 'Find my city'));
        button.addEventListener('click', () => withBusy(button, () => find({ asked: true })));
        show(host, button);
    };

    /** Without `asked` nothing is said when it does not work out: the customer did not ask for anything. */
    const find = async ({ asked }) => {
        try {
            const { city, nearby } = await findNearestCity();
            myCity.set(nearby ? city : '');
            render();
            if (nearby) {
                onCity();
            } else if (asked) {
                toast(`We do not deliver near you yet. Our closest city is ${city}.`, 'info');
            }
        } catch (error) {
            if (asked) {
                toast(error.code === 1   // GeolocationPositionError.PERMISSION_DENIED
                    ? 'Location is switched off for this site. Allow it in your browser, or type your city on the Restaurants page.'
                    : 'We could not find your city. You can type it on the Restaurants page.', 'info');
            }
        }
    };

    render();
    if (myCity.get() === null) {
        whenAlreadyAllowed(() => find({ asked: false }));
    }
    return host;
}

/** A question from the browser should not be the first thing a visitor sees, so the page only looks by itself after an earlier yes. */
async function whenAlreadyAllowed(action) {
    try {
        if ((await navigator.permissions.query({ name: 'geolocation' })).state === 'granted') {
            action();
        }
    } catch {
        // an old browser that cannot tell: the button is still there
    }
}

// ------------------------------------------------------------------ search and scrolling

/** Where the header has no room for the search box, this button opens it below the header. */
function searchToggle(search) {
    const toggle = h('button', { class: 'search-toggle', type: 'button', 'aria-label': 'Search', 'aria-expanded': 'false', 'aria-controls': 'top-search' }, icon('search'));
    const setOpen = (open) => {
        search.classList.toggle('is-open', open);
        toggle.setAttribute('aria-expanded', String(open));
    };
    toggle.addEventListener('click', () => {
        const open = !search.classList.contains('is-open');
        setOpen(open);
        if (open) {
            search.elements.q.focus();
        }
    });
    search.addEventListener('keydown', (event) => {
        if (event.key === 'Escape' && search.classList.contains('is-open')) {
            setOpen(false);
            toggle.focus();
        }
    });
    return toggle;
}

/** Solid once the first screen is gone, see-through again only at the very top, so it does not vanish halfway up. */
function turnSolid(header) {
    const stage = $('#stage');
    const update = () => {
        if (window.scrollY >= stage.offsetHeight - header.offsetHeight) {
            header.classList.add('is-solid');
        } else if (window.scrollY < 8) {
            header.classList.remove('is-solid');
        }
    };
    window.addEventListener('scroll', update, { passive: true });
    update();   // the browser may have restored a position further down
}

// ------------------------------------------------------------------ footer

/** The footer is written in tour.html; only the account links depend on who is looking. */
function fillFooter() {
    const links = user ? accountLinks(user).map(([, href, label]) => [href, label])
        : [['/auth.html', 'Log in'], ['/auth.html?mode=register', 'Sign up']];
    show($('#footer-account'), links.map(([href, label]) => h('li', {}, h('a', { href }, label))));
    if (!isShopper) {
        hideOfferLinks();
    }
}

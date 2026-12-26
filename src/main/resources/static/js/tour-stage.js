// The full-screen stage of the tour page: shows one food world at a time and animates the change to the next.
//
// How it stays calm when somebody clicks fast: there is only ever ONE change running. A click during a change is remembered
// in `waiting` (the latest click wins), the running change is sped up, and when it ends the stage moves on to the waiting one.
//
// The animations use GSAP (js/vendor/gsap, loaded by tour.html as a normal script, so it is on `window`). For people who ask
// their device for less motion, and when GSAP is missing, worlds are swapped without any animation.

import { $, h, show } from '/js/ui.js';

const gsap = window.gsap;
const calm = window.matchMedia('(prefers-reduced-motion: reduce)');
export const animated = () => Boolean(gsap) && !calm.matches;

const SECONDS_PER_WORLD = 7;
const SWIPE_PIXELS = 50;
const FAST_FORWARD = 3;
const PARALLAX = { back: -14, word: -8, mid: 18, dish: 10, front: 44 };   // how far each layer follows the mouse, in pixels

// ------------------------------------------------------------------ how each dish arrives

// Every function returns a small timeline. `side` is 1 when moving forward and -1 when moving back.
const ENTRANCES = {
    rise: (dish) => gsap.timeline()
        .fromTo(dish, { y: () => innerHeight * .7, scale: .55, rotation: -70 }, { y: 0, scale: 1, rotation: 0, duration: 1.05, ease: 'back.out(1.25)' }),
    drop: (dish) => gsap.timeline()
        .set(dish, { transformOrigin: '50% 100%' })
        .fromTo(dish, { y: () => -innerHeight, rotation: -8 }, { y: 0, rotation: 0, duration: .45, ease: 'power2.in' })
        .to(dish, { scaleY: .84, scaleX: 1.1, duration: .09, ease: 'power1.out' })
        .to(dish, { scaleY: 1, scaleX: 1, duration: .75, ease: 'elastic.out(1.1, .42)' }),
    spin: (dish, side) => gsap.timeline()
        .fromTo(dish, { x: () => side * innerWidth * .9, rotation: side * 330, scale: .7 }, { x: 0, rotation: 0, scale: 1, duration: 1.15, ease: 'power3.out' }),
    roll: (dish, side) => gsap.timeline()
        .fromTo(dish, { x: () => side * innerWidth * .9, rotation: side * 360 }, { x: 0, rotation: 0, duration: 1.1, ease: 'power2.out' }, 0)
        .fromTo(dish, { y: () => -innerHeight * .38 }, { y: 0, duration: 1.1, ease: 'bounce.out' }, 0),
    wobble: (dish) => gsap.timeline()
        .set(dish, { transformOrigin: '50% 90%' })
        .fromTo(dish, { y: () => -innerHeight * .8, scaleY: 1.25, scaleX: .85 }, { y: 0, duration: .5, ease: 'power2.in' })
        .to(dish, { scaleY: 1, scaleX: 1, duration: 1, ease: 'elastic.out(1, .32)' }),
};

/** The edge of the colour that spreads over the screen: a circle whose rim is pushed in and out by two waves. */
function blob(x, y, radius, turn) {
    const points = [];
    for (let i = 0; i < 64; i += 1) {
        const angle = (i / 64) * Math.PI * 2;
        const wave = 1 + .07 * Math.sin(angle * 5 + turn) + .045 * Math.sin(angle * 3 - turn * 1.6);
        points.push(`${(x + Math.cos(angle) * radius * wave).toFixed(1)}px ${(y + Math.sin(angle) * radius * wave).toFixed(1)}px`);
    }
    return `polygon(${points.join(',')})`;
}

// ------------------------------------------------------------------ the stage

/**
 * Starts the stage. `onShow(world)` is called whenever another world's text has to appear.
 * Returns { go(key) }, so the rest of the page can bring a dish on stage too.
 */
export function startStage(worlds, { first = 0, onShow }) {
    const stage = $('#stage');
    const layers = Object.fromEntries(['backdrops', 'back', 'word', 'mid', 'dish', 'front'].map((name) => [name, $(`[data-layer="${name}"]`, stage)]));
    const copy = $('#copy');
    const ring = $('#ring');
    const thumbs = [...stage.querySelectorAll('[data-thumb]')];
    const playButton = $('#play');
    const scenes = new Map();

    let current = first;
    let heading = first;       // where the clicks so far lead to; the same as `current` when nothing moves
    let running = null;        // the timeline of the change in progress
    let waiting = null;        // the world somebody asked for in the meantime
    let countdown = null;      // fills the progress bar, then moves on
    let wantsAutoplay = animated();

    // -------------------------------------------------------------- building a world

    function buildDish(world) {
        const { name, width, height, alt } = world.image;
        return h('img', { class: 'stage-dish', 'data-world': world.key, src: `/images/tour/${name}.webp`, width, height, alt, decoding: 'async', draggable: 'false' });
    }

    function buildPiece(item, index) {
        const image = h('img', { src: `/images/tour/pieces/${item.name}.svg`, alt: '', draggable: 'false' });
        const element = h('span', { class: item.phone ? 'piece' : 'piece wide-only' }, image);
        const [phoneX, phoneY] = item.phone || [0, 0];
        for (const [name, value] of Object.entries({
            '--x': `${item.x}%`, '--y': `${item.y}%`, '--phone-x': `${phoneX}%`, '--phone-y': `${phoneY}%`,
            '--size': item.size, '--turn': `${item.turn}deg`, '--beat': `${5 + (index % 4) * .8}s`, '--late': `${-index * .7}s`,
        })) {
            element.style.setProperty(name, value);
        }
        return element;
    }

    /** All elements of one world, hidden until setVisible(true). The first world's backdrop, word and dish are already in the HTML, so they are visible at once. */
    function scene(index) {
        if (scenes.has(index)) {
            return scenes.get(index);
        }
        const world = worlds[index];
        const existing = (layer) => $(`[data-world="${world.key}"]`, layers[layer]);
        const backdrop = existing('backdrops') || h('div', { class: 'backdrop', 'data-world': world.key }, h('div', { class: 'pattern' }));
        const word = existing('word') || h('div', { class: 'word', 'data-world': world.key });
        const dish = existing('dish') || buildDish(world);
        word.style.setProperty('--word-width', world.wordWidth);
        dish.style.setProperty('--size', world.size.desktop);
        dish.style.setProperty('--phone-size', world.size.phone);
        const letters = [...world.word].map((letter) => h('span', {}, letter === ' ' ? '\u00a0' : letter));
        show(word, letters);

        const pieces = [];
        const groups = ['back', 'mid', 'front'].map((depth) => {
            const items = world.pieces.map((item, i) => [item, i]).filter(([item]) => item.depth === depth).map(([item, i]) => buildPiece(item, i));
            pieces.push(...items);
            const group = h('div', { class: 'pieces' }, items);
            layers[depth].append(group);
            return group;
        });
        const parts = [backdrop, word, dish, ...groups];
        for (const [part, layer] of [[backdrop, 'backdrops'], [word, 'word'], [dish, 'dish']]) {
            if (!part.isConnected) {
                layers[layer].append(part);
            }
        }
        const built = {
            backdrop, letters, dish, pieces,
            setVisible: (visible) => parts.forEach((part) => { part.hidden = !visible; }),
        };
        built.setVisible(false);
        scenes.set(index, built);
        return built;
    }

    /** Waits until the dish photo can be drawn, so it never pops in half-way; a slow network does not block the stage forever. */
    const ready = (index) => Promise.race([
        scene(index).dish.decode().catch(() => {}),
        new Promise((resolve) => { setTimeout(resolve, 2500); }),
    ]);

    // -------------------------------------------------------------- text, thumbs and progress

    function markThumb(index) {
        thumbs.forEach((thumb, i) => thumb.setAttribute('aria-current', String(i === index)));
        $('#position').textContent = `${index + 1} / ${worlds.length}`;
    }

    function drawProgress(fraction) {
        $('#progress').style.transform = `scaleX(${(current + fraction) / worlds.length})`;
    }

    function showText(index) {
        document.body.dataset.world = worlds[index].key;
        onShow(worlds[index]);
    }

    // -------------------------------------------------------------- changing worlds

    /** The way a piece flies when the dish pushes it away from the middle of the stage. */
    function away(element, strength) {
        const box = stage.getBoundingClientRect();
        const x = element.offsetLeft - box.width / 2;
        const y = element.offsetTop - box.height * .5;
        return { x: x * strength, y: y * strength };
    }

    function changeTimeline(from, to, side) {
        const width = stage.clientWidth;
        const height = stage.clientHeight;
        const middle = { x: width / 2, y: height * .52 };
        const full = Math.hypot(width, height) * .72;
        const wipe = { radius: 0 };
        const copyParts = stage.querySelectorAll('[data-rise]');
        const visiblePieces = to.pieces.filter((element) => element.offsetParent !== null);

        const timeline = gsap.timeline({ paused: true });
        // the old world leaves: the dish comes towards you, knocks the ingredients away and is gone
        timeline
            .to(copyParts, { y: -18, autoAlpha: 0, duration: .22, stagger: .03, ease: 'power2.in' }, 0)
            .to(from.dish, { scale: 1.16, duration: .28, ease: 'power2.out' }, 0)
            .to(from.dish, { x: -side * width * .95, y: -height * .1, rotation: -side * 32, scale: .9, duration: .5, ease: 'power3.in' }, .24)
            .to(from.pieces, {
                x: (i, element) => away(element, 1.3).x, y: (i, element) => away(element, 1.3).y,
                rotation: (i) => (i % 2 ? 120 : -120), autoAlpha: 0, duration: .55, ease: 'power2.in',
            }, .12)
            .to(from.letters, { yPercent: -115, duration: .38, stagger: { each: .025, from: side > 0 ? 'start' : 'end' }, ease: 'power3.in' }, .1);
        // the new colour spreads from the middle, with a thin rim of the accent colour in front of it
        timeline.to(wipe, {
            radius: full * 1.12, duration: 1, ease: 'power2.inOut',
            onStart: () => { ring.hidden = false; },
            onUpdate: () => {
                const turn = wipe.radius / 160;
                to.backdrop.style.clipPath = blob(middle.x, middle.y, wipe.radius, turn);
                ring.style.clipPath = blob(middle.x, middle.y, wipe.radius * 1.07 + 10, turn + .35);
            },
        }, .36);
        timeline.call(() => showText(current), null, .74);
        // the new world arrives
        timeline
            .set(to.dish, { autoAlpha: 1 }, .7)
            .add(ENTRANCES[worlds[current].entrance](to.dish, side), .7)
            .fromTo(to.letters, { yPercent: 115 }, { yPercent: 0, duration: .6, stagger: { each: .035, from: side > 0 ? 'start' : 'end' }, ease: 'back.out(1.3)' }, .86)
            .fromTo(visiblePieces,
                { x: (i, element) => away(element, -.9).x, y: (i, element) => away(element, -.9).y, scale: .2, rotation: (i) => (i % 2 ? -160 : 160), autoAlpha: 0 },
                { x: 0, y: 0, scale: 1, rotation: 0, autoAlpha: 1, duration: .85, stagger: .022, ease: 'back.out(1.5)' }, 1.02)
            .fromTo(copyParts, { y: 26, autoAlpha: 0 }, { y: 0, autoAlpha: 1, duration: .5, stagger: .07, ease: 'power3.out', immediateRender: false }, 1.06);
        return timeline;
    }

    async function change(index, side) {
        const from = scene(current);
        const to = scene(index);
        running = { timeScale() {} };          // taken, while the photo loads
        stopCountdown();
        markThumb(index);
        await ready(index);

        current = index;
        drawProgress(0);
        if (!animated()) {
            from.setVisible(false);
            to.setVisible(true);
            showText(index);
            settle(to);
            return;
        }
        ring.dataset.world = worlds[index].key;
        layers.backdrops.append(ring, to.backdrop);   // the new backdrop lies on top of the old one
        to.backdrop.style.clipPath = 'circle(0)';
        gsap.set([to.dish, ...to.pieces, ...to.letters], { clearProps: 'transform,opacity,visibility' });
        gsap.set([to.dish, ...to.pieces], { autoAlpha: 0 });
        gsap.set(to.letters, { yPercent: 115 });
        to.setVisible(true);
        running = changeTimeline(from, to, side);
        running.eventCallback('onComplete', () => {
            from.setVisible(false);
            settle(to);
        });
        running.timeScale(waiting === null ? 1 : FAST_FORWARD).play();
    }

    function settle(shown) {
        shown.backdrop.style.clipPath = '';
        ring.hidden = true;
        running = null;
        const next = waiting;
        waiting = null;
        if (next !== null && next.index !== current) {
            change(next.index, next.side);
        } else {
            startCountdown();
        }
    }

    function go(index, side = index > current ? 1 : -1) {
        heading = index;
        if (running) {
            waiting = { index, side };
            markThumb(index);
            running.timeScale(FAST_FORWARD);
        } else if (index !== current) {
            change(index, side);
        }
    }

    const wrap = (index) => (index + worlds.length) % worlds.length;
    /** Counted from where the stage is already heading, so three quick clicks move three dishes. */
    const step = (side) => go(wrap(heading + side), side);

    // -------------------------------------------------------------- autoplay

    function startCountdown() {
        stopCountdown();
        if (!wantsAutoplay || !animated()) {
            drawProgress(1);
            return;
        }
        const bar = { fraction: 0 };
        countdown = gsap.to(bar, {
            fraction: 1, duration: SECONDS_PER_WORLD, ease: 'none',
            onUpdate: () => drawProgress(bar.fraction), onComplete: () => step(1),
        });
        if (stage.classList.contains('away')) {
            countdown.pause();
        }
    }

    function stopCountdown() {
        if (countdown) {
            countdown.kill();
            countdown = null;
        }
    }

    function setAutoplay(on) {
        wantsAutoplay = on;
        playButton.setAttribute('aria-pressed', String(on));
        playButton.setAttribute('aria-label', on ? 'Stop changing dishes automatically' : 'Change dishes automatically');
        // while dishes change by themselves a screen reader should not be interrupted by every one of them
        copy.setAttribute('aria-live', on ? 'off' : 'polite');
        if (!on) {
            stopCountdown();
            drawProgress(1);
        } else if (!running) {
            startCountdown();
        }
    }

    /** Whoever touches the stage is in charge from then on. */
    const byHand = (action) => () => {
        setAutoplay(false);
        action();
    };

    // -------------------------------------------------------------- mouse, touch and keyboard

    function listen() {
        $('#previous').addEventListener('click', byHand(() => step(-1)));
        $('#next').addEventListener('click', byHand(() => step(1)));
        thumbs.forEach((thumb, index) => thumb.addEventListener('click', byHand(() => go(index))));
        $('#buy').addEventListener('click', () => setAutoplay(false));
        playButton.addEventListener('click', () => setAutoplay(!wantsAutoplay));
        playButton.hidden = !animated();

        document.addEventListener('keydown', (event) => {
            const side = { ArrowLeft: -1, ArrowRight: 1 }[event.key];
            const busyElsewhere = event.target.closest('input, textarea, select, dialog') || document.querySelector('dialog[open]');
            if (side && !busyElsewhere && !event.altKey && !event.ctrlKey && !event.metaKey && !stage.classList.contains('away')) {
                event.preventDefault();
                byHand(() => step(side))();
            }
        });
        // tabbing through the controls must not have the dish change under one's fingers
        stage.addEventListener('focusin', (event) => {
            if (wantsAutoplay && event.target.matches(':focus-visible')) {
                setAutoplay(false);
            }
        });

        let start = null;
        stage.addEventListener('pointerdown', (event) => {
            start = event.pointerType === 'mouse' || event.target.closest('a, button') ? null : { x: event.clientX, y: event.clientY };
        });
        stage.addEventListener('pointerup', (event) => {
            if (!start) {
                return;
            }
            const x = event.clientX - start.x;
            const y = event.clientY - start.y;
            start = null;
            if (Math.abs(x) > SWIPE_PIXELS && Math.abs(x) > Math.abs(y)) {
                byHand(() => step(x < 0 ? 1 : -1))();
            }
        });
        stage.addEventListener('pointercancel', () => { start = null; });

        // off screen: stop the clock and the floating
        new IntersectionObserver(([entry]) => {
            const isAway = entry.intersectionRatio < .35;
            stage.classList.toggle('away', isAway);
            if (countdown) {
                countdown.paused(isAway);
            }
        }, { threshold: [0, .35, .7] }).observe(stage);

        calm.addEventListener('change', () => {
            playButton.hidden = !animated();
            setAutoplay(false);
        });
    }

    function followMouse() {
        if (!animated() || !window.matchMedia('(hover: hover) and (pointer: fine)').matches) {
            return;
        }
        const followers = Object.entries(PARALLAX).map(([name, distance]) => ({
            distance,
            x: gsap.quickTo(layers[name], 'x', { duration: .9, ease: 'power3' }),
            y: gsap.quickTo(layers[name], 'y', { duration: .9, ease: 'power3' }),
        }));
        const move = (x, y) => followers.forEach((follower) => {
            follower.x(x * follower.distance);
            follower.y(y * follower.distance * .6);
        });
        stage.addEventListener('pointermove', (event) => {
            if (animated()) {
                move((event.clientX / innerWidth - .5) * 2, (event.clientY / innerHeight - .5) * 2);
            }
        });
        stage.addEventListener('pointerleave', () => move(0, 0));
    }

    // -------------------------------------------------------------- start

    /** The first dish is on screen before this script runs, so it only takes a breath while the ingredients burst out from behind it. */
    function openingTimeline(shown) {
        return gsap.timeline()
            .from(shown.dish, { scale: .9, rotation: -10, duration: 1.1, ease: 'back.out(1.6)' }, 0)
            .from(shown.pieces.filter((element) => element.offsetParent !== null), {
                x: (i, element) => away(element, -.95).x, y: (i, element) => away(element, -.95).y,
                scale: .2, autoAlpha: 0, rotation: (i) => (i % 2 ? -160 : 160), duration: 1, stagger: .03, ease: 'back.out(1.4)',
            }, .1);
    }

    for (const element of stage.querySelectorAll('.backdrop, .word, .stage-dish')) {
        element.hidden = element.dataset.world !== worlds[first].key;
    }
    const opening = scene(first);
    opening.setVisible(true);
    markThumb(first);
    showText(first);
    listen();
    followMouse();
    setAutoplay(wantsAutoplay);
    if (animated()) {
        running = openingTimeline(opening);
        running.eventCallback('onComplete', () => settle(opening));
    }
    // the other photos are fetched once the page itself is finished
    const prepareOthers = () => worlds.forEach((world, index) => scene(index));
    window.addEventListener('load', () => setTimeout(prepareOthers, 600), { once: true });

    return { go: (key) => byHand(() => go(worlds.findIndex((world) => world.key === key)))() };
}

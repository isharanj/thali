// Delivery partner page: go on/off duty, share a location, and work through assigned deliveries
// (accept -> picked up -> delivered). While an order is picked up, the customer can follow the partner's location. Assignments refresh every few seconds so new offers appear on their own.

import { get, post, put, session } from '/js/api.js';
import { LocationSharing } from '/js/location-sharing.js';
import { $, badge, dateTime, emptyState, errorText, failure, h, renderHeader, requireLogin, show, toast, withBusy } from '/js/ui.js';

renderHeader('delivery');

const app = $('#app');
const REFRESH_MS = 10000;
const sharing = new LocationSharing();
let profile = null;
let simulated = false;   // true for the public demo rider, see checkDemoRider()

const NEXT_STEP = {
    ASSIGNED: ['Accept delivery', 'accept'],
    ACCEPTED: ['Picked up from restaurant', 'pick-up'],
    PICKED_UP: ['Mark delivered', 'deliver'],
};

async function advance(assignment, step, button) {
    await withBusy(button, async () => {
        try {
            await post(`/api/delivery/orders/${assignment.orderId}/${step}`);
        } catch (error) {
            failure(error);
        }
        await loadAssignments();
    });
}

function assignmentCard(assignment) {
    const next = NEXT_STEP[assignment.status];
    const button = next ? h('button', { class: 'btn', type: 'button' }, next[0]) : null;
    if (button) {
        button.addEventListener('click', () => advance(assignment, next[1], button));
    }
    return h('div', { class: 'card stack' },
        h('div', { class: 'row between' }, h('strong', {}, `Order #${assignment.orderId}`), badge('delivery', assignment.status)),
        h('div', {}, h('strong', {}, 'Pick up: '), assignment.restaurantName),
        h('div', {}, h('strong', {}, 'Deliver to: '), assignment.deliveryAddress),
        h('div', { class: 'muted small' }, [
            `Offered ${dateTime(assignment.assignedAt)}`,
            assignment.pickedUpAt ? `picked up ${dateTime(assignment.pickedUpAt)}` : null,
            assignment.deliveredAt ? `delivered ${dateTime(assignment.deliveredAt)}` : null,
        ].filter(Boolean).join(' · ')),
        simulated && assignment.status === 'PICKED_UP'
            ? h('div', { class: 'notice' }, 'Demo: a simulated ride brings this order to the customer in about 90 seconds. Watch it on the customer\'s order page, then mark it delivered.')
            : null,
        button);
}

async function loadAssignments() {
    const box = $('#assignments');
    if (!box) {
        return;
    }
    try {
        const all = await get('/api/delivery/assignments');
        const active = all.filter((a) => a.status === 'ASSIGNED' || a.status === 'ACCEPTED' || a.status === 'PICKED_UP');
        const done = all.filter((a) => !active.includes(a));
        if (!simulated) {
            sharing.update(active.filter((a) => a.status === 'PICKED_UP').map((a) => a.orderId));
        }
        show(box,
            h('h2', {}, 'Active deliveries'),
            active.length ? active.map(assignmentCard) : emptyState(profile && profile.available
                ? 'Nothing right now. New offers appear here automatically.'
                : 'Nothing right now. Switch to "On duty" to receive offers.'),
            done.length ? [h('h2', {}, 'Finished'), done.slice(0, 10).map(assignmentCard)] : null);
    } catch (error) {
        show(box, h('div', { class: 'notice error' }, errorText(error)));
    }
}

function profileCard() {
    const form = h('form', { class: 'card stack', onsubmit: saveProfile },
        h('div', { class: 'row between' }, h('h2', {}, 'Your status'),
            profile.available ? h('span', { class: 'badge ok' }, 'On duty') : h('span', { class: 'badge neutral' }, 'Off duty')),
        h('label', { class: 'check' }, h('input', { type: 'checkbox', name: 'available', checked: profile.available }), ' I am on duty and can take deliveries'),
        h('div', { class: 'fields cols-2' },
            h('div', { class: 'field' }, h('label', { for: 'lat' }, 'Latitude'),
                h('input', { id: 'lat', name: 'latitude', type: 'number', step: 'any', min: -90, max: 90, value: profile.latitude ?? '' })),
            h('div', { class: 'field' }, h('label', { for: 'lon' }, 'Longitude'),
                h('input', { id: 'lon', name: 'longitude', type: 'number', step: 'any', min: -180, max: 180, value: profile.longitude ?? '' }))),
        h('div', { class: 'row' },
            h('button', { class: 'btn secondary', type: 'button', onclick: useMyLocation }, 'Use my current location'),
            h('button', { class: 'btn', type: 'submit' }, 'Save')),
        profile.locationUpdatedAt ? h('div', { class: 'muted small' }, `Location last updated ${dateTime(profile.locationUpdatedAt)}`) : null);
    return form;
}

function useMyLocation(event) {
    const form = event.currentTarget.closest('form');
    if (!navigator.geolocation) {
        toast('Your browser cannot share its location. Type the coordinates instead.', 'error');
        return;
    }
    navigator.geolocation.getCurrentPosition((position) => {
        form.elements.latitude.value = position.coords.latitude.toFixed(6);
        form.elements.longitude.value = position.coords.longitude.toFixed(6);
    }, () => toast('Could not read your location. Allow location access or type the coordinates.', 'error'));
}

async function saveProfile(event) {
    event.preventDefault();
    const form = event.currentTarget;
    const number = (value) => (value.trim() === '' ? null : Number(value));
    await withBusy($('button[type="submit"]', form), async () => {
        try {
            profile = await put('/api/delivery/profile', {
                latitude: number(form.elements.latitude.value),
                longitude: number(form.elements.longitude.value),
                available: form.elements.available.checked,
            });
            toast('Saved', 'ok');
            show($('#profile'), profileCard());
            await loadAssignments();
        } catch (error) {
            failure(error);
        }
    });
}

/**
 * Anyone can log in as the demo rider, so that account must never send a visitor's real location. The server moves it instead
 * (DemoRiderSimulator). If we cannot find out, nothing is shared.
 */
async function checkDemoRider() {
    try {
        const accounts = await get('/api/auth/demo-accounts', { auth: false });
        simulated = accounts.some((account) => account.email === session.user.email);
    } catch {
        simulated = true;
    }
}

async function start() {
    show(app, h('h1', {}, 'Deliveries'), h('div', { id: 'profile' }), sharing.element, h('div', { id: 'assignments', class: 'stack' }, emptyState('Loading…')));
    try {
        profile = await get('/api/delivery/profile');
        show($('#profile'), profileCard());
    } catch (error) {
        show($('#profile'), h('div', { class: 'notice error' }, errorText(error)));
    }
    await checkDemoRider();
    await loadAssignments();
    setInterval(loadAssignments, REFRESH_MS);
}

if (requireLogin('DELIVERY_PARTNER')) {
    start();
}

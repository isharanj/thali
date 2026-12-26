// Sends the rider's GPS position to the server while they carry an order, so the customer can follow it on a map.
// It runs only between "Picked up" and "Mark delivered". The browser asks the rider for permission the first time.

import { put } from '/js/api.js';
import { h } from '/js/ui.js';

const SEND_MS = 5000;
const NO_PERMISSION = 1;   // GeolocationPositionError.PERMISSION_DENIED

export class LocationSharing {
    constructor() {
        this.element = h('div', { class: 'notice hidden', role: 'status' });
        this.orderIds = [];
        this.watch = null;
        this.timer = null;
        this.latest = null;   // the newest position that was not sent yet
    }

    /** Call with the orders the rider is carrying right now; an empty list stops the sharing. */
    update(orderIds) {
        this.orderIds = orderIds;
        if (orderIds.length === 0) {
            this.stop();
        } else if (this.watch === null) {
            this.start();
        }
    }

    say(text) {
        if (this.element.textContent !== text) {   // screen readers would read the same line again
            this.element.textContent = text;
        }
        this.element.classList.toggle('hidden', !text);
    }

    start() {
        if (!navigator.geolocation) {
            this.say('This browser cannot share your location, so the customer sees no map position.');
            return;
        }
        this.say('Finding your location, so the customer can follow the delivery…');
        this.watch = navigator.geolocation.watchPosition(({ coords }) => {
            this.latest = { latitude: Number(coords.latitude.toFixed(6)), longitude: Number(coords.longitude.toFixed(6)) };
        }, (error) => {
            this.say(error.code === NO_PERMISSION
                ? 'Location is blocked, so the customer cannot follow you. Allow it for this site and reload the page.'
                : 'No location signal at the moment. Trying again…');
        }, { enableHighAccuracy: true, maximumAge: SEND_MS });
        this.timer = setInterval(() => this.send(), SEND_MS);
    }

    async send() {
        const position = this.latest;
        if (!position) {
            return;   // not moved since the last time
        }
        this.latest = null;
        const answers = await Promise.allSettled(this.orderIds.map((id) => put(`/api/delivery/orders/${id}/position`, position)));
        if (this.watch === null) {
            return;   // delivered while we were sending
        }
        if (answers.some((answer) => answer.status === 'fulfilled')) {
            this.say('Sharing your location with the customer until you mark the order delivered.');
        } else {
            this.latest = this.latest || position;   // try again at the next turn
            this.say('Could not send your location. Trying again…');
        }
    }

    stop() {
        if (this.watch !== null) {
            navigator.geolocation.clearWatch(this.watch);
        }
        clearInterval(this.timer);
        this.watch = null;
        this.latest = null;
        this.say('');
    }
}

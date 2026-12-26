// The live map on the order page: the restaurant, the customer's address and the rider moving between them.
//
// Leaflet (js/vendor/leaflet, loaded by order.html as the global `L`) draws the map. The pictures it is made of ("tiles")
// come from OpenStreetMap's servers, which is why its name must stay visible in the corner of the map.
// Names are given to Leaflet as elements, never as strings: Leaflet would treat a string as HTML (see the safety rule in ui.js).

import { h, icon } from '/js/ui.js';

const L = window.L;
const TILES = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const CREDIT = '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';
const GLIDE_MS = 1800;   // a little less than the time between two positions, so the rider glides instead of jumping

// Each label sits on its own side of its pin, so they stay readable when the pins are close together.
const LABEL = {
    restaurant: { direction: 'bottom', offset: [0, 20] },
    home: { direction: 'top', offset: [0, -20] },
    rider: { direction: 'right', offset: [20, 0] },
};

const toLatLng = (point) => [Number(point.latitude), Number(point.longitude)];

function distanceText(metres) {
    return metres < 1000 ? `${Math.round(metres / 10) * 10} m` : `${(metres / 1000).toFixed(1)} km`;
}

export class TrackingMap {
    /** @param names { restaurant, rider }: what to write next to the pins */
    constructor(names) {
        this.names = names;
        this.canvas = h('div', { class: 'track-map', role: 'region', 'aria-label': 'Map of your delivery' });
        this.caption = h('p', { class: 'track-caption' }, 'Loading the map…');
        this.element = h('section', { class: 'card stack' }, h('h2', {}, 'Where is my order?'), this.canvas, this.caption);
        this.map = null;
        this.riderPin = null;
        this.destination = null;
        this.frame = null;
        this.movedByHand = false;
    }

    /** Draws the map. `element` must be on the page already, because Leaflet measures it. */
    draw({ restaurant, destination, rider }) {
        this.map = L.map(this.canvas, { scrollWheelZoom: false });   // the wheel keeps scrolling the page; + and - zoom
        L.tileLayer(TILES, { maxZoom: 19, attribution: CREDIT }).addTo(this.map);
        this.map.on('dragstart', () => { this.movedByHand = true; });

        const places = [restaurant, destination, rider].filter(Boolean).map(toLatLng);
        if (places.length === 0) {
            this.map.setView([20.6, 79], 4);   // nothing known yet: all of India, until the rider's first position
        } else {
            this.map.fitBounds(places, { padding: [45, 45], maxZoom: 16 });
        }
        if (restaurant) {
            this.pin(toLatLng(restaurant), 'bag', 'restaurant', this.names.restaurant);
        }
        if (destination) {
            this.destination = toLatLng(destination);
            this.pin(this.destination, 'home', 'home', 'You');
        }
        if (rider) {
            this.moveRider(rider);
        } else {
            this.caption.textContent = `Waiting for ${this.names.rider}'s location…`;
        }
    }

    pin(latLng, iconName, kind, name) {
        return L.marker(latLng, {
            icon: L.divIcon({ className: `track-pin ${kind}`, html: icon(iconName), iconSize: [38, 38] }),
            interactive: false, keyboard: false, zIndexOffset: kind === 'rider' ? 1000 : 0,
        }).bindTooltip(h('span', {}, name), { permanent: true, ...LABEL[kind] }).addTo(this.map);
    }

    /** @param position { latitude, longitude, at } from the REST answer or a live message */
    moveRider(position) {
        if (!this.map) {
            return;
        }
        const target = L.latLng(toLatLng(position));
        if (this.riderPin) {
            this.glideTo(target);
        } else {
            this.riderPin = this.pin(target, 'scooter', 'rider', this.names.rider);
        }
        if (!this.movedByHand && !this.map.getBounds().contains(target)) {
            this.map.fitBounds([target, this.destination || target], { padding: [45, 45], maxZoom: 16 });
        }
        this.describe(target, position.at);
    }

    glideTo(target) {
        cancelAnimationFrame(this.frame);
        const from = this.riderPin.getLatLng();
        const start = performance.now();
        const duration = matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : GLIDE_MS;
        const step = (now) => {
            const part = duration === 0 ? 1 : Math.min(1, Math.max(0, now - start) / duration);
            this.riderPin.setLatLng([from.lat + (target.lat - from.lat) * part, from.lng + (target.lng - from.lng) * part]);
            if (part < 1) {
                this.frame = requestAnimationFrame(step);
            }
        };
        this.frame = requestAnimationFrame(step);
    }

    /** The same news in words, for people who cannot see the map. The time shows when a rider's phone has gone quiet. */
    describe(target, at) {
        const time = new Date(at).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' });
        const metres = this.destination ? this.map.distance(target, this.destination) : null;
        const where = metres === null ? `${this.names.rider} is on the way. Your address has no map position, so it is not shown.`
            : metres < 50 ? `${this.names.rider} is at your door.`
                : `${this.names.rider} is about ${distanceText(metres)} away.`;
        this.caption.textContent = `${where} Last seen ${time}.`;
    }
}

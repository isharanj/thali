// The customer's city: remembered while the tab is open, and found from their position when they allow it.

import { get } from '/js/api.js';

const KEY = 'thali.city';

/** null = never asked or typed, '' = they want to see every city, otherwise the city's name. */
export const myCity = {
    get: () => sessionStorage.getItem(KEY),
    set: (city) => sessionStorage.setItem(KEY, city),
};

const currentPosition = () => new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
        reject(new Error('This browser cannot share a location'));
        return;
    }
    // a position of a few minutes ago is fine for finding a city, and saves switching the GPS on
    navigator.geolocation.getCurrentPosition(resolve, reject, { timeout: 10000, maximumAge: 600000 });
});

/**
 * Asks the browser for the position (it asks the customer) and our server for the closest delivery city: { city, distanceKm, nearby }.
 * Two decimals are about 1 km: enough for a city, and it does not tell the server where somebody lives.
 */
export async function findNearestCity() {
    const { coords } = await currentPosition();
    return get(`/api/restaurants/nearest-city?latitude=${coords.latitude.toFixed(2)}&longitude=${coords.longitude.toFixed(2)}`, { auth: false });
}

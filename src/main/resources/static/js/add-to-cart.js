// Putting a dish in the cart, shared by the restaurant page and the tour page.

import { get, post } from '/js/api.js';
import { ask } from '/js/ui.js';

/** Only a logged-in customer has a cart. After logging in, people come back to `next`. */
export function goToLogin(next = location.pathname + location.search) {
    location.href = `/auth.html?next=${encodeURIComponent(next)}`;
}

/**
 * Adds a dish and returns the new cart, or null when the customer decides to keep the cart they had.
 * A cart holds one restaurant's food. If it has another's, the server answers CART_RESTAURANT_CONFLICT; we ask, then retry.
 */
export async function addToCart(menuItemId, quantity = 1) {
    try {
        return await post('/api/cart/items', { menuItemId, quantity });
    } catch (error) {
        if (error.code !== 'CART_RESTAURANT_CONFLICT') {
            throw error;
        }
        const { restaurantName } = await get('/api/cart');
        const answer = await ask({
            title: 'Start a new cart?',
            message: `Your cart has food from ${restaurantName || 'another restaurant'}. Adding this will empty it.`,
            yes: 'Start new cart', no: 'Keep my cart',
        });
        return answer ? post('/api/cart/items', { menuItemId, quantity, replaceCart: true }) : null;
    }
}

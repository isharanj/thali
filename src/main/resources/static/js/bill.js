// The itemized bill, drawn the same way in the cart and on the order page.

import { h, money } from '/js/ui.js';

function line(label, amount, extraClass = '') {
    return h('div', { class: `line ${extraClass}`.trim() }, h('span', {}, label), h('span', {}, amount));
}

/** @param breakdown the `breakdown` object the server sends with a cart quote or an order */
export function billLines(breakdown) {
    const gstPercent = Math.round(Number(breakdown.gstRate) * 10000) / 100;
    const coupon = breakdown.couponCode ? ` (${breakdown.couponCode})` : '';
    return h('div', { class: 'bill' },
        line('Items', money(breakdown.subtotal)),
        Number(breakdown.discount) > 0 ? line(`Discount${coupon}`, `− ${money(breakdown.discount)}`, 'discount') : null,
        line('Delivery fee', money(breakdown.deliveryFee)),
        Number(breakdown.deliveryDiscount) > 0 ? line(`Delivery fee waived${coupon}`, `− ${money(breakdown.deliveryDiscount)}`, 'discount') : null,
        line(`GST (${gstPercent}%)`, money(breakdown.gstAmount)),
        line('Total', money(breakdown.total), 'total'));
}

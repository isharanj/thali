// Paying for an online order with Razorpay Checkout (test mode).
//
// The money never passes through our server. The flow:
//   1. checkout already created a Razorpay order on the server; the order response says which one (razorpayOrderId)
//      and our PUBLIC key id. The secret key never leaves the server.
//   2. Razorpay Checkout opens here in the browser; the customer pays inside Razorpay's own window.
//   3. Razorpay hands back three values; we send them to OUR server, which checks the signature before marking the order paid.

import { post, session } from '/js/api.js';

let scriptLoading = null;

function loadRazorpayScript() {
    if (window.Razorpay) {
        return Promise.resolve();
    }
    if (!scriptLoading) {
        scriptLoading = new Promise((resolve, reject) => {
            const script = document.createElement('script');
            script.src = 'https://checkout.razorpay.com/v1/checkout.js';
            script.onload = resolve;
            script.onerror = () => {
                scriptLoading = null;
                reject(new Error('Could not load Razorpay. Check your internet connection and try again.'));
            };
            document.head.append(script);
        });
    }
    return scriptLoading;
}

/** True while the customer still has to pay this order online. */
export function needsOnlinePayment(order) {
    const payment = order.payment;
    return Boolean(payment && payment.razorpayOrderId && order.status !== 'CANCELLED'
        && (payment.status === 'PENDING' || payment.status === 'FAILED'));
}

/**
 * Opens Razorpay Checkout for the order. Resolves true when the payment was made and verified by our server,
 * false if the customer closed the window. Rejects if loading Razorpay or the server's verification fails.
 */
export async function payOnline(order) {
    const payment = order.payment;
    await loadRazorpayScript();
    const user = session.user;

    return new Promise((resolve, reject) => {
        const checkout = new window.Razorpay({
            key: payment.razorpayKeyId,
            amount: Math.round(Number(payment.amount) * 100),   // Razorpay counts in paise
            currency: payment.currency,
            order_id: payment.razorpayOrderId,
            name: 'Thali',
            description: `Order #${order.id}`,
            prefill: { name: user ? user.fullName : '', email: user ? user.email : '' },
            theme: { color: '#c2410c' },
            handler: async (response) => {
                try {
                    await post(`/api/orders/${order.id}/payment/verify`, {
                        razorpayOrderId: response.razorpay_order_id,
                        razorpayPaymentId: response.razorpay_payment_id,
                        razorpaySignature: response.razorpay_signature,
                    });
                    resolve(true);
                } catch (error) {
                    reject(error);
                }
            },
            modal: { ondismiss: () => resolve(false) },
        });
        checkout.open();
    });
}

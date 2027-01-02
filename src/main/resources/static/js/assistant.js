// The "Ask Thali" button and its chat window, loaded by every customer page. The AI runs on the server; this file only sends the
// question with the last lines of the chat and shows the answer. The chat is kept in this tab (sessionStorage), not on the server.

import { get, post, session } from '/js/api.js';
import { errorText, h, icon, show } from '/js/ui.js';

const STORAGE_KEY = 'thali.chat';
const HISTORY_SENT = 10;           // the server accepts no more
const MAX_LINE_LENGTH = 5000;      // the same limit as in AssistantTurn
const GREETING = 'Hi! Tell me what you feel like eating, or ask about offers and your orders.';
const EXAMPLES = ['Something spicy and vegetarian under ₹250', 'Which coupons can I use?', 'Where is my order?'];

const user = session.user;

// ------------------------------------------------------------------ remembering the chat

/** Lines are { role: 'CUSTOMER' | 'ASSISTANT', text }. Another user's chat, left behind in this tab, is never shown. */
function loadLines() {
    try {
        const saved = JSON.parse(sessionStorage.getItem(STORAGE_KEY));
        if (user && saved.email === user.email) {
            return saved.lines;
        }
    } catch {
        // nothing saved yet, or not readable
    }
    sessionStorage.removeItem(STORAGE_KEY);
    return [];
}

let lines = loadLines();

function remember(...newLines) {
    lines.push(...newLines);
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify({ email: user.email, lines }));
}

// ------------------------------------------------------------------ the window

const log = h('div', { class: 'chat-log', role: 'log', 'aria-label': 'Chat', tabindex: 0 });
const input = h('input', { type: 'text', maxlength: 500, placeholder: 'Ask about food, offers, orders', 'aria-label': 'Your message', autocomplete: 'off', enterkeyhint: 'send' });
const sendButton = h('button', { class: 'btn', type: 'submit', 'aria-label': 'Send' }, icon('send'));
const newChatButton = h('button', { class: 'btn secondary small', type: 'button', onclick: startAgain }, 'New chat');
const openButton = h('button', { class: 'chat-open', type: 'button', 'aria-haspopup': 'dialog', onclick: open }, icon('chat'), h('span', {}, 'Ask Thali'));
const chat = h('section', { class: 'chat hidden', role: 'dialog', 'aria-labelledby': 'chat-title' },
    h('div', { class: 'chat-head' },
        h('h2', { id: 'chat-title' }, 'Ask Thali'),
        newChatButton,
        h('button', { class: 'close', type: 'button', 'aria-label': 'Close chat', onclick: close }, icon('close'))),
    log,
    user ? [
        h('form', { class: 'chat-form', onsubmit: (event) => { event.preventDefault(); send(input.value); } }, input, sendButton),
        h('p', { class: 'chat-note' }, 'Answers come from an AI and can be wrong. Google processes your messages, so leave out personal details.'),
    ] : null);

let waiting = false;

function bubble(kind, text, props = {}) {
    return h('p', { class: `chat-line ${kind}`, ...props }, text);
}

function addToLog(element) {
    log.append(element);
    log.scrollTop = log.scrollHeight;
    return element;
}

function draw() {
    newChatButton.classList.toggle('hidden', lines.length === 0);
    show(log, bubble('assistant', GREETING), lines.map((line) => bubble(line.role.toLowerCase(), line.text)));
    if (!user) {
        const next = encodeURIComponent(location.pathname + location.search);
        addToLog(h('a', { class: 'btn', href: `/auth.html?next=${next}` }, 'Log in to chat'));
    } else if (lines.length === 0) {
        addToLog(h('div', { class: 'chips' }, EXAMPLES.map((text) => h('button', { class: 'chip', type: 'button', onclick: () => send(text) }, text))));
    }
    log.scrollTop = log.scrollHeight;
}

function open() {
    openButton.classList.add('hidden');
    chat.classList.remove('hidden');
    draw();
    (user ? input : chat.querySelector('a, .close')).focus();
}

function close() {
    chat.classList.add('hidden');
    openButton.classList.remove('hidden');
    openButton.focus();
}

function startAgain() {
    lines = [];
    sessionStorage.removeItem(STORAGE_KEY);
    draw();
    input.focus();
}

function setWaiting(value) {
    waiting = value;
    sendButton.disabled = value;
    newChatButton.disabled = value;
}

/** A question is only remembered together with its answer. When it fails, it goes back into the input so it can be sent again. */
async function send(text) {
    const message = text.trim();
    if (!message || waiting) {
        return;
    }
    setWaiting(true);
    draw();   // removes the examples and an earlier error
    log.querySelector('.chips')?.remove();
    input.value = '';
    input.focus();
    addToLog(bubble('customer', message));
    const dots = addToLog(bubble('assistant waiting', 'Looking that up…'));
    try {
        const history = lines.slice(-HISTORY_SENT).map((line) => ({ ...line, text: line.text.slice(0, MAX_LINE_LENGTH) }));
        const { reply } = await post('/api/assistant/messages', { message, history });
        remember({ role: 'CUSTOMER', text: message }, { role: 'ASSISTANT', text: reply });
        newChatButton.classList.remove('hidden');
        dots.remove();
        addToLog(bubble('assistant', reply));
    } catch (error) {
        dots.remove();
        addToLog(bubble('error', errorText(error), { role: 'alert' }));
        input.value = input.value || message;
    } finally {
        setWaiting(false);
    }
}

chat.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
        close();
    }
});

// ------------------------------------------------------------------ start

/** The first screen of the landing page has its own buttons in that corner, so there the chat button waits until it is scrolled away. */
function keepOffTheStage() {
    const stage = document.querySelector('.tour .stage');
    if (stage) {
        new IntersectionObserver(([entry]) => openButton.classList.toggle('tucked', entry.isIntersecting), { rootMargin: '-25% 0px 0px' }).observe(stage);
    }
}

/** Only for shoppers, and only where the server has an AI key. Without an answer there is simply no button. */
async function start() {
    if (user && user.role !== 'CUSTOMER') {
        return;
    }
    try {
        if ((await get('/api/assistant/status', { auth: false })).available) {
            document.body.append(openButton, chat);
            keepOffTheStage();
        }
    } catch {
        // the page works without the assistant
    }
}

start();

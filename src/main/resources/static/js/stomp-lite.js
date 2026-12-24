// A tiny STOMP client over the browser's built-in WebSocket: just enough to connect, subscribe and receive.
//
// STOMP is a simple text protocol. A message ("frame") looks like this, ending with a NUL character:
//
//     SUBSCRIBE
//     id:sub-0
//     destination:/topic/orders/42
//
//     <body, empty here>
//
// Writing this ourselves (about 70 lines) avoids a library and keeps the project free of a build step.

const NUL = '\u0000';

function encode(command, headers = {}, body = '') {
    const headerLines = Object.entries(headers).map(([name, value]) => `${name}:${value}`);
    return [command, ...headerLines, '', body].join('\n') + NUL;
}

/** One WebSocket message can hold several frames, each ending with NUL. */
export function decode(data) {
    return String(data)
        .split(NUL)
        .map((raw) => raw.replace(/^\n+/, ''))
        .filter((raw) => raw.length > 0)
        .map((raw) => {
            const separator = raw.indexOf('\n\n');
            const head = separator === -1 ? raw : raw.slice(0, separator);
            const body = separator === -1 ? '' : raw.slice(separator + 2);
            const [command, ...headerLines] = head.split('\n');
            const headers = {};
            for (const line of headerLines) {
                const colon = line.indexOf(':');
                if (colon > 0 && !(line.slice(0, colon) in headers)) {   // the first occurrence of a header wins
                    headers[line.slice(0, colon)] = line.slice(colon + 1);
                }
            }
            return { command: command.trim(), headers, body };
        });
}

export class StompClient {
    constructor(url) {
        this.url = url;
        this.socket = null;
        this.connected = false;
        this.handlers = new Map();
        this.nextId = 0;
        this.onClose = () => {};
    }

    /** Opens the socket and logs in with the JWT. Resolves when the server answers CONNECTED, rejects if it refuses. */
    connect(token) {
        return new Promise((resolve, reject) => {
            const socket = new WebSocket(this.url);
            this.socket = socket;
            socket.onopen = () => socket.send(encode('CONNECT', {
                'accept-version': '1.2',
                'heart-beat': '0,0',
                Authorization: `Bearer ${token}`,
            }));
            socket.onmessage = (event) => {
                for (const frame of decode(event.data)) {
                    if (frame.command === 'CONNECTED') {
                        this.connected = true;
                        resolve();
                    } else if (frame.command === 'MESSAGE') {
                        const handler = this.handlers.get(frame.headers.subscription);
                        if (handler) {
                            handler(frame.body, frame.headers);
                        }
                    } else if (frame.command === 'ERROR') {
                        reject(new Error(frame.headers.message || 'The server refused the connection'));
                    }
                }
            };
            socket.onerror = () => reject(new Error('WebSocket error'));
            socket.onclose = () => {
                const wasConnected = this.connected;
                this.connected = false;
                if (!wasConnected) {
                    reject(new Error('WebSocket closed'));
                }
                this.onClose();
            };
        });
    }

    /** Calls handler(bodyText) for every message pushed to `destination`. */
    subscribe(destination, handler) {
        const id = `sub-${this.nextId++}`;
        this.handlers.set(id, handler);
        this.socket.send(encode('SUBSCRIBE', { id, destination }));
        return id;
    }

    disconnect() {
        if (this.socket && this.socket.readyState === WebSocket.OPEN) {
            this.socket.send(encode('DISCONNECT'));
        }
        if (this.socket) {
            this.socket.onclose = null;
            this.socket.close();
        }
        this.connected = false;
    }
}

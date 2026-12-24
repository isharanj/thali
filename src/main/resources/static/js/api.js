// Talking to the server: one place for the token, the headers and the error handling.

const TOKEN_KEY = 'thali.token';
const USER_KEY = 'thali.user';

/** The logged-in user, kept in the browser (localStorage) so it survives page loads. */
export const session = {
    get token() {
        return localStorage.getItem(TOKEN_KEY);
    },
    get user() {
        try {
            return JSON.parse(localStorage.getItem(USER_KEY));
        } catch {
            return null;
        }
    },
    save(auth) {
        localStorage.setItem(TOKEN_KEY, auth.token);
        localStorage.setItem(USER_KEY, JSON.stringify(auth.user));
    },
    clear() {
        localStorage.removeItem(TOKEN_KEY);
        localStorage.removeItem(USER_KEY);
    },
};

/** An error answer from the server, in the shape every endpoint uses: { status, message, details[], code }. */
export class ApiError extends Error {
    constructor(status, body) {
        super((body && body.message) || `Something went wrong (${status})`);
        this.status = status;
        this.code = body && body.code;
        this.details = (body && body.details) || [];
    }
}

/**
 * Calls the API. Sends the JWT when there is one, parses JSON, and throws an ApiError for any non-2xx answer.
 * A 401 while holding a token means the token expired: we forget it and send the user to log in again.
 */
export async function api(path, { method = 'GET', body, auth = true } = {}) {
    const headers = {};
    if (body !== undefined) {
        headers['Content-Type'] = 'application/json';
    }
    if (auth && session.token) {
        headers.Authorization = `Bearer ${session.token}`;
    }

    let response;
    try {
        response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    } catch {
        throw new ApiError(0, { message: 'Cannot reach the server. Check your connection and try again.' });
    }

    const text = await response.text();
    let data = null;
    if (text) {
        try {
            data = JSON.parse(text);
        } catch {
            data = null;
        }
    }

    if (!response.ok) {
        if (response.status === 401 && auth && session.token) {
            session.clear();
            const next = encodeURIComponent(location.pathname + location.search);
            location.href = `/auth.html?next=${next}&expired=1`;
        }
        throw new ApiError(response.status, data);
    }
    return data;
}

export const get = (path, options) => api(path, { ...options });
export const post = (path, body, options) => api(path, { ...options, method: 'POST', body: body === undefined ? {} : body });
export const put = (path, body, options) => api(path, { ...options, method: 'PUT', body });
export const patch = (path, body, options) => api(path, { ...options, method: 'PATCH', body });
export const del = (path, options) => api(path, { ...options, method: 'DELETE' });

// Shared helpers used by every page.

const GOAL_LABELS = {
    WEIGHT_LOSS: "Weight Loss",
    MAINTAIN: "Maintain Weight",
    LEAN_BULK: "Lean Bulk",
    BULK: "Bulk"
};

const DIET_LABELS = {
    VEGETARIAN: "Vegetarian",
    NON_VEGETARIAN: "Non-vegetarian",
    EGGETARIAN: "Eggetarian",
    VEGAN: "Vegan"
};

const UNIT_LABELS = {
    g: "grams",
    ml: "millilitres",
    cup: "cups",
    piece: "pieces",
    tbsp: "tablespoons",
    tsp: "teaspoons"
};

let csrfToken = null;

// Gets the CSRF token once per page. It must be sent with every POST, PUT and DELETE.
async function getCsrfToken() {
    if (!csrfToken) {
        const response = await fetch("/api/csrf", { credentials: "same-origin" });
        csrfToken = await response.json();
    }
    return csrfToken;
}

// Sends a request to the backend and returns the JSON answer.
// Throws an Error with a readable message when something goes wrong.
async function api(method, url, body, signal, isRetry) {
    const options = { method: method, headers: { "Accept": "application/json" }, credentials: "same-origin" };
    if (signal) options.signal = signal;
    if (method !== "GET") {
        const token = await getCsrfToken();
        options.headers[token.headerName] = token.token;
    }
    if (body !== undefined) {
        options.headers["Content-Type"] = "application/json";
        options.body = JSON.stringify(body);
    }

    let response;
    try {
        response = await fetch(url, options);
    } catch (e) {
        if (e.name === "AbortError") throw e;
        throw new Error("Cannot reach the server. Please check your connection.");
    }

    let data = null;
    try {
        data = await response.json();
    } catch (e) {
        // empty or non-JSON answer
    }

    // Old CSRF token (for example after logging in): get a new one and try once more
    if (response.status === 403 && method !== "GET" && !isRetry) {
        csrfToken = null;
        return api(method, url, body, signal, true);
    }
    if (response.status === 401 && url !== "/api/login") {
        window.location.href = "login.html";
        throw new Error("Please log in.");
    }
    if (!response.ok) {
        const error = new Error(data && data.message ? data.message : "Something went wrong (error " + response.status + ").");
        error.status = response.status;
        throw error;
    }
    return data;
}

// Shows a message box. type = "error", "success" or "info". textContent keeps it safe from HTML injection.
function showMessage(elementId, text, type) {
    const box = document.getElementById(elementId);
    if (!box) return;
    if (!text) {
        box.className = "hidden";
        box.textContent = "";
        return;
    }
    box.className = "message " + (type || "info");
    box.textContent = text;
}

// Creates an element with text (never HTML).
function el(tag, text, className) {
    const element = document.createElement(tag);
    if (text !== undefined && text !== null) element.textContent = text;
    if (className) element.className = className;
    return element;
}

function round(value, digits) {
    const factor = Math.pow(10, digits || 0);
    return Math.round(value * factor) / factor;
}

// Random id for each "Add food" click, so a double click is not saved twice.
function newRequestId() {
    if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
    return Date.now().toString(36) + "-" + Math.random().toString(36).substring(2, 12);
}

// For pages that need login. Returns the login status, or sends the user to the login page.
async function requireLogin() {
    const status = await api("GET", "/api/auth/status");
    if (!status.loggedIn) {
        window.location.href = "login.html";
        throw new Error("Not logged in");
    }
    return status;
}

// Logout button in the navigation bar
document.addEventListener("DOMContentLoaded", function () {
    const logoutButton = document.getElementById("logoutButton");
    if (logoutButton) {
        logoutButton.addEventListener("click", async function () {
            try {
                await api("POST", "/api/logout");
            } finally {
                window.location.href = "login.html";
            }
        });
    }
});

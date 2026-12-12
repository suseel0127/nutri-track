// Registration and login pages

const EMAIL_PATTERN = /^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$/;

const registerForm = document.getElementById("registerForm");
if (registerForm) {
    registerForm.addEventListener("submit", async function (event) {
        event.preventDefault();
        const name = document.getElementById("name").value.trim();
        const email = document.getElementById("email").value.trim();
        const password = document.getElementById("password").value;
        const confirmPassword = document.getElementById("confirmPassword").value;

        // Quick checks in the browser. The server checks everything again.
        if (name === "") return showMessage("message", "Please enter your name.", "error");
        if (!EMAIL_PATTERN.test(email)) return showMessage("message", "Please enter a valid email address.", "error");
        if (password.length < 6) return showMessage("message", "Password must be at least 6 characters.", "error");
        if (password !== confirmPassword) return showMessage("message", "Password and confirm password do not match.", "error");

        const button = document.getElementById("registerButton");
        button.disabled = true;
        button.textContent = "Registering...";
        try {
            await api("POST", "/api/register", { name, email, password, confirmPassword });
            showMessage("message", "Registration successful! Taking you to the login page...", "success");
            setTimeout(function () { window.location.href = "login.html"; }, 1200);
        } catch (e) {
            showMessage("message", e.message, "error");
            button.disabled = false;
            button.textContent = "Register";
        }
    });
}

const loginForm = document.getElementById("loginForm");
if (loginForm) {
    // Already logged in? Go straight to the right page.
    api("GET", "/api/auth/status").then(function (status) {
        if (status.loggedIn) window.location.href = status.profileCompleted ? "dashboard.html" : "profile.html";
    }).catch(function () { /* ignore */ });

    loginForm.addEventListener("submit", async function (event) {
        event.preventDefault();
        const email = document.getElementById("email").value.trim();
        const password = document.getElementById("password").value;
        if (!EMAIL_PATTERN.test(email)) return showMessage("message", "Please enter a valid email address.", "error");
        if (password === "") return showMessage("message", "Please enter your password.", "error");

        const button = document.getElementById("loginButton");
        button.disabled = true;
        button.textContent = "Logging in...";
        try {
            const result = await api("POST", "/api/login", { email, password });
            // New users must fill in their profile first
            window.location.href = result.profileCompleted ? "dashboard.html" : "profile.html";
        } catch (e) {
            showMessage("message", e.message, "error");
            button.disabled = false;
            button.textContent = "Login";
        }
    });
}

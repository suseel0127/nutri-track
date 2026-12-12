// Dashboard page: everything comes from ONE request to /api/dashboard.

async function loadDashboard() {
    try {
        const data = await api("GET", "/api/dashboard");
        renderDashboard(data);
        document.getElementById("dashboard").classList.remove("hidden");
    } catch (e) {
        if (e.message === "PROFILE_INCOMPLETE") {
            window.location.href = "profile.html";
            return;
        }
        showMessage("message", e.message, "error");
    } finally {
        document.getElementById("loading").classList.add("hidden");
    }
}

function renderDashboard(d) {
    document.getElementById("userName").textContent = d.name;
    document.getElementById("today").textContent = d.date;
    document.getElementById("bmi").textContent = round(d.bmi, 2);
    document.getElementById("bmiCategory").textContent = d.bmiCategory;
    document.getElementById("goal").textContent = GOAL_LABELS[d.fitnessGoal];
    document.getElementById("diet").textContent = DIET_LABELS[d.dietaryPreference];
    showMessage("calorieWarning", d.calorieWarning, "info");

    // Calories
    const cal = d.calories;
    document.getElementById("calTarget").textContent = Math.round(cal.target) + " kcal";
    document.getElementById("calConsumed").textContent = Math.round(cal.consumed) + " kcal";
    document.getElementById("calRemaining").textContent = Math.round(cal.remaining) + " kcal";
    setBar(document.getElementById("calBar"), cal.percent);
    document.getElementById("calPercent").textContent = cal.percent + "% of daily target"
        + (cal.consumed > cal.target ? " (target exceeded by " + Math.round(cal.consumed - cal.target) + " kcal)" : "");

    // Protein, fat, carbohydrates
    const macroCards = document.getElementById("macroCards");
    macroCards.replaceChildren();
    [["Protein", d.protein], ["Fat", d.fat], ["Carbohydrates", d.carbohydrates]].forEach(function (item) {
        const n = item[1];
        const card = el("div", null, "card");
        card.appendChild(el("div", item[0], "label"));
        card.appendChild(el("div", Math.round(n.consumed) + " / " + Math.round(n.target) + " g", "value"));
        const progress = el("div", null, "progress");
        const bar = el("div", null, "bar");
        progress.appendChild(bar);
        setBar(bar, n.percent);
        card.appendChild(progress);
        card.appendChild(el("div", "Remaining: " + Math.round(n.remaining) + " g (" + n.percent + "%)", "small"));
        macroCards.appendChild(card);
    });

    // Analysis messages
    const messageList = document.getElementById("messages");
    messageList.replaceChildren();
    d.messages.forEach(function (text) { messageList.appendChild(el("li", text)); });

    renderLog(d.todayLog);
    renderRecommendations(d.recommendations);
}

// The bar never goes wider than 100%, but the text shows the real value
function setBar(bar, percent) {
    bar.style.width = Math.min(percent, 100) + "%";
    bar.className = percent > 100 ? "bar over" : "bar";
}

// ---------------- today's food log ----------------

function renderLog(entries) {
    const body = document.getElementById("logBody");
    body.replaceChildren();
    document.getElementById("emptyLog").classList.toggle("hidden", entries.length > 0);
    document.getElementById("logTable").classList.toggle("hidden", entries.length === 0);

    entries.forEach(function (entry) {
        const row = document.createElement("tr");
        row.appendChild(el("td", entry.foodName));
        row.appendChild(el("td", quantityText(entry)));
        row.appendChild(el("td", Math.round(entry.calories) + " kcal"));
        row.appendChild(el("td", round(entry.protein, 1) + " g"));
        row.appendChild(el("td", round(entry.fat, 1) + " g"));
        row.appendChild(el("td", round(entry.carbohydrates, 1) + " g"));

        const actions = document.createElement("td");
        const editButton = el("button", "Edit", "btn btn-light btn-small");
        editButton.addEventListener("click", function () { showEditRow(row, entry); });
        const deleteButton = el("button", "Delete", "btn btn-danger btn-small");
        deleteButton.style.marginLeft = "5px";
        deleteButton.addEventListener("click", function () { deleteEntry(entry, deleteButton); });
        actions.appendChild(editButton);
        actions.appendChild(deleteButton);
        row.appendChild(actions);
        body.appendChild(row);
    });
}

function quantityText(entry) {
    if (entry.measurementUnit === "g") return round(entry.quantity, 1) + " g";
    return round(entry.quantity, 2) + " " + (UNIT_LABELS[entry.measurementUnit] || entry.measurementUnit)
        + " (" + Math.round(entry.quantityGrams) + " g)";
}

async function showEditRow(row, entry) {
    const cell = row.children[1];
    const actions = row.children[6];
    const quantityInput = el("input");
    quantityInput.type = "number";
    quantityInput.min = "0.1";
    quantityInput.step = "any";
    quantityInput.value = entry.quantity;
    const unitSelect = document.createElement("select");
    unitSelect.appendChild(new Option("grams", "g"));

    // Units available for this food
    if (entry.foodId) {
        try {
            const food = await api("GET", "/api/foods/" + entry.foodId);
            food.servings.forEach(function (s) {
                unitSelect.appendChild(new Option(UNIT_LABELS[s.unitName] || s.unitName, s.unitName));
            });
        } catch (e) { /* grams still work */ }
    }
    unitSelect.value = entry.measurementUnit;

    cell.replaceChildren(quantityInput, unitSelect);
    const saveButton = el("button", "Save", "btn btn-small");
    const cancelButton = el("button", "Cancel", "btn btn-light btn-small");
    cancelButton.style.marginLeft = "5px";
    actions.replaceChildren(saveButton, cancelButton);

    cancelButton.addEventListener("click", loadDashboard);
    saveButton.addEventListener("click", async function () {
        const quantity = parseFloat(quantityInput.value);
        if (!(quantity > 0)) return showMessage("logMessage", "Please enter a quantity greater than 0.", "error");
        saveButton.disabled = true;
        try {
            await api("PUT", "/api/foodlogs/" + entry.id, { quantity: quantity, unit: unitSelect.value });
            showMessage("logMessage", "Entry updated.", "success");
            loadDashboard();
        } catch (e) {
            showMessage("logMessage", e.message, "error");
            saveButton.disabled = false;
        }
    });
}

async function deleteEntry(entry, button) {
    if (!confirm("Delete " + entry.foodName + " from today's log?")) return;
    button.disabled = true;
    try {
        await api("DELETE", "/api/foodlogs/" + entry.id);
        showMessage("logMessage", "Entry deleted.", "success");
        loadDashboard();
    } catch (e) {
        showMessage("logMessage", e.message, "error");
        button.disabled = false;
    }
}

// ---------------- recommendations ----------------

function renderRecommendations(list) {
    const container = document.getElementById("recommendations");
    container.replaceChildren();
    document.getElementById("noRecommendations").classList.toggle("hidden", list.length > 0);

    list.forEach(function (rec) {
        const card = el("div", null, "card recommendation");
        const title = el("h4", rec.foodName);
        if (rec.dataQuality === "RECIPE_ESTIMATE") title.appendChild(el("span", "estimate", "tag estimate"));
        card.appendChild(title);
        card.appendChild(el("div", "Suggested: " + rec.quantityText + " (about " + Math.round(rec.grams) + " g)"));
        card.appendChild(el("div", Math.round(rec.calories) + " kcal | P " + round(rec.protein, 1) + " g | F "
            + round(rec.fat, 1) + " g | C " + round(rec.carbohydrates, 1) + " g", "small"));
        card.appendChild(el("p", rec.reason, "small"));

        const addButton = el("button", "Add Food", "btn btn-small");
        card.appendChild(addButton);

        // The user confirms (and can change) the quantity before anything is added
        const panel = el("div", null, "add-panel hidden");
        const input = el("input");
        input.type = "number";
        input.min = "0.1";
        input.step = "any";
        input.value = rec.quantity;
        const unitLabel = el("span", " " + (UNIT_LABELS[rec.unit] || rec.unit) + " ");
        const confirmButton = el("button", "Confirm", "btn btn-small");
        panel.append(input, unitLabel, confirmButton);
        card.appendChild(panel);

        addButton.addEventListener("click", function () {
            panel.classList.remove("hidden");
            addButton.classList.add("hidden");
            input.focus();
        });

        const requestId = newRequestId(); // one id per recommendation card
        confirmButton.addEventListener("click", async function () {
            const quantity = parseFloat(input.value);
            if (!(quantity > 0)) return showMessage("recMessage", "Please enter a quantity greater than 0.", "error");
            confirmButton.disabled = true;
            confirmButton.textContent = "Adding...";
            try {
                await api("POST", "/api/foodlogs", { foodId: rec.foodId, quantity: quantity, unit: rec.unit, requestId: requestId });
                showMessage("recMessage", rec.foodName + " added to today's log.", "success");
                loadDashboard();
            } catch (e) {
                showMessage("recMessage", e.message, "error");
                confirmButton.disabled = false;
                confirmButton.textContent = "Confirm";
            }
        });
        container.appendChild(card);
    });
}

requireLogin().then(loadDashboard).catch(function () { /* redirected */ });

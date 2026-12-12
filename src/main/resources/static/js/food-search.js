// Add Food page: search with suggestions, online search, nutrition preview and adding to the log.

const searchInput = document.getElementById("searchInput");
const suggestionList = document.getElementById("suggestions");

let debounceTimer = null;
let currentController = null;  // used to cancel the previous search request
let latestSearchNumber = 0;    // used to ignore answers that arrive late
let selectedFood = null;       // { food, servings, aliases, qualityNote }
let addRequestId = newRequestId();
let currentPage = 1;

// ---------------- autocomplete with debouncing ----------------

searchInput.addEventListener("input", function () {
    clearTimeout(debounceTimer);
    const text = searchInput.value.trim();
    if (text.length < 2) {
        hideSuggestions();
        return;
    }
    // Wait until the user stops typing for 400 ms, then search once
    debounceTimer = setTimeout(function () { loadSuggestions(text); }, 400);
});

searchInput.addEventListener("keydown", function (event) {
    if (event.key === "Enter") {
        event.preventDefault();
        clearTimeout(debounceTimer);
        showAllResults(1);
    }
    if (event.key === "Escape") hideSuggestions();
});

document.addEventListener("click", function (event) {
    if (!event.target.closest(".search-box")) hideSuggestions();
});

async function loadSuggestions(text) {
    if (currentController) currentController.abort();
    currentController = new AbortController();
    const searchNumber = ++latestSearchNumber;

    try {
        const result = await api("GET", "/api/foods/search?size=10&q=" + encodeURIComponent(text), undefined, currentController.signal);
        if (searchNumber !== latestSearchNumber) return; // an older answer: ignore it
        showSuggestions(result);
    } catch (e) {
        if (e.name === "AbortError") return;
        if (searchNumber === latestSearchNumber) showMessage("searchMessage", e.message, "error");
    }
}

function showSuggestions(result) {
    suggestionList.replaceChildren();
    showMessage("searchMessage", null);

    if (result.correctedQuery) {
        const note = el("li", "Showing results for \"" + result.correctedQuery + "\"", "small");
        note.style.cursor = "default";
        suggestionList.appendChild(note);
    }
    if (result.results.length === 0) {
        const empty = el("li", "No foods found. Try \"Search more foods online\".", "small");
        empty.style.cursor = "default";
        suggestionList.appendChild(empty);
    }
    result.results.forEach(function (item) {
        suggestionList.appendChild(resultItem(item));
    });
    suggestionList.classList.remove("hidden");
}

function hideSuggestions() {
    suggestionList.classList.add("hidden");
}

// One line in a result list
function resultItem(item) {
    const li = document.createElement("li");
    li.appendChild(el("strong", item.foodName));
    if (item.alsoKnownAs) li.appendChild(el("span", " (" + item.alsoKnownAs + ")", "small"));
    if (item.dataQuality === "RECIPE_ESTIMATE") li.appendChild(el("span", "estimate", "tag estimate"));
    li.appendChild(el("div", Math.round(item.calories) + " kcal | P " + round(item.protein, 1) + " g per 100 g | "
        + item.preparationType, "small"));
    li.addEventListener("click", function () {
        hideSuggestions();
        selectFood(item.id);
    });
    return li;
}

// ---------------- full result list with pages ----------------

document.getElementById("showAllButton").addEventListener("click", function () { showAllResults(1); });
document.getElementById("prevPage").addEventListener("click", function () { showAllResults(currentPage - 1); });
document.getElementById("nextPage").addEventListener("click", function () { showAllResults(currentPage + 1); });

async function showAllResults(page) {
    const text = searchInput.value.trim();
    if (text.length < 2) return showMessage("searchMessage", "Please type at least 2 letters.", "error");
    hideSuggestions();
    if (currentController) currentController.abort();
    latestSearchNumber++;

    const list = document.getElementById("localResults");
    list.replaceChildren(el("li", "Searching...", "loading"));
    document.getElementById("localResultsBox").classList.remove("hidden");
    try {
        const result = await api("GET", "/api/foods/search?size=20&page=" + page + "&q=" + encodeURIComponent(text));
        currentPage = page;
        list.replaceChildren();
        if (result.correctedQuery) list.appendChild(el("li", "Showing results for \"" + result.correctedQuery + "\"", "small"));
        if (result.results.length === 0) list.appendChild(el("li", "No foods found. Try \"Search more foods online\".", "small"));
        result.results.forEach(function (item) { list.appendChild(resultItem(item)); });
        document.getElementById("prevPage").classList.toggle("hidden", page <= 1);
        document.getElementById("nextPage").classList.toggle("hidden", !result.hasMore);
    } catch (e) {
        list.replaceChildren();
        showMessage("searchMessage", e.message, "error");
    }
}

// ---------------- online search ----------------

document.getElementById("onlineButton").addEventListener("click", async function () {
    const text = searchInput.value.trim();
    if (text.length < 2) return showMessage("searchMessage", "Please type at least 2 letters.", "error");
    hideSuggestions();

    const button = this;
    const list = document.getElementById("onlineResults");
    button.disabled = true;
    list.replaceChildren(el("li", "Searching online...", "loading"));
    document.getElementById("onlineResultsBox").classList.remove("hidden");
    try {
        const result = await api("GET", "/api/foods/online?q=" + encodeURIComponent(text));
        list.replaceChildren();
        if (result.message) list.appendChild(el("li", result.message, "small"));
        result.results.forEach(function (food) { list.appendChild(onlineItem(food)); });
    } catch (e) {
        list.replaceChildren();
        document.getElementById("onlineResultsBox").classList.add("hidden");
        showMessage("searchMessage", e.message, "error");
    } finally {
        button.disabled = false;
    }
});

function onlineItem(food) {
    const li = document.createElement("li");
    li.appendChild(el("strong", food.description));
    if (food.localFoodId) li.appendChild(el("span", "already in database", "tag"));
    li.appendChild(el("div", Math.round(food.calories) + " kcal | P " + round(food.protein, 1) + " g | F "
        + round(food.fat, 1) + " g | C " + round(food.carbohydrates, 1) + " g | " + food.dataType, "small"));

    li.addEventListener("click", async function () {
        if (food.localFoodId) return selectFood(food.localFoodId);
        li.appendChild(el("div", "Saving this food...", "loading"));
        try {
            // Only the USDA id is sent. The server gets the real values from USDA itself.
            const detail = await api("POST", "/api/foods/import", { fdcId: food.fdcId });
            showMessage("searchMessage", "\"" + detail.food.foodName + "\" was added to the NutriTrack food database.", "success");
            showFood(detail);
        } catch (e) {
            showMessage("searchMessage", e.message, "error");
        }
    });
    return li;
}

// ---------------- selected food and nutrition preview ----------------

async function selectFood(foodId) {
    try {
        showFood(await api("GET", "/api/foods/" + foodId));
    } catch (e) {
        showMessage("searchMessage", e.message, "error");
    }
}

function showFood(detail) {
    selectedFood = detail;
    addRequestId = newRequestId();
    const food = detail.food;

    document.getElementById("foodName").textContent = food.foodName;
    document.getElementById("foodInfo").textContent = "Category: " + (food.category || "-") + " | Preparation: "
        + food.preparationType;
    document.getElementById("foodAliases").textContent = detail.aliases.length ? "Also known as: " + detail.aliases.join(", ") : "";
    document.getElementById("qualityNote").textContent = detail.qualityNote;
    document.getElementById("per100Calories").textContent = round(food.calories, 1) + " kcal";
    document.getElementById("per100Protein").textContent = round(food.protein, 1) + " g";
    document.getElementById("per100Fat").textContent = round(food.fat, 1) + " g";
    document.getElementById("per100Carbs").textContent = round(food.carbohydrates, 1) + " g";

    // Units: grams always, other units only when we have a reliable size for this food
    const unitSelect = document.getElementById("unit");
    unitSelect.replaceChildren(new Option("grams (g)", "g"));
    detail.servings.forEach(function (s) {
        unitSelect.appendChild(new Option((UNIT_LABELS[s.unitName] || s.unitName) + " - " + s.servingDescription
            + " = " + round(s.gramsPerUnit, 1) + " g" + (s.estimate ? " (estimate)" : ""), s.unitName));
    });
    const piece = detail.servings.find(function (s) { return s.unitName === "piece"; });
    unitSelect.value = piece ? "piece" : "g";
    document.getElementById("quantity").value = piece ? 1 : 100;

    showMessage("addMessage", null);
    updatePreview();
    document.getElementById("foodPanel").classList.remove("hidden");
    document.getElementById("foodPanel").scrollIntoView({ behavior: "smooth" });
}

document.getElementById("quantity").addEventListener("input", updatePreview);
document.getElementById("unit").addEventListener("change", updatePreview);

function gramsPerUnit(unit) {
    if (unit === "g") return 1;
    const serving = selectedFood.servings.find(function (s) { return s.unitName === unit; });
    return serving ? serving.gramsPerUnit : 1;
}

// Preview only: the server calculates the saved values again from its own data
function updatePreview() {
    if (!selectedFood) return;
    const quantity = parseFloat(document.getElementById("quantity").value) || 0;
    const unit = document.getElementById("unit").value;
    const grams = quantity * gramsPerUnit(unit);
    const food = selectedFood.food;
    document.getElementById("unitHint").textContent = unit === "g" ? "" : "1 " + unit + " = " + round(gramsPerUnit(unit), 1) + " g";
    document.getElementById("previewGrams").textContent = round(grams, 1) + " g";
    document.getElementById("previewCalories").textContent = round(food.calories * grams / 100, 1) + " kcal";
    document.getElementById("previewProtein").textContent = round(food.protein * grams / 100, 1) + " g";
    document.getElementById("previewFat").textContent = round(food.fat * grams / 100, 1) + " g";
    document.getElementById("previewCarbs").textContent = round(food.carbohydrates * grams / 100, 1) + " g";
}

document.getElementById("addButton").addEventListener("click", async function () {
    const quantity = parseFloat(document.getElementById("quantity").value);
    if (!(quantity > 0)) return showMessage("addMessage", "Please enter a quantity greater than 0.", "error");

    const button = this;
    button.disabled = true;           // stops repeated clicks while saving
    button.textContent = "Adding...";
    try {
        await api("POST", "/api/foodlogs", {
            foodId: selectedFood.food.id,
            quantity: quantity,
            unit: document.getElementById("unit").value,
            requestId: addRequestId
        });
        addRequestId = newRequestId(); // the next click is a new, separate entry
        showMessage("addMessage", selectedFood.food.foodName + " added to today's log. Add another food or go back to the dashboard.", "success");
    } catch (e) {
        showMessage("addMessage", e.message, "error");
    } finally {
        button.disabled = false;
        button.textContent = "Add Food";
    }
});

requireLogin().then(function (status) {
    if (!status.profileCompleted) window.location.href = "profile.html";
    searchInput.focus();
}).catch(function () { /* redirected */ });

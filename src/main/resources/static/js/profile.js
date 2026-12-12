// Profile setup (new users) and edit profile (existing users) use this same page.

const FIELDS = ["name", "age", "gender", "height", "weight", "activityLevel", "fitnessGoal", "dietaryPreference"];

async function loadProfile() {
    try {
        await requireLogin();
        const profile = await api("GET", "/api/profile");
        FIELDS.forEach(function (field) {
            if (profile[field] !== null && profile[field] !== undefined) {
                document.getElementById(field).value = profile[field];
            }
        });

        if (!profile.profileCompleted) {
            // New user: profile must be completed before using the dashboard
            document.getElementById("pageTitle").textContent = "Set up your profile";
            document.getElementById("welcomeNote").classList.remove("hidden");
            document.getElementById("dashboardLink").classList.add("hidden");
            document.getElementById("addFoodLink").classList.add("hidden");
        } else {
            showResults(profile);
        }
        document.getElementById("profileForm").classList.remove("hidden");
    } catch (e) {
        showMessage("message", e.message, "error");
    } finally {
        document.getElementById("loading").classList.add("hidden");
    }
}

function validateForm(data) {
    if (data.name === "") return "Please enter your name.";
    if (!data.age || data.age < 18 || data.age > 80) return "Age must be between 18 and 80.";
    if (!data.gender) return "Please select male or female.";
    if (!data.height || data.height < 120 || data.height > 230) return "Height must be between 120 and 230 cm.";
    if (!data.weight || data.weight < 30 || data.weight > 250) return "Weight must be between 30 and 250 kg.";
    if (!data.activityLevel) return "Please select your activity level.";
    if (!data.fitnessGoal) return "Please select a fitness goal.";
    if (!data.dietaryPreference) return "Please select a dietary preference.";
    return null;
}

function showResults(p) {
    document.getElementById("resBmi").textContent = round(p.bmi, 2) + " (" + p.bmiCategory + ")";
    document.getElementById("resBmr").textContent = Math.round(p.bmr) + " kcal/day";
    document.getElementById("resTdee").textContent = Math.round(p.tdee) + " kcal/day";
    document.getElementById("resCalories").textContent = Math.round(p.targetCalories) + " kcal/day";
    document.getElementById("resProtein").textContent = Math.round(p.targetProtein) + " g";
    document.getElementById("resFat").textContent = Math.round(p.targetFat) + " g";
    document.getElementById("resCarbs").textContent = Math.round(p.targetCarbs) + " g";
    showMessage("resWarning", p.warning, "info");
    document.getElementById("results").classList.remove("hidden");
}

document.getElementById("profileForm").addEventListener("submit", async function (event) {
    event.preventDefault();
    const data = {
        name: document.getElementById("name").value.trim(),
        age: parseInt(document.getElementById("age").value, 10),
        gender: document.getElementById("gender").value,
        height: parseFloat(document.getElementById("height").value),
        weight: parseFloat(document.getElementById("weight").value),
        activityLevel: document.getElementById("activityLevel").value,
        fitnessGoal: document.getElementById("fitnessGoal").value,
        dietaryPreference: document.getElementById("dietaryPreference").value
    };
    const error = validateForm(data);
    if (error) return showMessage("message", error, "error");

    const button = document.getElementById("saveButton");
    button.disabled = true;
    button.textContent = "Saving...";
    try {
        const profile = await api("PUT", "/api/profile", data);
        showMessage("message", "Profile saved. Your targets have been recalculated.", "success");
        document.getElementById("welcomeNote").classList.add("hidden");
        document.getElementById("dashboardLink").classList.remove("hidden");
        document.getElementById("addFoodLink").classList.remove("hidden");
        document.getElementById("pageTitle").textContent = "My Profile";
        showResults(profile);
        document.getElementById("results").scrollIntoView({ behavior: "smooth" });
    } catch (e) {
        showMessage("message", e.message, "error");
    } finally {
        button.disabled = false;
        button.textContent = "Save profile";
    }
});

loadProfile();

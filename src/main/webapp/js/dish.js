import { ApiError, dishApi } from "./api.js";
import { addButton, categoryLabels, dishVisual, formatPrice, resumePendingAdd } from "./shop.js";

const id = new URLSearchParams(location.search).get("id") ?? "";
const status = document.getElementById("dish-status");
const view = document.getElementById("dish-view");
const missing = document.getElementById("dish-missing");
const errorBox = document.getElementById("dish-error");

function showMissing() {
  status.textContent = "";
  missing.hidden = false;
  document.title = "Không tìm thấy món · Canteen Order";
}

function render(dish) {
  document.title = `${dish.name} · Canteen Order`;
  document.getElementById("dish-media").replaceChildren(dishVisual(dish));
  document.getElementById("dish-category").textContent = categoryLabels[dish.category] ?? dish.category;
  document.getElementById("dish-name").textContent = dish.name;
  document.getElementById("dish-description").textContent = dish.description;
  const availability = document.getElementById("dish-availability");
  availability.textContent = dish.available ? "Còn món" : "Hết món, tạm thời chưa đặt được";
  availability.classList.toggle("out", !dish.available);
  document.getElementById("dish-price").textContent = formatPrice(dish.price);
  document.getElementById("dish-actions").replaceChildren(addButton(dish));
  view.classList.toggle("sold-out", !dish.available);
  status.textContent = "";
  view.hidden = false;
}

async function load() {
  // The API checks the id too; this only skips a request that can only fail.
  if (!/^[1-9]\d{0,15}$/.test(id)) {
    showMissing();
    return;
  }
  status.textContent = "Đang tải món…";
  errorBox.hidden = true;
  try {
    render(await dishApi.get(id));
  } catch (error) {
    if (error.code === "DISH_NOT_FOUND" || error.code === "VALIDATION_ERROR") {
      showMissing();
      return;
    }
    status.textContent = "";
    document.getElementById("dish-error-text").textContent =
      error instanceof ApiError ? error.message : "Không tải được món. Vui lòng thử lại.";
    errorBox.hidden = false;
  }
}

document.getElementById("dish-retry").addEventListener("click", load);

load();
resumePendingAdd();

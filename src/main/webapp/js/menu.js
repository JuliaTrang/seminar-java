import { ApiError, dishApi } from "./api.js";
import { addButton, categoryLabels, dishVisual, formatPrice, resumePendingAdd } from "./shop.js";

const form = document.getElementById("menu-filters");
const grid = document.getElementById("dish-grid");
const status = document.getElementById("menu-status");
const empty = document.getElementById("menu-empty");
const errorBox = document.getElementById("menu-error");
const cardTemplate = document.getElementById("dish-card-template");
let latestRequest = 0;

// Filters live in the URL, so a search can be bookmarked and the Back button restores it.
function readFilters() {
  const params = new URLSearchParams(location.search);
  const category = params.get("category") ?? "";
  return { category: categoryLabels[category] ? category : "", q: params.get("q") ?? "" };
}

function card(dish) {
  const node = cardTemplate.content.firstElementChild.cloneNode(true);
  const href = `dish.html?id=${dish.id}`;
  node.classList.toggle("sold-out", !dish.available);
  node.querySelector(".dish-media").href = href;
  node.querySelector(".dish-media").append(dishVisual(dish));
  node.querySelector(".dish-category").textContent = categoryLabels[dish.category] ?? dish.category;
  const name = node.querySelector(".dish-name a");
  name.href = href;
  name.textContent = dish.name;
  node.querySelector(".price").textContent = formatPrice(dish.price);
  node.querySelector(".dish-bottom").append(addButton(dish));
  return node;
}

async function showDishes() {
  const filters = readFilters();
  form.elements.q.value = filters.q;
  form.elements.category.value = filters.category;

  const request = ++latestRequest;
  grid.setAttribute("aria-busy", "true");
  status.textContent = "Đang tải thực đơn…";
  errorBox.hidden = true;
  empty.hidden = true;
  try {
    const dishes = await dishApi.list(filters);
    if (request !== latestRequest) return;
    grid.replaceChildren(...dishes.map(card));
    status.textContent = `${dishes.length} món`;
    empty.hidden = dishes.length > 0;
  } catch (error) {
    if (request !== latestRequest) return;
    grid.replaceChildren();
    status.textContent = "";
    const fieldMessages = Object.values(error.fields ?? {});
    document.getElementById("menu-error-text").textContent = fieldMessages.length
      ? fieldMessages.join(" ")
      : error instanceof ApiError ? error.message : "Không tải được thực đơn. Vui lòng thử lại.";
    errorBox.hidden = false;
  } finally {
    if (request === latestRequest) grid.removeAttribute("aria-busy");
  }
}

function applyFilters(filters) {
  const params = new URLSearchParams();
  if (filters.category) params.set("category", filters.category);
  if (filters.q.trim()) params.set("q", filters.q.trim());
  const query = params.toString();
  history.pushState(null, "", query ? `?${query}` : location.pathname);
  showDishes();
}

form.addEventListener("submit", event => {
  event.preventDefault();
  applyFilters({ category: form.elements.category.value, q: form.elements.q.value });
});
form.elements.category.addEventListener("change", () => form.requestSubmit());
document.getElementById("menu-clear").addEventListener("click", () => {
  applyFilters({ category: "", q: "" });
  form.elements.q.focus();
});
document.getElementById("menu-retry").addEventListener("click", showDishes);
window.addEventListener("popstate", showDishes);

showDishes();
resumePendingAdd();

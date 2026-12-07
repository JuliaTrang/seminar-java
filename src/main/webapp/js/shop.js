import { ApiError, appUrl, authApi, cartApi } from "./api.js";

export const categoryLabels = { "mon-chinh": "Món chính", "mon-nhe": "Món nhẹ", "do-uong": "Đồ uống" };

const priceFormat = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" });
const appPath = new URL(appUrl()).pathname;
const pendingKey = "canteen.pendingAdd";
const pendingMaxAge = 10 * 60 * 1000;
const flashKey = "canteen.flash";
const feedback = document.getElementById("feedback");
let currentUser = null;
let feedbackTimer;

export const formatPrice = price => priceFormat.format(price);

export function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

export function showFeedback(message) {
  clearTimeout(feedbackTimer);
  feedback.textContent = message;
  feedbackTimer = setTimeout(() => { feedback.textContent = ""; }, 5000);
}

// Opens another page and shows the message there, e.g. "Đã đặt đơn" once the orders page loads.
export function goWithFeedback(url, message) {
  try {
    sessionStorage.setItem(flashKey, message);
  } catch {
    // Without storage the next page simply opens without the message.
  }
  location.assign(url);
}

function showFlash() {
  try {
    const message = sessionStorage.getItem(flashKey);
    sessionStorage.removeItem(flashKey);
    if (message) showFeedback(message);
  } catch {
    // Nothing to show.
  }
}

showFlash();

// The header shows how many portions are in the cart; null hides the count, e.g. for a guest.
export function showCartCount(cart) {
  const count = document.getElementById("cart-count");
  if (!count) return;
  const portions = cart ? cart.items.reduce((sum, item) => sum + item.quantity, 0) : 0;
  count.textContent = portions;
  count.hidden = !cart;
  count.closest("a").setAttribute("aria-label", cart ? `Giỏ hàng, ${portions} phần` : "Giỏ hàng");
}

async function loadCartCount() {
  try {
    showCartCount(await cartApi.get());
  } catch (error) {
    showCartCount(null);
    if (error.code !== "AUTH_REQUIRED") console.warn("Could not load the cart count", error);
  }
}

// Resolves to the signed-in user, or null, once the header shows the account state.
export const accountReady = loadAccount();

async function loadAccount() {
  try {
    currentUser = await authApi.currentUser();
  } catch (error) {
    currentUser = null;
    if (error.code !== "AUTH_REQUIRED") console.warn("Could not check the signed-in user", error);
  }
  renderAccount();
  // The cart page loads the cart itself and keeps the count up to date.
  if (currentUser && document.getElementById("cart-count")?.dataset.source !== "page") loadCartCount();
  return currentUser;
}

function renderAccount() {
  const account = document.getElementById("account");
  if (!currentUser) {
    account.replaceChildren(el("a", { className: "nav-link", href: appUrl("auth.html"), textContent: "Đăng nhập" }));
    return;
  }
  const logout = el("form", { method: "post", action: authApi.logoutUrl },
    el("button", { type: "submit", className: "button secondary-button compact-button", textContent: "Đăng xuất" }));
  account.replaceChildren(
    el("span", { className: "account-name", textContent: currentUser.name, title: currentUser.email }), logout);
}

export function dishVisual(dish) {
  if (dish.imageUrl) {
    return el("img", { className: "dish-visual", src: new URL(dish.imageUrl, appUrl()).href, alt: "", loading: "lazy" });
  }
  const initial = Array.from(dish.name.trim())[0]?.toLocaleUpperCase("vi") ?? "";
  const placeholder = el("div", { className: "dish-visual dish-placeholder" }, el("span", { textContent: initial }));
  placeholder.dataset.category = dish.category;
  placeholder.setAttribute("aria-hidden", "true");
  return placeholder;
}

export function addButton(dish) {
  if (!dish.available) {
    return el("button", { type: "button", className: "button sold-out-button", disabled: true, textContent: "Hết món" });
  }
  const button = el("button", { type: "button", className: "button primary-button", textContent: "Thêm vào giỏ" });
  button.setAttribute("aria-label", `Thêm ${dish.name} vào giỏ`);
  button.addEventListener("click", () => addToCart(dish, button));
  return button;
}

async function addToCart(dish, button) {
  button.disabled = true;
  try {
    await accountReady;
    if (!currentUser) {
      askToSignIn(dish);
      return;
    }
    showCartCount(await cartApi.addItem(dish.id));
    showFeedback(`Đã thêm ${dish.name} vào giỏ.`);
  } catch (error) {
    if (error.code === "AUTH_REQUIRED") {
      currentUser = null;
      showCartCount(null);
      askToSignIn(dish);
      return;
    }
    showFeedback(error instanceof ApiError ? error.message : "Không thêm được món. Vui lòng thử lại.");
  } finally {
    button.disabled = false;
  }
}

function askToSignIn(dish) {
  signInThenReturn({ dishId: dish.id, name: dish.name });
}

// Remembers this page, plus the dish to add if there is one, then opens the login page.
export function signInThenReturn(add = {}) {
  try {
    sessionStorage.setItem(pendingKey, JSON.stringify({
      ...add, returnTo: location.pathname + location.search, savedAt: Date.now()
    }));
  } catch {
    // Without storage the user signs in and opens the page again.
  }
  location.assign(appUrl("auth.html"));
}

// auth.js always lands on the menu after login. Per the API contract, go back to the page that asked for
// login and, if the user pressed "Thêm vào giỏ" there, send that add exactly once.
export async function resumePendingAdd() {
  if (!await accountReady) return;
  const pending = readPending();
  if (!pending) return;
  if (pending.returnTo !== location.pathname + location.search) {
    location.replace(pending.returnTo);
    return;
  }
  clearPending();
  if (pending.dishId === undefined) return;
  try {
    showCartCount(await cartApi.addItem(pending.dishId));
    showFeedback(`Đã thêm ${pending.name} vào giỏ.`);
  } catch (error) {
    showFeedback(error instanceof ApiError ? error.message : "Không thêm được món. Vui lòng thử lại.");
  }
}

function readPending() {
  try {
    const pending = JSON.parse(sessionStorage.getItem(pendingKey));
    if (pending && Date.now() - pending.savedAt < pendingMaxAge
        && (pending.dishId === undefined || Number.isSafeInteger(pending.dishId))
        && typeof pending.returnTo === "string" && pending.returnTo.startsWith(appPath)) {
      return pending;
    }
  } catch {
    // Blocked storage or a damaged value: treat it as no pending add.
  }
  clearPending();
  return null;
}

function clearPending() {
  try {
    sessionStorage.removeItem(pendingKey);
  } catch {
    // Nothing to clear.
  }
}

import { ApiError, appUrl, cartApi, ordersApi } from "./api.js";
import { formatPrice, goWithFeedback, resumePendingAdd, showCartCount, showFeedback, signInThenReturn } from "./shop.js";

const list = document.getElementById("cart-list");
const status = document.getElementById("cart-status");
const content = document.getElementById("cart-content");
const empty = document.getElementById("cart-empty");
const errorBox = document.getElementById("cart-error");
const heading = document.getElementById("cart-heading");
const placeButton = document.getElementById("place-order");
const rowTemplate = document.getElementById("cart-row-template");
// One request at a time, so a change and "Đặt đơn" never race each other from this page.
let busy = false;
let hasSoldOut = false;

function row(item) {
  const node = rowTemplate.content.firstElementChild.cloneNode(true);
  const link = node.querySelector(".cart-name a");
  link.href = appUrl(`dish.html?id=${item.dishId}`);
  link.textContent = item.name;
  node.querySelector(".cart-unit").textContent = `${formatPrice(item.price)} / phần`;
  node.querySelector(".cart-sold-out").hidden = item.available;
  node.querySelector(".cart-subtotal").textContent = formatPrice(item.subtotal);

  const input = node.querySelector("input");
  input.id = `qty-${item.dishId}`;
  input.value = item.quantity;
  node.querySelector("label").htmlFor = input.id;
  const update = node.querySelector(".quantity-form button");
  update.setAttribute("aria-label", `Cập nhật số lượng ${item.name}`);
  node.querySelector(".quantity-form").addEventListener("submit", event => {
    event.preventDefault();
    const quantity = Number(input.value);
    if (quantity === item.quantity) return;
    change(() => cartApi.setQuantity(item.dishId, quantity), update, "Đã cập nhật số lượng.", input.id);
  });

  const remove = node.querySelector(".remove-button");
  remove.setAttribute("aria-label", `Xóa ${item.name} khỏi giỏ`);
  remove.addEventListener("click", () =>
    change(() => cartApi.removeItem(item.dishId), remove, `Đã xóa ${item.name} khỏi giỏ.`));
  return node;
}

function render(cart) {
  showCartCount(cart);
  list.replaceChildren(...cart.items.map(row));
  document.getElementById("cart-total").textContent = formatPrice(cart.total);
  const portions = cart.items.reduce((sum, item) => sum + item.quantity, 0);
  status.textContent = cart.items.length ? `${cart.items.length} món · ${portions} phần` : "";
  content.hidden = cart.items.length === 0;
  empty.hidden = cart.items.length > 0;
  // A sold-out dish would make the order fail with 409, so ask the user to remove it first.
  hasSoldOut = cart.items.some(item => !item.available);
  document.getElementById("sold-out-note").hidden = !hasSoldOut;
  placeButton.disabled = hasSoldOut;
}

async function load() {
  list.setAttribute("aria-busy", "true");
  status.textContent = "Đang tải giỏ…";
  errorBox.hidden = true;
  try {
    render(await cartApi.get());
  } catch (error) {
    // Per the API contract, this page only asks to sign in and opens again afterwards.
    if (error.code === "AUTH_REQUIRED") {
      signInThenReturn();
      return;
    }
    status.textContent = "";
    content.hidden = true;
    empty.hidden = true;
    document.getElementById("cart-error-text").textContent =
      error instanceof ApiError ? error.message : "Không tải được giỏ hàng. Vui lòng thử lại.";
    errorBox.hidden = false;
  } finally {
    list.removeAttribute("aria-busy");
  }
}

async function change(request, button, done, focusId) {
  if (busy) return;
  busy = true;
  button.disabled = true;
  list.setAttribute("aria-busy", "true");
  try {
    render(await request());
    showFeedback(done);
    (document.getElementById(focusId) ?? heading).focus();
  } catch (error) {
    if (error.code === "AUTH_REQUIRED") {
      signInThenReturn();
      return;
    }
    showFeedback(error instanceof ApiError ? error.message : "Không cập nhật được giỏ. Vui lòng thử lại.");
    if (["CART_ITEM_NOT_FOUND", "DISH_UNAVAILABLE", "DISH_NOT_FOUND"].includes(error.code)) {
      // The cart changed elsewhere, e.g. in another tab: show what it holds now.
      await load();
      heading.focus();
      return;
    }
    button.disabled = false;
    button.focus();
  } finally {
    busy = false;
    list.removeAttribute("aria-busy");
  }
}

async function placeOrder() {
  if (busy) return;
  busy = true;
  placeButton.disabled = true;
  placeButton.setAttribute("aria-busy", "true");
  placeButton.textContent = "Đang đặt…";
  try {
    const order = await ordersApi.place();
    showCartCount({ items: [], total: 0 });
    // The button stays locked while the orders page opens.
    goWithFeedback(appUrl("orders.html"), `Đã đặt đơn #${order.id}.`);
    return;
  } catch (error) {
    // Placing an order is never resent on its own: after signing in, the user presses "Đặt đơn" again.
    if (error.code === "AUTH_REQUIRED") {
      signInThenReturn();
      return;
    }
    placeButton.removeAttribute("aria-busy");
    placeButton.textContent = "Đặt đơn";
    busy = false;
    if (error.code === "CART_EMPTY") {
      showFeedback("Giỏ hàng đã trống. Nếu bạn vừa đặt đơn, xem lại ở Đơn của tôi.");
    } else {
      showFeedback(error instanceof ApiError ? error.message : "Không đặt được đơn. Vui lòng thử lại.");
    }
    if (["DISH_UNAVAILABLE", "CART_EMPTY"].includes(error.code)) {
      // Per the API contract, reload the cart so the user sees which dish to remove.
      await load();
      heading.focus();
      return;
    }
    placeButton.disabled = hasSoldOut;
    placeButton.focus();
  }
}

placeButton.addEventListener("click", placeOrder);
document.getElementById("cart-retry").addEventListener("click", load);

load();
resumePendingAdd();

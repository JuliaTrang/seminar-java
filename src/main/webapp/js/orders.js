import { ApiError, ordersApi } from "./api.js";
import { formatPrice, resumePendingAdd, showFeedback, signInThenReturn } from "./shop.js";

const list = document.getElementById("order-list");
const status = document.getElementById("orders-status");
const empty = document.getElementById("orders-empty");
const errorBox = document.getElementById("orders-error");
const dialog = document.getElementById("cancel-dialog");
const cardTemplate = document.getElementById("order-card-template");
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const statusLabels = { PENDING: "Chờ", CANCELLED: "Đã hủy" };
let pendingCancel = null;

function card(order) {
  const node = cardTemplate.content.firstElementChild.cloneNode(true);
  node.dataset.orderId = order.id;
  node.querySelector(".order-title").textContent = `Đơn #${order.id}`;
  const time = node.querySelector(".order-time");
  time.dateTime = order.createdAt;
  time.textContent = dateTime.format(new Date(order.createdAt));
  const badge = node.querySelector(".order-status");
  badge.textContent = statusLabels[order.status] ?? order.status;
  badge.classList.toggle("cancelled", order.status === "CANCELLED");
  node.querySelector(".order-lines").append(...order.items.map(item => {
    const line = document.createElement("li");
    const name = document.createElement("span");
    name.textContent = `${item.quantity} × ${item.name}`;
    const subtotal = document.createElement("span");
    subtotal.textContent = formatPrice(item.subtotal);
    line.append(name, subtotal);
    return line;
  }));
  node.querySelector(".order-total").textContent = formatPrice(order.total);
  if (order.status === "PENDING") {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "button danger-button compact-button";
    button.textContent = "Hủy đơn";
    button.setAttribute("aria-label", `Hủy đơn #${order.id}`);
    button.addEventListener("click", () => askToCancel(order, button));
    node.querySelector(".order-bottom").append(button);
  }
  return node;
}

async function load() {
  list.setAttribute("aria-busy", "true");
  status.textContent = "Đang tải đơn…";
  errorBox.hidden = true;
  try {
    const orders = await ordersApi.mine();
    list.replaceChildren(...orders.map(card));
    status.textContent = orders.length ? `${orders.length} đơn` : "";
    empty.hidden = orders.length > 0;
  } catch (error) {
    // Per the API contract, this page only asks to sign in and opens again afterwards.
    if (error.code === "AUTH_REQUIRED") {
      signInThenReturn();
      return;
    }
    list.replaceChildren();
    status.textContent = "";
    empty.hidden = true;
    document.getElementById("orders-error-text").textContent =
      error instanceof ApiError ? error.message : "Không tải được đơn. Vui lòng thử lại.";
    errorBox.hidden = false;
  } finally {
    list.removeAttribute("aria-busy");
  }
}

function askToCancel(order, button) {
  pendingCancel = { order, button };
  document.getElementById("cancel-description").textContent =
    `Bạn muốn hủy đơn #${order.id} (${formatPrice(order.total)})? Đơn đã hủy vẫn còn trong lịch sử.`;
  dialog.returnValue = "";
  dialog.showModal();
}

dialog.addEventListener("close", async () => {
  const target = pendingCancel;
  pendingCancel = null;
  if (!target) return;
  if (dialog.returnValue !== "cancel") {
    target.button.focus();
    return;
  }

  const { order, button } = target;
  button.disabled = true;
  button.textContent = "Đang hủy…";
  try {
    const cancelled = await ordersApi.cancel(order.id);
    const updated = card(cancelled);
    button.closest(".order-card").replaceWith(updated);
    updated.querySelector(".order-title").tabIndex = -1;
    updated.querySelector(".order-title").focus();
    showFeedback(`Đã hủy đơn #${order.id}.`);
  } catch (error) {
    // A request that changes data is never resent on its own: after signing in, the user presses cancel again.
    if (error.code === "AUTH_REQUIRED") {
      signInThenReturn();
      return;
    }
    showFeedback(error instanceof ApiError ? error.message : "Không hủy được đơn. Vui lòng thử lại.");
    if (["ORDER_NOT_PENDING", "ORDER_NOT_FOUND", "ORDER_FORBIDDEN"].includes(error.code)) {
      await load();
      return;
    }
    button.disabled = false;
    button.textContent = "Hủy đơn";
    button.focus();
  }
});

document.getElementById("orders-retry").addEventListener("click", load);

load();
resumePendingAdd();

"use strict";

const dishes = [
  { id: 1, name: "Cơm gà xối mỡ", category: "mon-chinh", description: "Cơm nóng, đùi gà giòn, dưa leo và nước mắm chua ngọt.", price: 35000, available: true },
  { id: 2, name: "Bún thịt nướng", category: "mon-chinh", description: "Bún tươi, thịt nướng, rau sống và đậu phộng rang.", price: 32000, available: true },
  { id: 3, name: "Bánh mì trứng", category: "mon-nhe", description: "Bánh mì giòn với trứng, đồ chua và dưa leo.", price: 18000, available: true },
  { id: 4, name: "Xôi gà", category: "mon-nhe", description: "Xôi nếp, gà xé và hành phi.", price: 25000, available: false },
  { id: 5, name: "Trà tắc", category: "do-uong", description: "Trà đá pha tắc tươi.", price: 12000, available: true },
  { id: 6, name: "Sữa đậu nành", category: "do-uong", description: "Sữa đậu nành dùng lạnh.", price: 10000, available: true }
];

const categories = {
  "": "Tất cả danh mục",
  "mon-chinh": "Món chính",
  "mon-nhe": "Món nhẹ",
  "do-uong": "Đồ uống"
};
const routes = { menu: "/menu", login: "/dang-nhap", register: "/dang-ky", cart: "/gio-hang", orders: "/don-cua-toi" };
const currency = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" });
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const demoAccounts = [
  { name: "Minh", email: "minh@example.com" },
  { name: "Trang", email: "trang@example.com" }
];
const demoPassword = "canteen-demo";
const sessionKey = "canteen-wireframe.session";
const rememberKey = "canteen-wireframe.remember";
const accountsKey = "canteen-wireframe.accounts";
const ordersKey = "canteen-wireframe.orders";
const rememberDuration = 7 * 24 * 60 * 60 * 1000;
const memoryStorage = new Map();
const main = document.querySelector("#main");
const navigation = document.querySelector("#navigation");
const feedback = document.querySelector("#feedback");
const filters = { category: "", q: "" };
const state = readStorage("sessionStorage", sessionKey) ?? { user: null, cart: {} };
const remembered = readStorage("localStorage", rememberKey);
if (remembered?.expiresAt > Date.now()) state.user ??= remembered.user;
else if (remembered) writeStorage("localStorage", rememberKey, null);
saveSession();
let pending = null;
let currentRoute = "";
let feedbackTimeout;

function readStorage(storage, key) {
  try {
    return JSON.parse(window[storage].getItem(key));
  } catch {
    return memoryStorage.get(key) ?? null;
  }
}

function writeStorage(storage, key, value) {
  try {
    if (value === null) window[storage].removeItem(key);
    else window[storage].setItem(key, JSON.stringify(value));
  } catch {
    memoryStorage.set(key, value);
  }
}

function saveSession() {
  writeStorage("sessionStorage", sessionKey, state);
}

async function mockPasswordDigest(email, password) {
  const input = new TextEncoder().encode(`${email}\n${password}`);
  const digest = await crypto.subtle.digest("SHA-256", input);
  return Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
}

function escapeHtml(value) {
  const entities = { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" };
  return String(value).replace(/[&<>"']/g, character => entities[character]);
}

function money(amount) {
  return currency.format(amount);
}

function notify(message) {
  clearTimeout(feedbackTimeout);
  feedback.textContent = message;
  feedbackTimeout = setTimeout(() => { feedback.textContent = ""; }, 3300);
}

function go(route, { replace = false } = {}) {
  const hash = "#" + route;
  if (location.hash === hash) return;
  if (replace) location.replace(hash);
  else location.hash = hash;
}

function pageHeading(title, description = "") {
  return `<header class="page-heading">
    <h1 tabindex="-1">${escapeHtml(title)}</h1>
    ${description ? `<p>${escapeHtml(description)}</p>` : ""}
  </header>`;
}

function emptyState(title, description, href, label) {
  return `<section class="panel empty">
    <h2>${title}</h2><p class="muted">${description}</p>
    <a href="#${href}" class="button secondary">${label}</a>
  </section>`;
}

function renderNavigation(route) {
  const count = Object.values(state.cart).reduce((total, quantity) => total + quantity, 0);
  const activeRoute = route.startsWith("/mon/") ? routes.menu : route;
  const navLink = (path, label) => `<a href="#${path}" class="nav-link"${path === activeRoute ? ' aria-current="page"' : ""}>${label}</a>`;

  navigation.innerHTML = navLink(routes.menu, "Thực đơn")
    + navLink(routes.cart, `Giỏ hàng <span class="count">${count}</span>`)
    + navLink(routes.orders, "Đơn của tôi")
    + (state.user
      ? `<span class="user-name">${escapeHtml(state.user.name)}</span><button type="button" class="secondary" data-action="logout">Đăng xuất</button>`
      : navLink(routes.login, "Đăng nhập"));
}

function dishImage() {
  return '<div class="image-slot" aria-hidden="true"><span>Ảnh món</span></div>';
}

function addButton(dish) {
  return dish.available
    ? `<button class="primary" type="button" data-action="add" data-id="${dish.id}" aria-label="Thêm ${dish.name} vào giỏ">Thêm vào giỏ</button>`
    : '<button type="button" disabled>Hết món</button>';
}

function renderMenu() {
  const selected = Object.entries(categories).map(([value, label]) =>
    `<option value="${value}"${value === filters.category ? " selected" : ""}>${label}</option>`
  ).join("");
  const query = filters.q.toLocaleLowerCase("vi");
  const results = dishes.filter(dish =>
    (!filters.category || dish.category === filters.category)
    && dish.name.toLocaleLowerCase("vi").includes(query)
  );
  const cards = results.map(dish => `<article class="dish-card">
    <a href="#/mon/${dish.id}" tabindex="-1" aria-hidden="true">${dishImage()}</a>
    <div class="dish-body">
      <p class="category">${categories[dish.category]}</p>
      <h2><a href="#/mon/${dish.id}">${dish.name}</a></h2>
      <div class="dish-bottom"><span class="price">${money(dish.price)}</span>${addButton(dish)}</div>
    </div>
  </article>`).join("");

  return `${pageHeading("Thực đơn")}
    <form class="filters" id="menu-filters" role="search">
      <div class="field"><label for="dish-search">Tên món</label>
        <input id="dish-search" name="q" type="search" maxlength="100" value="${escapeHtml(filters.q)}" placeholder="Ví dụ: cơm gà"></div>
      <div class="field"><label for="dish-category">Danh mục</label>
        <select id="dish-category" name="category">${selected}</select></div>
      <button class="secondary" type="submit">Tìm món</button>
    </form>
    <p class="results-count" aria-live="polite">${results.length} món</p>
    ${cards ? `<section class="dish-grid" aria-label="Các món trong thực đơn">${cards}</section>` : `<section class="panel empty">
      <h2>Không tìm thấy món</h2><p class="muted">Thử từ khóa khác hoặc chọn lại danh mục.</p>
      <button type="button" class="secondary" data-action="clear-filters">Xóa bộ lọc</button>
    </section>`}`;
}

function renderDish(id) {
  const dish = dishes.find(item => item.id === id);
  if (!dish) return pageHeading("Không tìm thấy món") + emptyState(
    "Món này không có trong thực đơn", "Bạn có thể chọn món khác.", routes.menu, "Về thực đơn"
  );

  return `<a class="back-link" href="#${routes.menu}">← Thực đơn</a>
    ${pageHeading(dish.name)}
    <div class="detail-grid">
      ${dishImage()}
      <section class="panel action-panel" aria-label="Thông tin món">
        <p class="category">${categories[dish.category]}</p>
        <p>${dish.description}</p>
        <p class="price">${money(dish.price)}</p>
        <div class="actions">${addButton(dish)}<a class="button secondary" href="#${routes.cart}">Xem giỏ</a></div>
      </section>
    </div>`;
}

function renderAuth(register) {
  const title = register ? "Đăng ký" : "Đăng nhập";
  const hint = pending ? {
    add: "Đăng nhập để thêm món vào giỏ.",
    [routes.cart]: "Đăng nhập để xem giỏ hàng.",
    [routes.orders]: "Đăng nhập để xem đơn của bạn."
  }[pending.dishId ? "add" : pending.route] : "";
  const subtitle = register && hint ? hint.replace("Đăng nhập", "Tạo tài khoản") : hint;

  return `<section class="auth-wrap">
    ${pageHeading(title, subtitle)}
    <form id="auth-form" class="panel stack auth-form" data-register="${register}">
      <p class="field-help">Chỉ dùng thông tin giả.${register ? "" : " Tài khoản mẫu minh@example.com hoặc trang@example.com dùng mật khẩu canteen-demo."}</p>
      ${register ? `<div class="field"><label for="name">Tên hiển thị</label>
        <input id="name" name="name" minlength="2" maxlength="100" required autocomplete="name"></div>` : ""}
      <div class="field"><label for="email">Email</label>
        <input id="email" name="email" type="email" maxlength="254" required autocomplete="email"></div>
      <div class="field"><label for="password">Mật khẩu</label>
        <input id="password" name="password" type="password" ${register ? 'minlength="8" aria-describedby="password-help"' : ""} required autocomplete="${register ? "new-password" : "current-password"}">
        ${register ? '<p class="field-help" id="password-help">Tối thiểu 8 ký tự, tối đa 72 byte UTF-8.</p>' : ""}
      </div>
      ${register ? `<div class="field"><label for="confirm-password">Nhập lại mật khẩu</label>
        <input id="confirm-password" name="confirmPassword" type="password" required autocomplete="new-password"></div>`
      : `<label class="check-field"><input type="checkbox" name="rememberMe"> Ghi nhớ đăng nhập</label>`}
      <p class="form-error" id="auth-error" role="alert" hidden></p>
      <button type="submit" class="primary">${title}</button>
      <p class="auth-link">${register
        ? `Đã có tài khoản? <a href="#${routes.login}">Đăng nhập</a>`
        : `Chưa có tài khoản? <a href="#${routes.register}">Đăng ký</a>`}</p>
    </form>
  </section>`;
}

function cartItems() {
  return dishes.filter(dish => state.cart[dish.id]).map(dish => ({
    dishId: dish.id,
    name: dish.name,
    price: dish.price,
    quantity: state.cart[dish.id],
    subtotal: dish.price * state.cart[dish.id]
  }));
}

function renderCart() {
  const heading = pageHeading("Giỏ hàng");
  const items = cartItems();
  if (!items.length) return heading + emptyState("Giỏ hàng đang trống", "Chọn món từ thực đơn để bắt đầu.", routes.menu, "Xem thực đơn");

  const rows = items.map(item => `<li class="cart-row">
    <div><h2>${item.name}</h2><p class="muted">${money(item.price)} / phần</p></div>
    <p class="price">${money(item.subtotal)}</p>
    <div class="actions">
      <form class="quantity-form" data-dish-id="${item.dishId}">
        <label for="qty-${item.dishId}">Số lượng</label>
        <input id="qty-${item.dishId}" name="quantity" type="number" min="1" max="99" required value="${item.quantity}">
        <button type="submit" class="secondary">Cập nhật</button>
      </form>
      <button type="button" class="danger" data-action="remove" data-id="${item.dishId}" aria-label="Xóa ${item.name} khỏi giỏ">Xóa</button>
    </div>
  </li>`).join("");
  const total = items.reduce((sum, item) => sum + item.subtotal, 0);

  return `${heading}<div class="cart-grid">
    <section class="panel" aria-label="Món trong giỏ"><ul class="cart-list">${rows}</ul></section>
    <section class="panel stack summary" aria-label="Tóm tắt đơn hàng">
      <div class="summary-row"><h2>Tổng cộng</h2><span class="amount">${money(total)}</span></div>
      <button type="button" class="primary" data-action="place-order">Đặt đơn</button>
      <a class="button secondary" href="#${routes.menu}">Chọn thêm món</a>
    </section>
  </div>`;
}

function renderOrders() {
  const heading = pageHeading("Đơn của tôi");
  const orders = (readStorage("localStorage", ordersKey) ?? []).filter(order => order.userEmail === state.user.email);
  if (!orders.length) return heading + emptyState("Bạn chưa có đơn nào", "Đặt món để theo dõi đơn tại đây.", routes.menu, "Xem thực đơn");

  const cards = orders.map(order => `<article class="order-card">
    <header class="order-top">
      <div><h2>Đơn #${order.id}</h2><time datetime="${order.createdAt}">${dateTime.format(new Date(order.createdAt))}</time></div>
      <span class="status${order.status === "CANCELLED" ? " cancelled" : ""}">${order.status === "CANCELLED" ? "Đã hủy" : "Chờ"}</span>
    </header>
    <ul class="order-lines">${order.items.map(item => `<li class="order-line"><span>${item.quantity} × ${item.name}</span><span>${money(item.subtotal)}</span></li>`).join("")}</ul>
    <div class="order-actions">
      <p>Tổng cộng <span class="amount">${money(order.total)}</span></p>
      ${order.status === "PENDING" ? `<button type="button" class="danger" data-action="confirm-cancel" data-id="${order.id}">Hủy đơn</button>` : ""}
    </div>
  </article>`).join("");

  return `${heading}<div class="stack">${cards}</div>
    <dialog id="cancel-dialog" class="panel" aria-labelledby="cancel-heading" aria-describedby="cancel-description">
      <form id="cancel-form" class="stack">
        <h2 id="cancel-heading">Hủy đơn?</h2>
        <p id="cancel-description"></p>
        <div class="actions">
          <button type="button" class="secondary" data-action="close-dialog" autofocus>Giữ đơn</button>
          <button type="submit" class="danger">Xác nhận hủy</button>
        </div>
      </form>
    </dialog>`;
}

function renderApp({ focus = false } = {}) {
  const route = location.hash.slice(1) || routes.menu;
  const dishRoute = route.match(/^\/mon\/(\d+)$/);
  if (!Object.values(routes).includes(route) && !dishRoute) {
    go(routes.menu, { replace: true });
    return;
  }
  if (!state.user && [routes.cart, routes.orders].includes(route)) {
    pending = { route };
    go(routes.login, { replace: true });
    return;
  }
  if (state.user && [routes.login, routes.register].includes(route)) {
    go(routes.menu, { replace: true });
    return;
  }
  if (![routes.login, routes.register].includes(route)) pending = null;

  currentRoute = route;
  renderNavigation(route);
  if (dishRoute) main.innerHTML = renderDish(Number(dishRoute[1]));
  else if (route === routes.login || route === routes.register) main.innerHTML = renderAuth(route === routes.register);
  else if (route === routes.cart) main.innerHTML = renderCart();
  else if (route === routes.orders) main.innerHTML = renderOrders();
  else main.innerHTML = renderMenu();

  if (focus) main.querySelector("h1").focus();
}

function addDish(id) {
  const dish = dishes.find(item => item.id === id && item.available);
  if (!dish) return;
  const quantity = state.cart[id] ?? 0;
  if (quantity >= 99) {
    notify("Mỗi món có thể đặt tối đa 99 phần.");
    return;
  }
  state.cart[id] = quantity + 1;
  saveSession();
  renderNavigation(currentRoute);
  notify(`Đã thêm ${dish.name} vào giỏ.`);
}

async function submitAuth(form, data) {
  const register = form.dataset.register === "true";
  const email = String(data.get("email")).trim().toLowerCase();
  const password = String(data.get("password"));
  const enteredName = String(data.get("name") ?? "").trim();
  const error = document.querySelector("#auth-error");
  const submit = form.querySelector("button[type='submit']");
  if (submit.disabled) return;
  error.hidden = true;

  const next = pending;
  let user;
  submit.disabled = true;
  try {
    const accounts = readStorage("localStorage", accountsKey) ?? [];
    const demoAccount = demoAccounts.find(account => account.email === email);
    const account = accounts.find(item => item.email === email);
    if (new TextEncoder().encode(password).length > 72) throw new Error("Mật khẩu vượt quá 72 byte UTF-8.");
    if (register) {
      if (enteredName.length < 2) throw new Error("Tên hiển thị cần ít nhất 2 ký tự.");
      if ([...password].length < 8) throw new Error("Mật khẩu cần ít nhất 8 ký tự.");
      if (password !== data.get("confirmPassword")) throw new Error("Mật khẩu nhập lại chưa khớp.");
      if (demoAccount || account) throw new Error("Email này đã được đăng ký.");
      const digest = await mockPasswordDigest(email, password);
      if (!form.isConnected) return;
      user = { name: enteredName, email };
      accounts.push({ ...user, digest });
      writeStorage("localStorage", accountsKey, accounts);
    } else {
      const validPassword = demoAccount ? password === demoPassword
        : account && await mockPasswordDigest(email, password) === account.digest;
      if (!validPassword) throw new Error("Email hoặc mật khẩu chưa đúng.");
      if (!form.isConnected) return;
      user = { name: (demoAccount ?? account).name, email };
    }
  } catch (failure) {
    error.textContent = failure.message;
    error.hidden = false;
    return;
  } finally {
    submit.disabled = false;
  }

  state.user = user;
  const remember = data.has("rememberMe") ? { user: state.user, expiresAt: Date.now() + rememberDuration } : null;
  writeStorage("localStorage", rememberKey, remember);
  saveSession();
  pending = null;
  if (next?.dishId) addDish(next.dishId);
  else notify(register ? "Đã tạo tài khoản mẫu." : "Đăng nhập thành công.");
  go(next?.route ?? routes.menu, { replace: true });
}

main.addEventListener("submit", event => {
  event.preventDefault();
  const form = event.target;
  const data = new FormData(form);

  if (form.id === "menu-filters") {
    filters.q = String(data.get("q")).trim();
    filters.category = String(data.get("category"));
    renderApp();
    main.querySelector("#dish-search").focus();
  } else if (form.id === "auth-form") {
    submitAuth(form, data);
  } else if (form.classList.contains("quantity-form")) {
    const id = Number(form.dataset.dishId);
    state.cart[id] = Number(data.get("quantity"));
    saveSession();
    renderApp();
    main.querySelector(`#qty-${id}`).focus();
    notify("Đã cập nhật số lượng.");
  } else if (form.id === "cancel-form") {
    const id = Number(form.dataset.orderId);
    const orders = readStorage("localStorage", ordersKey) ?? [];
    const order = orders.find(item => item.id === id && item.userEmail === state.user.email && item.status === "PENDING");
    if (!order) return;
    form.closest("dialog").close();
    order.status = "CANCELLED";
    writeStorage("localStorage", ordersKey, orders);
    renderApp({ focus: true });
    notify(`Đã hủy đơn #${id}.`);
  }
});

document.addEventListener("click", event => {
  if (event.target.closest(".skip-link")) {
    event.preventDefault();
    main.querySelector("h1")?.focus();
    return;
  }
  const button = event.target.closest("button[data-action]");
  if (!button) return;
  const id = Number(button.dataset.id);

  switch (button.dataset.action) {
    case "add":
      if (state.user) addDish(id);
      else {
        pending = { route: currentRoute, dishId: id };
        go(routes.login);
      }
      break;
    case "clear-filters":
      filters.category = "";
      filters.q = "";
      renderApp();
      main.querySelector("#dish-search").focus();
      break;
    case "remove":
      delete state.cart[id];
      saveSession();
      renderApp({ focus: true });
      notify("Đã xóa món khỏi giỏ.");
      break;
    case "place-order": {
      const items = cartItems();
      if (!items.length) return;
      const orders = readStorage("localStorage", ordersKey) ?? [];
      const order = {
        id: (orders[0]?.id ?? 1000) + 1,
        userEmail: state.user.email,
        status: "PENDING",
        createdAt: new Date().toISOString(),
        items,
        total: items.reduce((sum, item) => sum + item.subtotal, 0)
      };
      orders.unshift(order);
      writeStorage("localStorage", ordersKey, orders);
      state.cart = {};
      saveSession();
      notify(`Đã đặt đơn #${order.id}.`);
      go(routes.orders);
      break;
    }
    case "confirm-cancel": {
      const dialog = document.querySelector("#cancel-dialog");
      dialog.querySelector("form").dataset.orderId = id;
      dialog.querySelector("#cancel-description").textContent = `Bạn muốn hủy đơn #${id}?`;
      dialog.showModal();
      break;
    }
    case "close-dialog":
      button.closest("dialog").close();
      break;
    case "logout":
      state.user = null;
      state.cart = {};
      writeStorage("localStorage", rememberKey, null);
      saveSession();
      if (currentRoute === routes.menu) renderApp({ focus: true });
      else go(routes.menu, { replace: true });
      notify("Đã đăng xuất.");
      break;
  }
});

window.addEventListener("hashchange", () => renderApp({ focus: true }));
renderApp();

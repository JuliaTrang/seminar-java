import { ApiError, appUrl, authApi } from "./api.js";

const registering = new URLSearchParams(window.location.search).get("mode") === "register";
const title = registering ? "Đăng ký" : "Đăng nhập";
const form = document.getElementById("auth-form");
const submit = form.querySelector('button[type="submit"]');
const formError = document.getElementById("form-error");
const fields = new Map(["name", "email", "password", "confirmPassword"].map(name => [name, form.elements.namedItem(name)]));

document.title = `${title} · Canteen Order`;
document.getElementById("auth-title").textContent = title;
submit.textContent = title;
document.getElementById("logout-form").action = authApi.logoutUrl;

if (registering) {
  for (const element of document.querySelectorAll("[data-register-only]")) element.hidden = false;
  document.querySelector("[data-login-only]").hidden = true;
  document.getElementById("remember-me").disabled = true;
  fields.get("name").disabled = false;
  fields.get("confirmPassword").disabled = false;
  fields.get("password").minLength = 8;
  fields.get("password").autocomplete = "new-password";
  fields.get("password").setAttribute("aria-describedby", "password-hint password-error");
  document.getElementById("login-link").removeAttribute("aria-current");
  document.getElementById("register-link").setAttribute("aria-current", "page");
}

function clearFieldError(input) {
  input.removeAttribute("aria-invalid");
  const error = document.getElementById(`${input.id}-error`);
  error.hidden = true;
  error.textContent = "";
}

function showFieldError(input, message) {
  input.setAttribute("aria-invalid", "true");
  const error = document.getElementById(`${input.id}-error`);
  error.textContent = message;
  error.hidden = false;
}

function showError(message) {
  formError.textContent = message;
  formError.hidden = false;
}

for (const input of fields.values()) {
  input.addEventListener("input", () => clearFieldError(input));
}

form.addEventListener("submit", async event => {
  event.preventDefault();
  if (submit.disabled) return;

  formError.hidden = true;
  for (const input of fields.values()) clearFieldError(input);

  const values = new FormData(form);
  const password = values.get("password");
  if (new TextEncoder().encode(password).length > 72) {
    const input = fields.get("password");
    showFieldError(input, "Mật khẩu được tối đa 72 byte UTF-8.");
    input.focus();
    return;
  }
  if (registering && password !== values.get("confirmPassword")) {
    const input = fields.get("confirmPassword");
    showFieldError(input, "Mật khẩu nhập lại chưa khớp.");
    input.focus();
    return;
  }

  const input = { email: values.get("email").trim(), password };
  submit.disabled = true;
  submit.textContent = registering ? "Đang tạo tài khoản…" : "Đang đăng nhập…";
  form.setAttribute("aria-busy", "true");
  try {
    if (registering) {
      await authApi.register({ ...input, name: values.get("name").trim() });
    } else {
      await authApi.login({ ...input, rememberMe: values.has("rememberMe") });
    }
    window.location.replace(appUrl());
  } catch (error) {
    showError(error instanceof ApiError ? error.message : "Vui lòng thử lại.");
    for (const [name, message] of Object.entries(error.fields ?? {})) {
      const field = fields.get(name);
      if (field && !field.disabled) showFieldError(field, message);
    }
    submit.disabled = false;
    submit.textContent = title;
    form.removeAttribute("aria-busy");
    form.querySelector('[aria-invalid="true"]')?.focus();
  }
});

try {
  const user = await authApi.currentUser();
  document.getElementById("auth-view").hidden = true;
  document.getElementById("account-title").textContent = `Chào, ${user.name}`;
  document.getElementById("account-email").textContent = user.email;
  document.getElementById("account-view").hidden = false;
  document.title = "Tài khoản · Canteen Order";
} catch (error) {
  if (error.status !== 401 || error.code !== "AUTH_REQUIRED") {
    showError(error instanceof ApiError ? error.message : "Vui lòng thử lại.");
  }
  submit.disabled = false;
}

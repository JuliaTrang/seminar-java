const appBase = new URL("../", import.meta.url);

export function appUrl(path = "") {
  return new URL(path, appBase).href;
}

export class ApiError extends Error {
  constructor(message, { status, code, fields } = {}) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.fields = fields;
  }
}

export async function requestJson(path, { method = "GET", body } = {}) {
  const headers = { Accept: "application/json" };
  if (body !== undefined) headers["Content-Type"] = "application/json";

  let response;
  try {
    response = await fetch(appUrl(path), {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body),
      credentials: "same-origin",
      signal: AbortSignal.timeout(15000)
    });
  } catch (error) {
    const message = error.name === "TimeoutError"
      ? "Phản hồi mất quá nhiều thời gian. Vui lòng thử lại."
      : "Không thể kết nối đến máy chủ. Vui lòng thử lại.";
    throw new ApiError(message);
  }

  const type = response.headers.get("Content-Type")?.split(";", 1)[0].trim().toLowerCase();
  if (type !== "application/json") {
    throw new ApiError("Máy chủ trả về phản hồi không hợp lệ.", { status: response.status });
  }

  let payload;
  try {
    payload = await response.json();
  } catch {
    throw new ApiError("Không đọc được phản hồi từ máy chủ.", { status: response.status });
  }

  if (!response.ok) {
    const error = payload?.error;
    throw new ApiError(error?.message || "Không thể hoàn tất yêu cầu.", {
      status: response.status,
      code: error?.code,
      fields: error?.fields
    });
  }
  return payload?.data;
}

export const authApi = {
  register: input => requestJson("api/auth/register", { method: "POST", body: input }),
  login: input => requestJson("api/auth/login", { method: "POST", body: input }),
  currentUser: () => requestJson("api/auth/me"),
  logoutUrl: appUrl("api/auth/logout")
};

export const dishApi = {
  list: ({ category = "", q = "" } = {}) => {
    const params = new URLSearchParams();
    if (category) params.set("category", category);
    if (q.trim()) params.set("q", q.trim());
    const query = params.toString();
    return requestJson(query ? `api/dishes?${query}` : "api/dishes");
  },
  get: id => requestJson(`api/dishes/${encodeURIComponent(id)}`)
};

// Every cart call answers with the whole cart after the change: { items, total }.
export const cartApi = {
  get: () => requestJson("api/cart"),
  addItem: (dishId, quantity = 1) => requestJson("api/cart/items", { method: "POST", body: { dishId, quantity } }),
  setQuantity: (dishId, quantity) =>
    requestJson(`api/cart/items/${encodeURIComponent(dishId)}`, { method: "PUT", body: { quantity } }),
  removeItem: dishId => requestJson(`api/cart/items/${encodeURIComponent(dishId)}`, { method: "DELETE" })
};

export const ordersApi = {
  place: () => requestJson("api/orders", { method: "POST" }),
  mine: () => requestJson("api/orders/my"),
  cancel: id => requestJson(`api/orders/${encodeURIComponent(id)}/cancel`, { method: "PUT" })
};

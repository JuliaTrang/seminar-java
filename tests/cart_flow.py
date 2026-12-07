"""Run with python tests/cart_flow.py against Tomcat and database/02_seed.sql.

CANTEEN_BASE_URL defaults to http://localhost:8080/canteen.
Each test logs into a new session; cart operations only affect that session.
"""
import json
import os
import unittest
from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener


BASE = os.getenv("CANTEEN_BASE_URL", "http://localhost:8080/canteen").rstrip("/")
EMPTY = {"items": [], "total": 0}


class Browser:
    def __init__(self):
        self.opener = build_opener(HTTPCookieProcessor(CookieJar()))

    def call(self, method, path, body=None, headers=None):
        data = None
        headers = dict(headers or {})
        if body is not None:
            headers.setdefault("Content-Type", "application/json")
            data = body if isinstance(body, bytes) else json.dumps(body).encode()
        request = Request(BASE + "/api/" + path, data=data, headers=headers, method=method)
        try:
            response = self.opener.open(request, timeout=15)
        except HTTPError as error:
            response = error
        with response:
            return response.status, json.load(response), response.headers

    def login(self):
        status, _, _ = self.call("POST", "auth/login", {"email": "minh@example.com", "password": "canteen-demo"})
        if status != 200:
            raise AssertionError(f"Demo login returned {status}; check the seed and base URL.")


class CartFlow(unittest.TestCase):
    def setUp(self):
        self.browser = Browser()
        self.browser.login()

    def cart(self, method="GET", path="cart", body=None):
        status, payload, headers = self.browser.call(method, path, body)
        self.assertEqual(status, 200, payload)
        self.assertEqual(headers["Cache-Control"], "no-store")
        return payload["data"]

    def test_cart_lifecycle(self):
        self.assertEqual(self.cart(), EMPTY)
        for dish_id in (2, 1, 2):
            cart = self.cart("POST", "cart/items", {"dishId": dish_id, "quantity": 1})
        self.assertEqual([i["dishId"] for i in cart["items"]], [2, 1])
        first = cart["items"][0]
        self.assertEqual(set(first), {"dishId", "name", "price", "quantity", "subtotal", "available"})
        self.assertEqual(first["quantity"], 2)
        self.assertTrue(first["available"])
        cart = self.cart("PUT", "cart/items/2", {"quantity": 3})
        self.assertEqual(cart["items"][0]["subtotal"], first["price"] * 3)
        self.assertEqual(cart["total"], sum(i["price"] * i["quantity"] for i in cart["items"]))
        self.cart("DELETE", "cart/items/1")
        self.assertEqual(self.cart("DELETE", "cart/items/2"), EMPTY)
        self.assertEqual(self.cart("DELETE", "cart/items/2"), EMPTY)

    def test_rejected_changes_preserve_cart(self):
        original = self.cart("POST", "cart/items", {"dishId": 1, "quantity": 99})
        cases = [
            ("POST", "cart/items", {"dishId": 1, "quantity": 1}, 400, "CART_QUANTITY_LIMIT"),
            ("POST", "cart/items", {"dishId": 7, "quantity": 1}, 409, "DISH_UNAVAILABLE"),
            ("POST", "cart/items", {"dishId": 9007199254740991, "quantity": 1}, 404, "DISH_NOT_FOUND"),
            ("POST", "cart/items", {"dishId": 9007199254740992, "quantity": 1}, 400, "VALIDATION_ERROR"),
            ("PUT", "cart/items/2", {"quantity": 1}, 404, "CART_ITEM_NOT_FOUND"),
            ("DELETE", "cart/items/abc", None, 400, "VALIDATION_ERROR"),
            ("POST", "cart/items", b"{", 400, "INVALID_JSON"),
            ("POST", "cart/items", {"dishId": 1, "quantity": 1, "price": 1}, 400, "VALIDATION_ERROR"),
        ]
        for value in (None, "1", False, 0, 1.5, 100):
            cases.append(("PUT", "cart/items/1", {"quantity": value}, 400, "VALIDATION_ERROR"))
        for method, path, body, expected, code in cases:
            with self.subTest(method=method, path=path, body=body):
                status, payload, _ = self.browser.call(method, path, body)
                self.assertEqual((status, payload["error"]["code"]), (expected, code))
        self.assertEqual(self.cart(), original)

    def test_protocol_and_authentication(self):
        status, payload, _ = Browser().call("GET", "cart")
        self.assertEqual((status, payload["error"]["code"]), (401, "AUTH_REQUIRED"))
        status, payload, _ = self.browser.call("POST", "cart/items", b"{}", {"Content-Type": "text/plain"})
        self.assertEqual((status, payload["error"]["code"]), (415, "UNSUPPORTED_MEDIA_TYPE"))
        status, _, headers = self.browser.call("POST", "cart/items/1")
        self.assertEqual((status, headers["Allow"]), (405, "PUT, DELETE"))

    def test_concurrent_additions_and_session_isolation(self):
        def add_one(_):
            self.cart("POST", "cart/items", {"dishId": 1, "quantity": 1})
        with ThreadPoolExecutor(max_workers=8) as pool:
            list(pool.map(add_one, range(16)))
        self.assertEqual(self.cart()["items"][0]["quantity"], 16)
        other = Browser()
        other.login()
        status, payload, _ = other.call("GET", "cart")
        self.assertEqual((status, payload["data"]), (200, EMPTY))


if __name__ == "__main__":
    unittest.main(verbosity=2)

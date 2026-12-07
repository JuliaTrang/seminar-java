"""Run with python tests/order_flow.py against Tomcat and database/02_seed.sql.

CANTEEN_BASE_URL defaults to http://localhost:8080/canteen.
The seed gives minh@example.com one CANCELLED order; trang@example.com is the other user.
A successful cancel needs a PENDING order, so it is covered once POST /api/orders exists.
"""
import json
import os
import unittest
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener


BASE = os.getenv("CANTEEN_BASE_URL", "http://localhost:8080/canteen").rstrip("/")
PASSWORD = "canteen-demo"
ORDER = {"id", "status", "createdAt", "total", "items"}
ITEM = {"dishId", "name", "price", "quantity", "subtotal"}


class Client:
    def __init__(self, email=None):
        self.opener = build_opener(HTTPCookieProcessor(CookieJar()))
        if email:
            status, payload, _ = self.call("auth/login", "POST", {"email": email, "password": PASSWORD})
            assert status == 200, payload

    def call(self, path, method="GET", body=None):
        data = None if body is None else json.dumps(body).encode()
        request = Request(BASE + "/api/" + path, data=data, method=method)
        if data is not None:
            request.add_header("Content-Type", "application/json")
        try:
            response = self.opener.open(request, timeout=15)
        except HTTPError as error:
            response = error
        with response:
            return response.status, json.load(response), response.headers


class OrderFlow(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.minh = Client("minh@example.com")
        cls.trang = Client("trang@example.com")

    def my_orders(self, client):
        status, payload, headers = client.call("orders/my")
        self.assertEqual(status, 200, payload)
        self.assertEqual(headers["Cache-Control"], "no-store")
        return payload["data"]

    def cancelled_order(self):
        return next(o for o in self.my_orders(self.minh) if o["status"] == "CANCELLED")

    def test_my_orders_match_contract(self):
        orders = self.my_orders(self.minh)
        self.assertGreater(len(orders), 0)
        keys = [(o["createdAt"], o["id"]) for o in orders]
        self.assertEqual(keys, sorted(keys, reverse=True))
        for order in orders:
            self.assertEqual(set(order), ORDER)
            self.assertRegex(order["createdAt"], r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$")
            for item in order["items"]:
                self.assertEqual(set(item), ITEM)
                self.assertEqual(item["subtotal"], item["price"] * item["quantity"])
            self.assertEqual(order["total"], sum(i["subtotal"] for i in order["items"]))

    def test_orders_are_per_user(self):
        mine = {o["id"] for o in self.my_orders(self.minh)}
        theirs = {o["id"] for o in self.my_orders(self.trang)}
        self.assertFalse(mine & theirs)

    def test_guest_is_rejected(self):
        guest = Client()
        for path, method in [("orders/my", "GET"), ("orders/1/cancel", "PUT")]:
            with self.subTest(path=path):
                status, payload, _ = guest.call(path, method)
                self.assertEqual((status, payload["error"]["code"]), (401, "AUTH_REQUIRED"))

    def test_cancel_errors_follow_contract_order(self):
        order_id = self.cancelled_order()["id"]
        cases = [
            (self.minh, "orders/abc/cancel", 400, "VALIDATION_ERROR"),
            (self.minh, "orders/0/cancel", 400, "VALIDATION_ERROR"),
            (self.minh, "orders/9007199254740992/cancel", 400, "VALIDATION_ERROR"),
            (self.minh, "orders/9007199254740991/cancel", 404, "ORDER_NOT_FOUND"),
            (self.trang, f"orders/{order_id}/cancel", 403, "ORDER_FORBIDDEN"),
            (self.minh, f"orders/{order_id}/cancel", 409, "ORDER_NOT_PENDING"),
            (self.minh, "orders/1/cancel/extra", 404, "NOT_FOUND"),
        ]
        for client, path, expected, code in cases:
            with self.subTest(path=path, expected=expected):
                status, payload, _ = client.call(path, "PUT")
                self.assertEqual((status, payload["error"]["code"]), (expected, code))
        self.assertEqual(self.cancelled_order()["status"], "CANCELLED")

    def test_wrong_method_lists_allowed_one(self):
        for path, method, allowed in [("orders/my", "DELETE", "GET"), ("orders/1/cancel", "GET", "PUT")]:
            with self.subTest(path=path):
                status, payload, headers = self.minh.call(path, method)
                self.assertEqual((status, payload["error"]["code"], headers["Allow"]),
                                 (405, "METHOD_NOT_ALLOWED", allowed))


if __name__ == "__main__":
    unittest.main(verbosity=2)

"""Run with python tests/order_place_flow.py against Tomcat and database/02_seed.sql.

CANTEEN_BASE_URL defaults to http://localhost:8080/canteen.
Each browser logs into its own session, so each has its own cart. Every order a test
places is cancelled before it ends, which puts its portions back on stock.
"""
import json
import os
import unittest
from concurrent.futures import ThreadPoolExecutor
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener


BASE = os.getenv("CANTEEN_BASE_URL", "http://localhost:8080/canteen").rstrip("/")
ORDER = {"id", "status", "createdAt", "total", "items"}
ITEM = {"dishId", "name", "price", "quantity", "subtotal"}
BUN_CHA = 6  # seed stock 15, the smallest of the dishes on sale


class Browser:
    def __init__(self, email="minh@example.com"):
        self.opener = build_opener(HTTPCookieProcessor(CookieJar()))
        if email:
            status, payload, _ = self.call("POST", "auth/login", {"email": email, "password": "canteen-demo"})
            assert status == 200, payload

    def call(self, method, path, body=None):
        data = None if body is None else json.dumps(body).encode()
        request = Request(BASE + "/api/" + path, data=data, method=method)
        if data is not None:
            request.add_header("Content-Type", "application/json")
        try:
            response = self.opener.open(request, timeout=30)
        except HTTPError as error:
            response = error
        with response:
            return response.status, json.load(response), response.headers

    def add(self, dish_id, quantity):
        status, payload, _ = self.call("POST", "cart/items", {"dishId": dish_id, "quantity": quantity})
        assert status == 200, payload

    def cart(self):
        return self.call("GET", "cart")[1]["data"]

    def order_ids(self):
        return [o["id"] for o in self.call("GET", "orders/my")[1]["data"]]

    def place(self):
        return self.call("POST", "orders")


class PlaceOrderFlow(unittest.TestCase):
    def cancel_later(self, browser, order_id):
        self.addCleanup(browser.call, "PUT", f"orders/{order_id}/cancel")

    def test_order_matches_contract_and_empties_cart(self):
        browser = Browser()
        browser.add(2, 1)
        browser.add(1, 2)
        prices = {d["id"]: d["price"] for d in Browser(None).call("GET", "dishes")[1]["data"]}

        status, payload, headers = browser.place()
        self.assertEqual(status, 201, payload)
        order = payload["data"]
        self.cancel_later(browser, order["id"])
        self.assertEqual(headers["Cache-Control"], "no-store")
        self.assertEqual(set(order), ORDER)
        self.assertEqual(order["status"], "PENDING")
        self.assertRegex(order["createdAt"], r"^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\dZ$")
        self.assertEqual([(i["dishId"], i["quantity"]) for i in order["items"]], [(1, 2), (2, 1)])
        for item in order["items"]:
            self.assertEqual(set(item), ITEM)
            self.assertEqual(item["price"], prices[item["dishId"]])
            self.assertEqual(item["subtotal"], item["price"] * item["quantity"])
        self.assertEqual(order["total"], sum(i["subtotal"] for i in order["items"]))

        self.assertEqual(browser.cart(), {"items": [], "total": 0})
        mine = browser.call("GET", "orders/my")[1]["data"]
        self.assertEqual(mine[0], order)

    def test_empty_cart_guest_and_method(self):
        status, payload, _ = Browser().place()
        self.assertEqual((status, payload["error"]["code"]), (400, "CART_EMPTY"))
        status, payload, _ = Browser(None).place()
        self.assertEqual((status, payload["error"]["code"]), (401, "AUTH_REQUIRED"))
        status, payload, headers = Browser().call("GET", "orders")
        self.assertEqual((status, payload["error"]["code"], headers["Allow"]), (405, "METHOD_NOT_ALLOWED", "POST"))

    def test_too_few_portions_rolls_back_and_keeps_cart(self):
        browser = Browser()
        browser.add(1, 1)
        browser.add(BUN_CHA, 99)
        before_cart, before_orders = browser.cart(), browser.order_ids()

        status, payload, _ = browser.place()
        self.assertEqual((status, payload["error"]["code"]), (409, "DISH_UNAVAILABLE"))
        self.assertEqual(browser.cart(), before_cart)
        self.assertEqual(browser.order_ids(), before_orders)

    def test_double_submit_in_one_session_makes_one_order(self):
        browser = Browser()
        browser.add(1, 1)
        with ThreadPoolExecutor(max_workers=6) as pool:
            results = list(pool.map(lambda _: browser.place(), range(6)))
        created = [payload["data"] for status, payload, _ in results if status == 201]
        for order in created:
            self.cancel_later(browser, order["id"])
        self.assertEqual(len(created), 1, [r[:2] for r in results])
        rest = sorted((status, payload["error"]["code"]) for status, payload, _ in results if status != 201)
        self.assertEqual(rest, [(400, "CART_EMPTY")] * 5)

    def test_competing_sessions_never_oversell(self):
        # Each session asks for all 15 seeded portions of bún chả, so at most one order can get them.
        browsers = [Browser("minh@example.com"), Browser("minh@example.com"), Browser("trang@example.com"),
                    Browser("trang@example.com")]
        for browser in browsers:
            browser.add(BUN_CHA, 15)
        with ThreadPoolExecutor(max_workers=len(browsers)) as pool:
            results = list(pool.map(lambda b: b.place(), browsers))
        winners = [(b, r[1]["data"]) for b, r in zip(browsers, results) if r[0] == 201]
        for browser, order in winners:
            self.cancel_later(browser, order["id"])
        self.assertLessEqual(len(winners), 1, [r[:2] for r in results])
        for browser, (status, payload, _) in zip(browsers, results):
            if status != 201:
                self.assertEqual((status, payload["error"]["code"]), (409, "DISH_UNAVAILABLE"))
                self.assertEqual(browser.cart()["items"][0]["quantity"], 15)

    def test_cancel_succeeds_once_and_restocks(self):
        browser = Browser()
        browser.add(BUN_CHA, 15)
        status, payload, _ = browser.place()
        self.assertEqual(status, 201, payload)
        order_id = payload["data"]["id"]

        with ThreadPoolExecutor(max_workers=4) as pool:
            results = list(pool.map(lambda _: browser.call("PUT", f"orders/{order_id}/cancel"), range(4)))
        done = [payload["data"] for status, payload, _ in results if status == 200]
        self.assertEqual(len(done), 1, [r[:2] for r in results])
        self.assertEqual((done[0]["id"], done[0]["status"]), (order_id, "CANCELLED"))
        rest = sorted((status, payload["error"]["code"]) for status, payload, _ in results if status != 200)
        self.assertEqual(rest, [(409, "ORDER_NOT_PENDING")] * 3)

        # The 15 portions are back, so the same order goes through again.
        browser.add(BUN_CHA, 15)
        status, payload, _ = browser.place()
        self.assertEqual(status, 201, payload)
        self.cancel_later(browser, payload["data"]["id"])


if __name__ == "__main__":
    unittest.main(verbosity=2)

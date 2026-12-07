"""Run with python tests/dish_flow.py against Tomcat and database/02_seed.sql.

CANTEEN_BASE_URL defaults to http://localhost:8080/canteen.
The menu is public, so every request is sent without signing in.
"""
import json
import os
import unittest
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen


BASE = os.getenv("CANTEEN_BASE_URL", "http://localhost:8080/canteen").rstrip("/")
SUMMARY = {"id", "name", "category", "price", "imageUrl", "available"}


def call(path, method="GET"):
    request = Request(BASE + "/api/" + path, method=method)
    try:
        response = urlopen(request, timeout=15)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response), response.headers


class DishFlow(unittest.TestCase):
    def dishes(self, query=""):
        status, payload, _ = call("dishes" + query)
        self.assertEqual(status, 200, payload)
        return payload["data"]

    def test_list_matches_contract(self):
        dishes = self.dishes()
        self.assertGreater(len(dishes), 0)
        self.assertEqual([d["id"] for d in dishes], sorted(d["id"] for d in dishes))
        for dish in dishes:
            self.assertEqual(set(dish), SUMMARY)
        self.assertIn("imageUrl", dishes[0])
        sold_out = next(d for d in dishes if d["id"] == 7)
        self.assertFalse(sold_out["available"])

    def test_filters_combine(self):
        drinks = self.dishes("?category=do-uong")
        self.assertTrue(drinks)
        self.assertTrue(all(d["category"] == "do-uong" for d in drinks))
        rice = self.dishes("?q=" + quote("  CƠM  "))
        self.assertTrue(rice)
        self.assertTrue(all("cơm" in d["name"].lower() for d in rice))
        self.assertEqual(self.dishes("?category=do-uong&q=" + quote("cơm")), [])
        self.assertEqual(self.dishes("?category=&q="), self.dishes())

    def test_detail(self):
        status, payload, _ = call("dishes/1")
        self.assertEqual(status, 200, payload)
        self.assertEqual(set(payload["data"]), SUMMARY | {"description"})
        cases = [
            ("dishes/9007199254740991", 404, "DISH_NOT_FOUND"),
            ("dishes/9007199254740992", 400, "VALIDATION_ERROR"),
            ("dishes/0", 400, "VALIDATION_ERROR"),
            ("dishes/abc", 400, "VALIDATION_ERROR"),
            ("dishes?category=lau", 400, "VALIDATION_ERROR"),
            ("dishes?q=" + "a" * 101, 400, "VALIDATION_ERROR"),
            ("dishes/1/extra", 404, "NOT_FOUND"),
        ]
        for path, expected, code in cases:
            with self.subTest(path=path):
                status, payload, _ = call(path)
                self.assertEqual((status, payload["error"]["code"]), (expected, code))

    def test_only_get_is_allowed(self):
        status, payload, headers = call("dishes", "POST")
        self.assertEqual((status, payload["error"]["code"], headers["Allow"]), (405, "METHOD_NOT_ALLOWED", "GET"))


if __name__ == "__main__":
    unittest.main(verbosity=2)

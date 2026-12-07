"""Run against a deployed WAR: python tests/hello_forward.py [http://localhost:8080/canteen]."""
import sys
from http.client import HTTPConnection, HTTPSConnection
from urllib.parse import urlsplit


def check(base):
    url = urlsplit(base)
    connect = HTTPSConnection if url.scheme == "https" else HTTPConnection
    error_heading = "404 · Không tìm thấy trang"
    for path, status in [("/hello", 200), ("/hello/", 200), ("/hello/missing", 404),
                         ("/abc", 404), ("/WEB-INF/errors/not-found.html", 404), ("/api/auth/me", 401)]:
        conn = connect(url.hostname, url.port, timeout=10)
        try:
            conn.request("GET", url.path.rstrip("/") + path)
            response = conn.getresponse()
            body = response.read().decode("utf-8")
            assert response.status == status, (path, response.status)
            assert response.getheader("Location") is None, path
            if status == 200:
                assert body == "Hello Servlet!", path
            elif status == 404:
                assert response.getheader("Content-Type").startswith("text/html"), path
                assert error_heading in body, path
            else:
                assert response.getheader("Content-Type").startswith("application/json"), path
                assert "AUTH_REQUIRED" in body, path
            print(f"PASS GET {path} -> {status}")
        finally:
            conn.close()


if __name__ == "__main__":
    check(sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080/canteen")

"""Check the browser session and CSRF flow against a running local Core Service."""

import json
import sys
from http.cookiejar import CookieJar
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener


ROOT = Path(__file__).resolve().parents[1]
SETTINGS = dict(
    line.split("=", 1)
    for line in (ROOT / ".env").read_text(encoding="utf-8").splitlines()
    if line and not line.startswith("#") and "=" in line
)
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://127.0.0.1:8081"
OPENER = build_opener(HTTPCookieProcessor(CookieJar()))


def request(method, path, body=None, headers=None):
    payload = json.dumps(body).encode("utf-8") if body is not None else None
    request_headers = dict(headers or {})
    if payload is not None:
        request_headers["Content-Type"] = "application/json"
    req = Request(BASE + path, data=payload, headers=request_headers, method=method)
    try:
        with OPENER.open(req, timeout=10) as response:
            return response.status, response.read()
    except HTTPError as error:
        return error.code, error.read()


def expect(actual, expected, step):
    if actual != expected:
        raise AssertionError(f"{step}: expected {expected}, received {actual}")


expect(request("GET", "/api/auth/me")[0], 401, "anonymous profile")
status, body = request("GET", "/api/auth/csrf")
expect(status, 200, "CSRF token")
csrf = json.loads(body)["token"]
credentials = {
    "email": SETTINGS["VIFARM_DEV_EMAIL"],
    "password": SETTINGS["VIFARM_DEV_PASSWORD"],
}
expect(request("POST", "/api/auth/login", credentials,
               {"X-CSRF-TOKEN": csrf})[0], 200, "login")
expect(request("GET", "/api/auth/me")[0], 200, "session profile")
status, farms_body = request("GET", "/api/farms")
expect(status, 200, "farms")
farms = json.loads(farms_body)
if farms:
    status, zones_body = request("GET", f"/api/farms/{farms[0]['id']}/zones")
    expect(status, 200, "zones")
    zones = json.loads(zones_body)
    if zones:
        status, version_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/observations/version"
        )
        expect(status, 200, "observation version")
        if "lastReceivedAt" not in json.loads(version_body):
            raise AssertionError("observation version timestamp is missing")
expect(request("POST", "/api/auth/logout")[0], 403, "CSRF protection")
expect(request("POST", "/api/auth/logout", headers={"X-CSRF-TOKEN": csrf})[0],
       200, "logout")
expect(request("GET", "/api/auth/me")[0], 401, "invalidated session")
print("Session login, protected data, CSRF, logout, and invalidation passed.")

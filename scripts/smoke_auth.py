"""Check the browser session and CSRF flow against a running local Core Service."""

import json
import sys
from datetime import datetime, timedelta, timezone
from http.cookiejar import CookieJar
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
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
        status, channels_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/sensor-channels"
        )
        expect(status, 200, "sensor channels")
        channels = json.loads(channels_body)
        for channel in channels:
            if not all(key in channel for key in ("id", "sourceId", "channelKey", "metric")):
                raise AssertionError("sensor channel metadata is incomplete")
        status, observations_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/observations?limit=20"
        )
        expect(status, 200, "observations")
        for observation in json.loads(observations_body):
            if not all(key in observation for key in ("sensorChannelId", "sourceId", "messageId")):
                raise AssertionError("observation trace metadata is incomplete")
        now = datetime.now(timezone.utc)
        weather_query = urlencode({
            "from": now.isoformat(),
            "to": (now + timedelta(hours=72)).isoformat(),
        })
        status, weather_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/weather?{weather_query}"
        )
        expect(status, 200, "upcoming weather")
        forecasts = json.loads(weather_body)
        if len({point["issuedAt"] for point in forecasts}) > 1:
            raise AssertionError("weather response includes superseded forecast runs")
        page_query = urlencode({
            "from": now.isoformat(),
            "to": (now + timedelta(hours=72)).isoformat(),
            "page": 0,
            "size": 20,
        })
        status, page_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/weather/page?{page_query}"
        )
        expect(status, 200, "weather page")
        weather_page = json.loads(page_body)
        if len(weather_page["items"]) > 20 or weather_page["totalItems"] < len(weather_page["items"]):
            raise AssertionError("invalid weather page size or total")
        if weather_page["totalPages"] > 1:
            next_query = urlencode({
                "from": now.isoformat(),
                "to": (now + timedelta(hours=72)).isoformat(),
                "page": 1,
                "size": 20,
            })
            status, next_body = request(
                "GET", f"/api/zones/{zones[0]['id']}/weather/page?{next_query}"
            )
            expect(status, 200, "second weather page")
            first_ids = {item["id"] for item in weather_page["items"]}
            second_ids = {item["id"] for item in json.loads(next_body)["items"]}
            if first_ids & second_ids:
                raise AssertionError("weather pages overlap")
        status, hourly_body = request(
            "GET", f"/api/zones/{zones[0]['id']}/weather/hourly/page?{page_query}"
        )
        expect(status, 200, "hourly weather page")
        hourly_page = json.loads(hourly_body)
        hourly_times = [item["validAt"] for item in hourly_page["items"]]
        if len(hourly_times) != len(set(hourly_times)) or len(hourly_times) > 20:
            raise AssertionError("hourly weather page splits or duplicates forecast hours")
        if hourly_page["totalItems"] < len(hourly_times):
            raise AssertionError("invalid hourly weather total")
        if hourly_page["totalPages"] > 1:
            next_hourly_query = urlencode({
                "from": now.isoformat(),
                "to": (now + timedelta(hours=72)).isoformat(),
                "page": 1,
                "size": 20,
            })
            status, next_hourly_body = request(
                "GET", f"/api/zones/{zones[0]['id']}/weather/hourly/page?{next_hourly_query}"
            )
            expect(status, 200, "second hourly weather page")
            next_hours = {item["validAt"] for item in json.loads(next_hourly_body)["items"]}
            if set(hourly_times) & next_hours:
                raise AssertionError("hourly weather pages overlap")
        print(f"Zone channels: {len(channels)}; upcoming forecast points: {len(forecasts)}.")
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

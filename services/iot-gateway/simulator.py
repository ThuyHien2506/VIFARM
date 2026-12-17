"""Publish one observation per Excel row to the local MQTT broker."""

import argparse
import base64
import json
import os
import time
import uuid
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from pathlib import Path
from urllib.request import Request, urlopen

import openpyxl
import paho.mqtt.client as mqtt


HEADERS = (
    "farm_name", "zone_name", "source_name", "message_id",
    "observed_at", "metric", "value", "unit", "channel_key",
)
REQUIRED_HEADERS = HEADERS[:-1]
CANONICAL_UNITS = {
    "air_temperature": "degC",
    "relative_humidity": "percent",
    "soil_moisture": "m3/m3",
    "leaf_wetness_1h": "min",
    "rainfall_1h": "mm",
    "wind_speed": "km/h",
}


def normalize(metric, value, unit):
    """Convert explicitly supported sensor units to the Core API contract."""
    try:
        number = Decimal(str(value))
    except Exception as exc:
        raise ValueError("Value must be numeric") from exc
    if not number.is_finite():
        raise ValueError("Value must be finite")
    if metric == "air_temperature" and unit == "degF":
        number = (number - Decimal("32")) * Decimal("5") / Decimal("9")
    elif metric == "relative_humidity" and unit == "fraction":
        number *= Decimal("100")
    elif metric == "soil_moisture" and unit == "percent_vwc":
        number /= Decimal("100")
    elif metric == "rainfall_1h" and unit == "cm":
        number *= Decimal("10")
    elif metric == "wind_speed" and unit == "m/s":
        number *= Decimal("3.6")
    elif metric == "leaf_wetness_1h" and unit == "h":
        number *= Decimal("60")
    elif metric not in CANONICAL_UNITS or unit != CANONICAL_UNITS[metric]:
        raise ValueError(f"Unsupported metric/unit pair: {metric}/{unit}")
    if metric == "relative_humidity" and not Decimal("0") <= number <= Decimal("100"):
        raise ValueError("Relative humidity must be within 0..100 percent")
    if metric == "soil_moisture" and not Decimal("0") <= number <= Decimal("1"):
        raise ValueError("Soil moisture must be within 0..1 m3/m3")
    if metric == "leaf_wetness_1h" and not Decimal("0") <= number <= Decimal("60"):
        raise ValueError("Leaf wetness must be within 0..60 minutes per hour")
    if metric in ("rainfall_1h", "wind_speed") and number < 0:
        raise ValueError(f"{metric} must not be negative")
    return number, CANONICAL_UNITS[metric]


def api_get(path, base_url, email, password):
    token = base64.b64encode(f"{email}:{password}".encode()).decode("ascii")
    request = Request(f"{base_url.rstrip('/')}{path}", headers={"Authorization": f"Basic {token}"})
    with urlopen(request, timeout=10) as response:
        return json.load(response)


def find_named(records, name, kind):
    matches = [record for record in records if record["name"] == name]
    if len(matches) != 1:
        raise ValueError(f"Expected one {kind} named {name!r}, found {len(matches)}")
    return matches[0]["id"]


def read_rows(path):
    workbook = openpyxl.load_workbook(path, read_only=True, data_only=True)
    try:
        sheet = workbook["Observations"]
        rows = sheet.iter_rows(values_only=True)
        if tuple(next(rows, ())) != HEADERS:
            raise ValueError("Observations header does not match the expected contract")
        for number, cells in enumerate(rows, start=2):
            if all(value is None for value in cells):
                continue
            if len(cells) != len(HEADERS):
                raise ValueError(f"Row {number}: wrong column count")
            row = dict(zip(HEADERS, cells))
            if any(row[key] is None or row[key] == "" for key in REQUIRED_HEADERS):
                raise ValueError(f"Row {number}: missing required value")
            if row["metric"] in ("soil_moisture", "leaf_wetness_1h") and not row["channel_key"]:
                raise ValueError(f"Row {number}: {row['metric']} requires channel_key")
            try:
                normalized_value, normalized_unit = normalize(
                    row["metric"], row["value"], row["unit"])
            except ValueError as exc:
                raise ValueError(f"Row {number}: {exc}") from exc
            try:
                observed_at = datetime.fromisoformat(str(row["observed_at"]).lstrip("'"))
            except ValueError as exc:
                raise ValueError(f"Row {number}: observed_at must be an ISO timestamp") from exc
            if observed_at.tzinfo is None:
                raise ValueError(f"Row {number}: observed_at needs a timezone offset")
            if row["metric"] in ("leaf_wetness_1h", "rainfall_1h") and (
                    observed_at.minute != 0 or observed_at.second != 0 or observed_at.microsecond != 0):
                raise ValueError(f"Row {number}: hourly aggregate must end on the hour")
            row["observed_at"] = observed_at.isoformat()
            row["value"] = str(normalized_value)
            row["unit"] = normalized_unit
            yield number, row
    finally:
        workbook.close()


def shift_rows_to_now(rows, reference_now=None):
    """Shift scenario timestamps so the latest observation lands at reference_now."""
    if not rows:
        return rows
    now = reference_now or datetime.now(timezone(timedelta(hours=7))).replace(microsecond=0)
    if any(row["metric"] in ("leaf_wetness_1h", "rainfall_1h") for _, row in rows):
        now = now.replace(minute=0, second=0, microsecond=0)
    parsed = [datetime.fromisoformat(row["observed_at"]) for _, row in rows]
    delta = now - max(parsed)
    shifted = []
    for (number, row), observed_at in zip(rows, parsed):
        updated = dict(row)
        updated["observed_at"] = (observed_at + delta).isoformat()
        shifted.append((number, updated))
    return shifted


def prepare_run(rows, run_id=None):
    """Give shifted demo observations fresh IDs while retaining source-level idempotency."""
    suffix = run_id or uuid.uuid4().hex[:10]
    prepared = []
    seen = set()
    for number, row in rows:
        updated = dict(row)
        updated["message_id"] = f"{row['message_id']}-{suffix}"
        if len(updated["message_id"]) > 160:
            raise ValueError(f"Row {number}: message_id exceeds 160 characters with run ID")
        identity = (row["farm_name"], row["source_name"], updated["message_id"])
        if identity in seen:
            raise ValueError(f"Row {number}: duplicate message_id in scenario")
        seen.add(identity)
        prepared.append((number, updated))
    return prepared, suffix


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scenario", type=Path)
    parser.add_argument("--api", default="http://localhost:8080")
    parser.add_argument("--broker", default="localhost")
    parser.add_argument("--port", type=int, default=1883)
    parser.add_argument("--topic", default="vifarm/observations")
    parser.add_argument("--shift-to-now", action="store_true",
                        help="Shift all scenario timestamps so the latest row lands at current time")
    parser.add_argument("--run-id", help="Optional suffix for shifted message IDs; generated if omitted")
    parser.add_argument("--interval-seconds", type=float, default=0.0,
                        help="Delay between published messages (default: 0 for fast history load)")
    args = parser.parse_args()

    email = os.environ.get("VIFARM_DEV_EMAIL")
    password = os.environ.get("VIFARM_DEV_PASSWORD")
    if not email or not password:
        parser.error("Set VIFARM_DEV_EMAIL and VIFARM_DEV_PASSWORD")

    rows = list(read_rows(args.scenario))
    if args.shift_to_now:
        rows = shift_rows_to_now(rows)
        rows, run_id = prepare_run(rows, args.run_id)
        print(f"Scenario run ID: {run_id}")
    elif args.run_id:
        parser.error("--run-id requires --shift-to-now")

    identities = [(row["farm_name"], row["source_name"], str(row["message_id"]))
                  for _, row in rows]
    if len(identities) != len(set(identities)):
        raise ValueError("Duplicate message_id in scenario")

    farms = api_get("/api/farms", args.api, email, password)
    cache = {}
    count = 0
    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2)
    client.connect(args.broker, args.port, keepalive=60)
    client.loop_start()
    try:
        for index, (number, row) in enumerate(rows):
            key = (row["farm_name"], row["zone_name"], row["source_name"])
            if key not in cache:
                farm_id = find_named(farms, key[0], "farm")
                zone_id = find_named(api_get(f"/api/farms/{farm_id}/zones", args.api, email, password),
                                     key[1], "zone")
                source_id = find_named(api_get(f"/api/farms/{farm_id}/sources", args.api, email, password),
                                       key[2], "source")
                cache[key] = (source_id, zone_id)
            source_id, zone_id = cache[key]
            payload = {
                "sourceId": source_id,
                "zoneId": zone_id,
                "messageId": str(row["message_id"]),
                "observedAt": row["observed_at"],
                "metric": row["metric"],
                "value": row["value"],
                "unit": row["unit"],
            }
            if row["channel_key"]:
                payload["channelKey"] = str(row["channel_key"])
            info = client.publish(args.topic, json.dumps(payload), qos=1)
            info.wait_for_publish(timeout=10)
            if not info.is_published():
                raise TimeoutError(f"Row {number}: MQTT publish was not acknowledged")
            print(f"Sent row {number} to MQTT: {payload['messageId']}")
            count += 1
            if args.interval_seconds > 0 and index < len(rows) - 1:
                time.sleep(args.interval_seconds)
    finally:
        client.loop_stop()
        client.disconnect()
    print(f"Sent {count} observations to MQTT; check Core ingestion separately")


if __name__ == "__main__":
    main()

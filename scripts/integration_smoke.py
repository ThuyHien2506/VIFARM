"""Exercise the running MQTT/Core/DB and real AI/Core/storage paths.

Run after ``docker compose -f infra/compose/docker-compose.yml up --build -d``.
Credentials are read from environment variables or the repository's .env file.
The script creates one observation, one risk assessment, and one leaf-image record.
"""

import base64
import json
import os
import subprocess
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

import paho.mqtt.client as mqtt


ROOT = Path(__file__).resolve().parents[1]


def setting(name: str, default: str = "") -> str:
    if os.environ.get(name):
        return os.environ[name]
    env_file = ROOT / ".env"
    if env_file.exists():
        for line in env_file.read_text(encoding="utf-8").splitlines():
            if line.startswith(name + "="):
                return line.split("=", 1)[1].strip().strip('"')
    return default


API = f"http://127.0.0.1:{setting('CORE_SERVICE_PORT', '8080')}"
AI = f"http://127.0.0.1:{setting('AI_SERVICE_PORT', '8000')}"
EMAIL = setting("VIFARM_DEV_EMAIL")
PASSWORD = setting("VIFARM_DEV_PASSWORD")


def request(path: str, method: str = "GET", data: bytes | None = None,
            content_type: str | None = None, authenticated: bool = True):
    headers = {}
    if authenticated:
        encoded = base64.b64encode(f"{EMAIL}:{PASSWORD}".encode()).decode()
        headers["Authorization"] = "Basic " + encoded
    if content_type:
        headers["Content-Type"] = content_type
    target = path if path.startswith("http") else API + path
    with urlopen(Request(target, data=data, headers=headers, method=method), timeout=120) as response:
        raw = response.read()
        return json.loads(raw) if response.headers.get_content_type() == "application/json" else raw


def named(items: list[dict], name: str) -> dict:
    return next(item for item in items if item["name"] == name)


def wait_for_observation(zone_id: str, message_id: str) -> dict:
    for _ in range(30):
        rows = request(f"/api/zones/{zone_id}/observations?metric=air_temperature&limit=100")
        found = next((row for row in rows if row["messageId"] == message_id), None)
        if found:
            return found
        time.sleep(1)
    raise AssertionError("MQTT observation was not persisted within 30 seconds")


def upload_image(cycle_id: str) -> dict:
    image = (ROOT / "apps/web/public/tomato-vines.jpg").read_bytes()
    boundary = "vifarm-smoke-" + uuid.uuid4().hex
    prefix = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; "
              "filename=\"tomato-vines.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").encode()
    body = prefix + image + f"\r\n--{boundary}--\r\n".encode()
    saved = request(f"/api/cycles/{cycle_id}/leaf-images/analyze", "POST", body,
                    f"multipart/form-data; boundary={boundary}")
    assert saved["processingStatus"] == "SUCCEEDED", saved
    assert "fallback" not in saved["modelVersion"].lower(), saved
    return saved


def main() -> None:
    if not EMAIL or not PASSWORD:
        raise RuntimeError("Set VIFARM_DEV_EMAIL and VIFARM_DEV_PASSWORD")
    health = request(AI + "/health", authenticated=False)
    assert health["modelLoaded"] is True, "AI model is not loaded"
    farms = request("/api/farms")
    farm = named(farms, "ViFarm Dev Farm")
    assert farm["latitude"] is not None and farm["longitude"] is not None
    zone = named(request(f"/api/farms/{farm['id']}/zones"), "Dev Zone A")
    cycle = next(item for item in request(f"/api/zones/{zone['id']}/cycles")
                 if item["status"] == "ACTIVE")
    source = named(request(f"/api/farms/{farm['id']}/sources"), "Dev Sensor Simulator")

    message_id = "integration-" + uuid.uuid4().hex
    payload = {
        "sourceId": source["id"], "zoneId": zone["id"], "messageId": message_id,
        "observedAt": datetime.now(timezone.utc).isoformat(),
        "metric": "air_temperature", "value": 26.5, "unit": "degC",
    }
    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2)
    client.connect("127.0.0.1", int(setting("MQTT_PORT", "1883")), keepalive=30)
    client.loop_start()
    try:
        info = client.publish(setting("VIFARM_MQTT_TOPIC", "vifarm/observations"),
                              json.dumps(payload), qos=1)
        info.wait_for_publish(timeout=10)
        assert info.is_published(), "MQTT message was not acknowledged"
    finally:
        client.loop_stop()
        client.disconnect()
    observation = wait_for_observation(zone["id"], message_id)
    assert observation["qualityStatus"] == "VALID" and float(observation["value"]) == 26.5
    print("MQTT -> Core -> PostgreSQL -> observation API: PASS")

    assessment = request(f"/api/cycles/{cycle['id']}/assessments", "POST",
                         json.dumps({"hazardType": "HEAT_STRESS"}).encode(), "application/json")
    history = request(f"/api/cycles/{cycle['id']}/assessments?hazardType=HEAT_STRESS")
    assert any(item["id"] == assessment["id"] for item in history)
    print(f"Risk assessment -> PostgreSQL -> history API: PASS ({assessment['status']})")

    if "--full-risk" in sys.argv:
        run_id = "smoke-" + uuid.uuid4().hex[:8]
        simulator_env = os.environ.copy()
        simulator_env.update({
            "VIFARM_DEV_EMAIL": EMAIL,
            "VIFARM_DEV_PASSWORD": PASSWORD,
        })
        scenario = ROOT / "services/iot-gateway/scenarios/dev_heat_stress_72h.xlsx"
        completed = subprocess.run(
            [sys.executable, str(ROOT / "services/iot-gateway/simulator.py"),
             str(scenario), "--shift-to-now", "--run-id", run_id],
            cwd=ROOT, env=simulator_env, capture_output=True, text=True, check=True)
        assert "Sent 73 observations" in completed.stdout, completed.stdout[-300:]
        for _ in range(30):
            rows = request(f"/api/zones/{zone['id']}/observations"
                           "?metric=air_temperature&limit=5000")
            if sum(row["messageId"].endswith(run_id) for row in rows) >= 73:
                break
            time.sleep(1)
        else:
            raise AssertionError("Full heat-stress scenario was not persisted")
        full_assessment = request(
            f"/api/cycles/{cycle['id']}/assessments", "POST",
            json.dumps({"hazardType": "HEAT_STRESS"}).encode(), "application/json")
        assert full_assessment["status"] == "SUCCEEDED", full_assessment
        print("72-hour MQTT scenario -> computed risk -> PostgreSQL: PASS")

    image_result = upload_image(cycle["id"])
    images = request(f"/api/zones/{zone['id']}/leaf-images")
    assert any(item["id"] == image_result["id"] for item in images)
    image_bytes = request(f"/api/leaf-images/{image_result['id']}/file")
    assert image_bytes == (ROOT / "apps/web/public/tomato-vines.jpg").read_bytes()
    print("Image upload -> real AI -> PostgreSQL -> image API: PASS")
    print("Web rendering needs a separate browser check; this script verifies its data API.")

    if "--weather" in sys.argv:
        weather = request(f"/api/zones/{zone['id']}/weather/sync", "POST", b"",
                          "application/json")
        assert weather["savedCount"] > 0, weather
        print("Farm coordinates -> Open-Meteo -> PostgreSQL: PASS")


if __name__ == "__main__":
    try:
        main()
    except HTTPError as exc:
        print(f"HTTP {exc.code} from {exc.url}: {exc.read().decode(errors='replace')[:500]}",
              file=sys.stderr)
        raise

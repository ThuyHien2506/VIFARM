"""Build a complete recent-observation demo for the default monitoring zone."""

from datetime import datetime, timedelta, timezone
from pathlib import Path

from openpyxl import Workbook


OUTPUT = Path(__file__).parent / "scenarios" / "dev_monitoring_zone_a_72h.xlsx"
START = datetime(2026, 12, 10, 8, tzinfo=timezone(timedelta(hours=7)))
HEADERS = ("farm_name", "zone_name", "source_name", "message_id",
           "observed_at", "metric", "value", "unit", "channel_key")


def main():
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Observations"
    sheet.append(HEADERS)
    for hour in range(73):
        at = START + timedelta(hours=hour)
        daytime = 7 <= at.hour < 18
        humidity = 78 if daytime else 94
        temperature = 28 if daytime else 21
        rainfall = 1.4 if at.hour in (4, 5) and hour > 24 else 0.0
        shallow_vwc = round(0.125 - hour * 0.00025 + (0.012 if hour >= 55 else 0), 4)
        deep_vwc = round(0.135 - hour * 0.00015 + (0.007 if hour >= 55 else 0), 4)
        readings = (
            ("air_temperature", temperature, "degC", "dev-zone-a-air_temperature"),
            ("relative_humidity", humidity, "percent", "dev-zone-a-relative_humidity"),
            ("rainfall_1h", rainfall, "mm", "dev-zone-a-rainfall_1h"),
            ("soil_moisture", shallow_vwc, "m3/m3", "soil-10cm"),
            ("soil_moisture", deep_vwc, "m3/m3", "soil-40cm"),
            ("wind_speed", 10 if daytime else 5, "km/h", "dev-zone-a-wind_speed"),
        )
        for metric, value, unit, channel in readings:
            sheet.append(("ViFarm Dev Farm", "Dev Zone A", "Dev Sensor Simulator",
                          f"monitor-a-{hour}-{metric}-{channel or 'main'}", at.isoformat(),
                          metric, value, unit, channel))
    workbook.save(OUTPUT)
    print(f"Wrote {OUTPUT.name}: {sheet.max_row - 1} observations")


if __name__ == "__main__":
    main()

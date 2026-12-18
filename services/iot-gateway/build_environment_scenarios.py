"""Build hourly observed weather inputs for disease model integration."""

from datetime import datetime, timedelta, timezone
from pathlib import Path

from openpyxl import Workbook, load_workbook


SCENARIOS = Path(__file__).parent / "scenarios"
FARM = "ViFarm Dev Farm"
ZONE = "Khu C"
SOURCE = "Dev Sensor Simulator"
LEAF_CHANNEL = "khu-c-leaf-wetness"
START = datetime(2026, 12, 10, 8, tzinfo=timezone(timedelta(hours=7)))
HEADERS = ("farm_name", "zone_name", "source_name", "message_id",
           "observed_at", "metric", "value", "unit", "channel_key")


def write_observations(path, hours, include_leaf, bacterial=False,
                       include_rh=True, partial_leaf=False):
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Observations"
    sheet.append(HEADERS)
    for index in range(hours + 1):
        at = (START + timedelta(hours=index)).isoformat()
        hour = index % 24
        wet = (bacterial and index > hours - 24) or (not bacterial and hour < 12)
        temperature = 27 if bacterial else (24 if hour < 12 else 29)
        humidity = 94 if wet else 72
        readings = [
            ("air_temperature", temperature, "degC", "khu-c-air_temperature"),
            ("rainfall_1h", 2.0 if wet and hour == 0 else 0.0, "mm", "khu-c-rainfall_1h"),
        ]
        if include_rh:
            readings.append(("relative_humidity", humidity, "percent", "khu-c-relative_humidity"))
        if include_leaf and (not partial_leaf or index % 2 == 0):
            readings.append(("leaf_wetness_1h", 60 if wet else 0, "min", LEAF_CHANNEL))
        if index % 6 == 0:
            readings.append(("wind_speed", 12, "km/h", "khu-c-wind_speed"))
        for metric, value, unit, channel in readings:
            sheet.append((FARM, ZONE, SOURCE, f"{path.stem}-{index}-{metric}",
                          at, metric, value, unit, channel))
    workbook.save(path)


def add_unit_cases():
    path = SCENARIOS / "dev_observations_units.xlsx"
    workbook = load_workbook(path)
    sheet = workbook["UnitCases"]
    existing = {sheet.cell(row, 1).value for row in range(2, sheet.max_row + 1)}
    cases = (
        ("UC-10", "leaf_wetness_1h", 0.5, "h", 30, "min", "ACCEPT", "Half an hour wet"),
        ("UC-11", "leaf_wetness_1h", 61, "min", None, None, "REJECT", "More than one hour wet"),
        ("UC-12", "rainfall_1h", 0.2, "cm", 2, "mm", "ACCEPT", "Centimeters to millimeters"),
        ("UC-13", "rainfall_1h", -1, "mm", None, None, "REJECT", "Negative rain"),
        ("UC-14", "wind_speed", 5, "m/s", 18, "km/h", "ACCEPT", "Meters per second to km/h"),
        ("UC-15", "wind_speed", -2, "km/h", None, None, "REJECT", "Negative wind speed"),
    )
    for case in cases:
        if case[0] not in existing:
            sheet.append(case)
    workbook.save(path)


if __name__ == "__main__":
    write_observations(SCENARIOS / "dev_disease_environment_7d.xlsx", 168, include_leaf=True)
    write_observations(SCENARIOS / "dev_disease_missing_leaf_7d.xlsx", 168, include_leaf=False)
    write_observations(SCENARIOS / "dev_disease_partial_leaf_7d.xlsx", 168,
                       include_leaf=True, partial_leaf=True)
    write_observations(SCENARIOS / "dev_disease_missing_leaf_and_rh_7d.xlsx", 168,
                       include_leaf=False, include_rh=False)
    write_observations(SCENARIOS / "dev_bacterial_spot_48h.xlsx", 48, include_leaf=True, bacterial=True)
    write_observations(SCENARIOS / "dev_bacterial_spot_estimated_48h.xlsx",
                       48, include_leaf=False, bacterial=True)
    add_unit_cases()

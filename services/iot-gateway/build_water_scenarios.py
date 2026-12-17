"""Add channel metadata to existing demo workbooks and build water deficit cases."""

from datetime import datetime, timedelta, timezone
from pathlib import Path

from openpyxl import Workbook, load_workbook


SCENARIOS = Path(__file__).parent / "scenarios"
ZONE = ("ViFarm Dev Farm", "Khu C", "Dev Sensor Simulator")
CHANNELS = ("khu-c-soil-10cm", "khu-c-soil-40cm")
TZ = timezone(timedelta(hours=7))


def add_channel_column(path):
    workbook = load_workbook(path)
    sheet = workbook["Observations"]
    if sheet.cell(1, 9).value != "channel_key":
        sheet.cell(1, 9, "channel_key")
    for row in range(2, sheet.max_row + 1):
        if sheet.cell(row, 6).value == "soil_moisture" and not sheet.cell(row, 9).value:
            sheet.cell(row, 9, "soil-10cm")
    workbook.save(path)


def write_water_cycle(path, include_deep):
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Observations"
    sheet.append(("farm_name", "zone_name", "source_name", "message_id",
                  "observed_at", "metric", "value", "unit", "channel_key"))
    start = datetime(2026, 12, 17, 8, tzinfo=TZ)
    zone = ZONE if include_deep else (ZONE[0], "Khu B", ZONE[2])
    for hour, phase, shallow, deep in ((0, "dry", 0.09, 0.10),
                                        (1, "watered", 0.13, 0.14)):
        values = tuple(zip(CHANNELS, (shallow, deep))) if include_deep else (("khu-b-soil-10cm", shallow),)
        for channel, value in values:
            sheet.append((*zone, f"water-{phase}-{channel}",
                          (start + timedelta(hours=hour)).isoformat(),
                          "soil_moisture", value, "m3/m3", channel))
    workbook.save(path)


def write_water_edge_case(path, shallow_age_hours, shallow_vwc, deep_vwc):
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Observations"
    sheet.append(("farm_name", "zone_name", "source_name", "message_id",
                  "observed_at", "metric", "value", "unit", "channel_key"))
    now = datetime(2026, 12, 17, 15, tzinfo=TZ)
    case = path.stem.removeprefix("dev_water_deficit_")
    for channel, age, value in ((CHANNELS[0], shallow_age_hours, shallow_vwc),
                                (CHANNELS[1], 0, deep_vwc)):
        sheet.append((*ZONE, f"water-{case}-{channel}",
                      (now - timedelta(hours=age)).isoformat(),
                      "soil_moisture", value, "m3/m3", channel))
    workbook.save(path)


def write_water_phase(path, shallow_vwc, deep_vwc):
    workbook = Workbook()
    sheet = workbook.active
    sheet.title = "Observations"
    sheet.append(("farm_name", "zone_name", "source_name", "message_id",
                  "observed_at", "metric", "value", "unit", "channel_key"))
    at = datetime(2026, 12, 17, 8, tzinfo=TZ).isoformat()
    phase = path.stem.removeprefix("dev_water_deficit_")
    for channel, value in zip(CHANNELS, (shallow_vwc, deep_vwc)):
        sheet.append((*ZONE, f"water-{phase}-{channel}", at,
                      "soil_moisture", value, "m3/m3", channel))
    workbook.save(path)


if __name__ == "__main__":
    for workbook_path in SCENARIOS.glob("*.xlsx"):
        add_channel_column(workbook_path)
    write_water_cycle(SCENARIOS / "dev_water_deficit_cycle.xlsx", include_deep=True)
    write_water_phase(SCENARIOS / "dev_water_deficit_dry.xlsx", 0.09, 0.10)
    write_water_phase(SCENARIOS / "dev_water_deficit_watered.xlsx", 0.13, 0.14)
    write_water_cycle(SCENARIOS / "dev_water_deficit_missing_layer.xlsx", include_deep=False)
    write_water_edge_case(SCENARIOS / "dev_water_deficit_stale_layer.xlsx",
                          shallow_age_hours=7, shallow_vwc=0.11, deep_vwc=0.11)
    write_water_edge_case(SCENARIOS / "dev_water_deficit_outside_model.xlsx",
                          shallow_age_hours=0, shallow_vwc=0.16, deep_vwc=0.11)

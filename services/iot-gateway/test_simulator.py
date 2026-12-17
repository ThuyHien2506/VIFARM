"""Check the unit cases in the scenario workbook against the gateway converter."""

import unittest
from tempfile import TemporaryDirectory
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from pathlib import Path

import openpyxl

from simulator import normalize, prepare_run, read_rows, shift_rows_to_now


WORKBOOK = Path(__file__).parent / "scenarios" / "dev_observations_units.xlsx"
HEAT_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_72h.xlsx"
INSUFFICIENT_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_insufficient.xlsx"
COLD_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_cold_72h.xlsx"
SAFE_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_safe_72h.xlsx"
WATER_CYCLE_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_cycle.xlsx"
WATER_MISSING_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_missing_layer.xlsx"
WATER_STALE_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_stale_layer.xlsx"
WATER_OUTSIDE_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_outside_model.xlsx"
WATER_DRY_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_dry.xlsx"
WATER_WATERED_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_water_deficit_watered.xlsx"
DISEASE_7D_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_disease_environment_7d.xlsx"
DISEASE_MISSING_LEAF_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_disease_missing_leaf_7d.xlsx"
DISEASE_PARTIAL_LEAF_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_disease_partial_leaf_7d.xlsx"
DISEASE_MISSING_BOTH_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_disease_missing_leaf_and_rh_7d.xlsx"
BACTERIAL_48H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_bacterial_spot_48h.xlsx"
BACTERIAL_ESTIMATED_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_bacterial_spot_estimated_48h.xlsx"


class SimulatorContractTest(unittest.TestCase):
    def test_runnable_observations_use_canonical_units(self):
        rows = list(read_rows(WORKBOOK))
        self.assertEqual(6, len(rows))
        for _, row in rows:
            self.assertIn(row["unit"], ("degC", "percent", "m3/m3"))
        self.assertEqual("30", rows[1][1]["value"])
        self.assertEqual("0.24", rows[5][1]["value"])
        self.assertEqual("soil-10cm", rows[5][1]["channel_key"])

    def test_unit_case_matrix(self):
        workbook = openpyxl.load_workbook(WORKBOOK, read_only=True, data_only=True)
        try:
            cases = list(workbook["UnitCases"].values)[1:]
            self.assertEqual(15, len(cases))
            for case_id, metric, raw_value, raw_unit, expected_value, expected_unit, outcome, _ in cases:
                with self.subTest(case_id=case_id):
                    if outcome == "REJECT":
                        with self.assertRaises(ValueError):
                            normalize(metric, raw_value, raw_unit)
                    else:
                        value, unit = normalize(metric, raw_value, raw_unit)
                        self.assertEqual(Decimal(str(expected_value)), value)
                        self.assertEqual(expected_unit, unit)
        finally:
            workbook.close()

    def test_heat_stress_72h_scenario_and_shift_to_now(self):
        rows = list(read_rows(HEAT_72H_WORKBOOK))
        self.assertEqual(73, len(rows))
        ref_now = datetime(2026, 12, 16, 12, 0, tzinfo=timezone(timedelta(hours=7)))
        shifted = shift_rows_to_now(rows, reference_now=ref_now)
        times = [datetime.fromisoformat(row["observed_at"]) for _, row in shifted]
        self.assertEqual(ref_now, max(times))
        self.assertEqual(ref_now - timedelta(hours=72), min(times))

    def test_additional_heat_stress_scenarios(self):
        self.assertEqual(12, len(list(read_rows(INSUFFICIENT_WORKBOOK))))
        self.assertEqual(73, len(list(read_rows(COLD_72H_WORKBOOK))))
        self.assertEqual(73, len(list(read_rows(SAFE_72H_WORKBOOK))))

    def test_water_deficit_scenarios(self):
        rows = list(read_rows(WATER_CYCLE_WORKBOOK))
        self.assertEqual(4, len(rows))
        self.assertEqual({"khu-c-soil-10cm", "khu-c-soil-40cm"},
                         {row["channel_key"] for _, row in rows})
        self.assertLess(Decimal(rows[0][1]["value"]), Decimal(rows[2][1]["value"]))
        self.assertEqual(2, len(list(read_rows(WATER_MISSING_WORKBOOK))))
        stale = list(read_rows(WATER_STALE_WORKBOOK))
        times = [datetime.fromisoformat(row["observed_at"]) for _, row in stale]
        self.assertEqual(timedelta(hours=7), max(times) - min(times))
        self.assertEqual("khu-c-soil-10cm", stale[0][1]["channel_key"])
        self.assertEqual(min(times), datetime.fromisoformat(stale[0][1]["observed_at"]))
        outside = list(read_rows(WATER_OUTSIDE_WORKBOOK))
        self.assertTrue(any(Decimal(row["value"]) > Decimal("0.15") for _, row in outside))
        dry = list(read_rows(WATER_DRY_WORKBOOK))
        watered = list(read_rows(WATER_WATERED_WORKBOOK))
        self.assertEqual(2, len(dry))
        self.assertEqual(2, len(watered))
        self.assertTrue(all(Decimal(a[1]["value"]) < Decimal(b[1]["value"])
                            for a, b in zip(dry, watered)))

    def test_shifted_replay_uses_fresh_message_ids(self):
        rows = list(read_rows(WATER_CYCLE_WORKBOOK))
        first, first_id = prepare_run(rows, "first")
        second, second_id = prepare_run(rows, "second")
        self.assertNotEqual(first_id, second_id)
        self.assertEqual("water-dry-khu-c-soil-10cm-first", first[0][1]["message_id"])
        self.assertNotEqual(first[0][1]["message_id"], second[0][1]["message_id"])

    def test_soil_row_requires_a_channel_and_timezone(self):
        with TemporaryDirectory() as directory:
            path = Path(directory) / "invalid.xlsx"
            workbook = openpyxl.Workbook()
            sheet = workbook.active
            sheet.title = "Observations"
            sheet.append(("farm_name", "zone_name", "source_name", "message_id",
                          "observed_at", "metric", "value", "unit", "channel_key"))
            sheet.append(("farm", "zone", "source", "soil-1", "2026-12-17T08:00:00",
                          "soil_moisture", 0.11, "m3/m3", None))
            workbook.save(path)
            with self.assertRaisesRegex(ValueError, "requires channel_key"):
                list(read_rows(path))
            sheet.cell(2, 9, "soil-10cm")
            workbook.save(path)
            with self.assertRaisesRegex(ValueError, "timezone offset"):
                list(read_rows(path))

    def test_disease_inputs_keep_observations_separate_from_forecasts(self):
        rows = list(read_rows(DISEASE_7D_WORKBOOK))
        metrics = {row["metric"] for _, row in rows}
        self.assertEqual({"air_temperature", "relative_humidity", "rainfall_1h",
                          "leaf_wetness_1h", "wind_speed"}, metrics)
        self.assertTrue(all(row["channel_key"] == "khu-c-leaf-wetness"
                            for _, row in rows if row["metric"] == "leaf_wetness_1h"))
        self.assertEqual(169, sum(row["metric"] == "leaf_wetness_1h" for _, row in rows))
        self.assertFalse(any(row["metric"] == "leaf_wetness_1h"
                             for _, row in read_rows(DISEASE_MISSING_LEAF_WORKBOOK)))
        self.assertEqual(169, sum(row["metric"] == "relative_humidity"
                                  for _, row in read_rows(DISEASE_MISSING_LEAF_WORKBOOK)))
        self.assertEqual(85, sum(row["metric"] == "leaf_wetness_1h"
                                 for _, row in read_rows(DISEASE_PARTIAL_LEAF_WORKBOOK)))
        self.assertFalse(any(row["metric"] in {"leaf_wetness_1h", "relative_humidity"}
                             for _, row in read_rows(DISEASE_MISSING_BOTH_WORKBOOK)))
        self.assertFalse(any(row["metric"] == "leaf_wetness_1h"
                             for _, row in read_rows(BACTERIAL_ESTIMATED_WORKBOOK)))
        bacterial_rows = [row for _, row in read_rows(BACTERIAL_48H_WORKBOOK)
                          if row["metric"] == "leaf_wetness_1h"]
        self.assertEqual(49, len(bacterial_rows))
        self.assertEqual(24, sum(row["value"] == "60" for row in bacterial_rows))
        ref_now = datetime(2026, 12, 17, 15, 47, tzinfo=timezone(timedelta(hours=7)))
        shifted = shift_rows_to_now(rows, reference_now=ref_now)
        latest = max(datetime.fromisoformat(row["observed_at"]) for _, row in shifted)
        self.assertEqual(ref_now.replace(minute=0, second=0), latest)


if __name__ == "__main__":
    unittest.main()

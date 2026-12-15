"""Check the unit cases in the scenario workbook against the gateway converter."""

import unittest
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from pathlib import Path

import openpyxl

from simulator import normalize, read_rows, shift_rows_to_now


WORKBOOK = Path(__file__).parent / "scenarios" / "dev_observations_units.xlsx"
HEAT_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_72h.xlsx"
INSUFFICIENT_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_insufficient.xlsx"
COLD_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_cold_72h.xlsx"
SAFE_72H_WORKBOOK = Path(__file__).parent / "scenarios" / "dev_heat_stress_safe_72h.xlsx"


class SimulatorContractTest(unittest.TestCase):
    def test_runnable_observations_use_canonical_units(self):
        rows = list(read_rows(WORKBOOK))
        self.assertEqual(6, len(rows))
        for _, row in rows:
            self.assertIn(row["unit"], ("degC", "percent", "m3/m3"))
        self.assertEqual("30", rows[1][1]["value"])
        self.assertEqual("0.24", rows[5][1]["value"])

    def test_unit_case_matrix(self):
        workbook = openpyxl.load_workbook(WORKBOOK, read_only=True, data_only=True)
        try:
            cases = list(workbook["UnitCases"].values)[1:]
            self.assertEqual(9, len(cases))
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


if __name__ == "__main__":
    unittest.main()

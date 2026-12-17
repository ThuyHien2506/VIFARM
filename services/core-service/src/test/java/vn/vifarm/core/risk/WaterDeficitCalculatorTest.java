package vn.vifarm.core.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WaterDeficitCalculatorTest {
    private static WaterDeficitCalculator.Layer layer(double from, double to, Double vwc) {
        return new WaterDeficitCalculator.Layer(from, to, 0.15, 0.07, vwc,
            vwc == null ? null : "observation", "channel", "demo reference", null);
    }

    @Test
    void riskFallsAfterARecordedIrrigation() {
        var dry = WaterDeficitCalculator.evaluate(0.8, "MID_SEASON",
            List.of(layer(0, 0.2, 0.09), layer(0.2, 0.8, 0.09)), Map.of());
        var wet = WaterDeficitCalculator.evaluate(0.8, "MID_SEASON",
            List.of(layer(0, 0.2, 0.13), layer(0.2, 0.8, 0.13)), Map.of());
        assertEquals("SUCCEEDED", dry.status());
        assertEquals("0.58333", dry.hazardIndex().toPlainString());
        assertEquals("0.00000", wet.hazardIndex().toPlainString());
        assertTrue(dry.riskIndex().compareTo(wet.riskIndex()) > 0);
    }

    @Test
    void missingDeepSensorDoesNotBecomeZeroWaterContent() {
        var output = WaterDeficitCalculator.evaluate(0.8, "MID_SEASON",
            List.of(layer(0, 0.2, 0.09), layer(0.2, 0.8, null)), Map.of());
        assertEquals("INSUFFICIENT_DATA", output.status());
        assertNull(output.hazardIndex());
        assertTrue(output.missingReasons().stream().anyMatch(r -> r.startsWith("MISSING_VWC")));
    }

    @Test
    void rootGrowthAddsTheDeepLayerToCoverage() {
        LocalDate start = LocalDate.of(2026, 10, 1);
        assertEquals(0.2, WaterDeficitCalculator.rootDepthM(start, start.plusDays(15)), 0.00001);
        assertEquals(0.8, WaterDeficitCalculator.rootDepthM(start, start.plusDays(55)), 0.00001);
        var young = WaterDeficitCalculator.evaluate(0.2, "INITIAL",
            List.of(layer(0, 0.2, 0.11)), Map.of());
        var mature = WaterDeficitCalculator.evaluate(0.8, "MID_SEASON",
            List.of(layer(0, 0.2, 0.11)), Map.of());
        assertEquals("SUCCEEDED", young.status());
        assertEquals("INSUFFICIENT_DATA", mature.status());
    }
}

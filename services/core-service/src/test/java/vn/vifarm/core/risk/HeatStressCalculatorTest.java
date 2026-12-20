package vn.vifarm.core.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class HeatStressCalculatorTest {
    private static final Instant AS_OF = Instant.parse("2026-12-16T00:00:00Z");
    private static final Map<String, Double> IMPACTS = Map.of(
        "INITIAL", 0.50, "DEVELOPMENT", 0.70, "MID_SEASON", 0.90);

    @Test
    void returnsInsufficientDataWhenNoObservationsExist() {
        HeatStressCalculator.EvaluationOutput out =
            HeatStressCalculator.evaluate(AS_OF, "MID_SEASON", List.of(), IMPACTS);

        assertEquals("INSUFFICIENT_DATA", out.status());
        assertNull(out.hazardIndex());
        assertNull(out.impactIndex());
        assertNull(out.riskIndex());
        assertNull(out.riskLevel());
        assertEquals(List.of("NO_TEMPERATURE_OBSERVATIONS"), out.missingReasons());
    }

    @Test
    void returnsInsufficientDataWhenCoverageIsBelowThreshold() {
        List<HeatStressCalculator.TemperatureSample> sparse = new ArrayList<>();
        for (int h = 0; h < 10; h++) {
            sparse.add(new HeatStressCalculator.TemperatureSample(
                "obs-" + h, AS_OF.minus(Duration.ofHours(h)), 37.0));
        }
        HeatStressCalculator.EvaluationOutput out =
            HeatStressCalculator.evaluate(AS_OF, "MID_SEASON", sparse, IMPACTS);

        assertEquals("INSUFFICIENT_DATA", out.status());
        assertNull(out.riskIndex());
        assertEquals(List.of("TEMPERATURE_COVERAGE_BELOW_THRESHOLD"), out.missingReasons());
    }

    @Test
    void computesHotHeatStressAndRiskForFull72HourWindow() {
        List<HeatStressCalculator.TemperatureSample> samples = new ArrayList<>();
        for (int h = 0; h <= 72; h++) {
            double temp = h < 10 ? 37.0 : 25.0;
            samples.add(new HeatStressCalculator.TemperatureSample(
                "obs-" + h, AS_OF.minus(Duration.ofHours(72 - h)), temp));
        }
        HeatStressCalculator.EvaluationOutput out =
            HeatStressCalculator.evaluate(AS_OF, "MID_SEASON", samples, IMPACTS);

        assertEquals("SUCCEEDED", out.status());
        assertEquals("HOT", out.trace().get("dominantBranch"));
        assertTrue(out.hazardIndex().compareTo(BigDecimal.ZERO) > 0);
        assertEquals(0, new BigDecimal("0.90000").compareTo(out.impactIndex()));
        BigDecimal expectedRisk = out.hazardIndex().multiply(out.impactIndex())
            .setScale(5, java.math.RoundingMode.HALF_UP);
        assertEquals(0, expectedRisk.compareTo(out.riskIndex()));
    }

    @Test
    void computesColdStressDominantBranch() {
        List<HeatStressCalculator.TemperatureSample> samples = new ArrayList<>();
        for (int h = 0; h <= 72; h++) {
            double temp = h < 12 ? 12.0 : 22.0;
            samples.add(new HeatStressCalculator.TemperatureSample(
                "obs-" + h, AS_OF.minus(Duration.ofHours(72 - h)), temp));
        }
        HeatStressCalculator.EvaluationOutput out =
            HeatStressCalculator.evaluate(AS_OF, "INITIAL", samples, IMPACTS);

        assertEquals("SUCCEEDED", out.status());
        assertEquals("COLD", out.trace().get("dominantBranch"));
        assertEquals(0, new BigDecimal("0.50000").compareTo(out.impactIndex()));
        assertTrue(out.riskIndex().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    void returnsZeroRiskOnlyWhenFull72HoursStayWithinSafeRange() {
        List<HeatStressCalculator.TemperatureSample> samples = new ArrayList<>();
        for (int h = 0; h <= 72; h++) {
            samples.add(new HeatStressCalculator.TemperatureSample(
                "obs-" + h, AS_OF.minus(Duration.ofHours(72 - h)), 24.0));
        }
        HeatStressCalculator.EvaluationOutput out =
            HeatStressCalculator.evaluate(AS_OF, "DEVELOPMENT", samples, IMPACTS);

        assertEquals("SUCCEEDED", out.status());
        assertEquals("NONE", out.trace().get("dominantBranch"));
        assertEquals(0, BigDecimal.ZERO.compareTo(out.hazardIndex()));
        assertEquals(0, BigDecimal.ZERO.compareTo(out.riskIndex()));
        assertEquals("LOW", out.riskLevel());
    }
}

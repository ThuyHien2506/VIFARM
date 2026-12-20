package vn.vifarm.core.risk;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DiseaseRiskCalculatorTest {
    private static final Instant END = Instant.parse("2026-12-17T12:00:00Z");
    private static final Map<String, Double> IMPACTS = Map.of("MID_SEASON", 0.90, "INITIAL", 0.50);

    private static List<DiseaseRiskCalculator.EnvPoint> hours(int count, double temp,
                                                               double rh, double wetMinutes) {
        List<DiseaseRiskCalculator.EnvPoint> result = new ArrayList<>();
        for (int i = count; i > 0; i--) {
            result.add(new DiseaseRiskCalculator.EnvPoint(
                END.minus(i - 1, ChronoUnit.HOURS), temp, rh, wetMinutes, null));
        }
        return result;
    }

    @Test
    void tomcastAndWallinFollowLookupBoundaries() {
        assertEquals(4, DiseaseRiskCalculator.tomcastDsv(23, 21));
        assertEquals(2, DiseaseRiskCalculator.tomcastDsv(23, 12));
        assertEquals(0, DiseaseRiskCalculator.tomcastDsv(23, 2));
        assertEquals(4, DiseaseRiskCalculator.wallinSv(20, 19));
        assertEquals(0, DiseaseRiskCalculator.wallinSv(20, 9));
        assertNull(DiseaseRiskCalculator.wallinSv(30, 20));
    }

    @Test
    void sevenCompletePeriodsProduceS7AndMissingHourDoesNotBecomeZero() {
        var complete = hours(168, 23, 95, 60);
        var output = DiseaseRiskCalculator.evaluate(
            "EARLY_BLIGHT", "MID_SEASON", END, complete, List.of(), IMPACTS);
        assertEquals("SUCCEEDED", output.status());
        assertEquals(28, output.trace().get("s7"));
        assertEquals("HIGH", output.trace().get("environmentLevel"));
        assertEquals(0, output.hazardIndex().compareTo(new java.math.BigDecimal("0.85000")));
        complete.remove(4);
        var missing = DiseaseRiskCalculator.evaluate(
            "EARLY_BLIGHT", "MID_SEASON", END, complete, List.of(), IMPACTS);
        assertEquals("INSUFFICIENT_DATA", missing.status());
        assertNull(missing.hazardIndex());
    }

    @Test
    void selectsStrongestCompatibleImageNotNewestImage() {
        var points = hours(168, 20, 95, 60);
        var images = List.of(
            new DiseaseRiskCalculator.ImageEvidence("strong", END.minus(20, ChronoUnit.HOURS),
                DiseaseRiskCalculator.LR_MODEL_VERSION, "late_blight", 0.9),
            new DiseaseRiskCalculator.ImageEvidence("newer", END.minus(1, ChronoUnit.HOURS),
                DiseaseRiskCalculator.LR_MODEL_VERSION, "late_blight", 0.5),
            new DiseaseRiskCalculator.ImageEvidence("wrong-model", END,
                "convnext_base-dev-fallback", "late_blight", 0.99));
        var output = DiseaseRiskCalculator.evaluate(
            "LATE_BLIGHT", "MID_SEASON", END, points, images, IMPACTS);
        assertEquals("strong", output.trace().get("imageId"));
        assertEquals(true, output.trace().get("imageUsed"));
    }

    @Test
    void bacterialSpotUsesLongestWetRunWithoutImage() {
        var points = hours(48, 26, 80, 60);
        var output = DiseaseRiskCalculator.evaluate(
            "BACTERIAL_SPOT", "MID_SEASON", END, points, List.of(
                new DiseaseRiskCalculator.ImageEvidence("unused", END,
                    DiseaseRiskCalculator.LR_MODEL_VERSION, "bacterial_spot", 0.99)), IMPACTS);
        assertEquals("SUCCEEDED", output.status());
        assertEquals(48, output.trace().get("longestWetHours"));
        assertEquals(false, output.trace().get("imageUsed"));
        assertEquals(0, output.hazardIndex().compareTo(new java.math.BigDecimal("0.85000")));
    }

    @Test
    void bacterialSpotNeedsAllHoursAndDoesNotTreatMissingRainAsZero() {
        var points = hours(48, 25, 80, 0);
        for (int i = 10; i < 17; i++) {
            var old = points.get(i);
            points.set(i, new DiseaseRiskCalculator.EnvPoint(
                old.observedAt(), old.tempDegC(), old.humidityPct(), 60.0, null));
        }
        var medium = DiseaseRiskCalculator.evaluate(
            "BACTERIAL_SPOT", "INITIAL", END, points, List.of(), IMPACTS);
        assertEquals("MEDIUM", medium.trace().get("environmentLevel"));
        assertNull(medium.trace().get("rainfallMm"));
        points.remove(0);
        var missing = DiseaseRiskCalculator.evaluate(
            "BACTERIAL_SPOT", "INITIAL", END, points, List.of(), IMPACTS);
        assertEquals("INSUFFICIENT_DATA", missing.status());
    }

    @Test
    void estimatesLeafWetnessFromOnSiteRhAndPrefersMeasuredValues() {
        var points = hours(168, 23, 95, 60);
        for (int i = 0; i < points.size(); i++) {
            var old = points.get(i);
            points.set(i, new DiseaseRiskCalculator.EnvPoint(
                old.observedAt(), 23.0, 95.0, null, null));
        }
        var estimated = DiseaseRiskCalculator.evaluate(
            "EARLY_BLIGHT", "INITIAL", END, points, List.of(), IMPACTS);
        assertEquals("SUCCEEDED", estimated.status());
        assertEquals("ESTIMATED_RH90", estimated.trace().get("leafWetnessMethod"));
        assertEquals(168L, estimated.trace().get("estimatedLeafWetHours"));
        var first = points.get(0);
        points.set(0, new DiseaseRiskCalculator.EnvPoint(
            first.observedAt(), 23.0, 95.0, 0.0, null));
        var mixed = DiseaseRiskCalculator.evaluate(
            "EARLY_BLIGHT", "INITIAL", END, points, List.of(), IMPACTS);
        assertEquals("MIXED", mixed.trace().get("leafWetnessMethod"));
        assertEquals(167L, mixed.trace().get("estimatedLeafWetHours"));
        points.set(0, new DiseaseRiskCalculator.EnvPoint(
            first.observedAt(), 23.0, null, null, null));
        var insufficient = DiseaseRiskCalculator.evaluate(
            "EARLY_BLIGHT", "INITIAL", END, points, List.of(), IMPACTS);
        assertEquals("INSUFFICIENT_DATA", insufficient.status());
        assertTrue(insufficient.missingReasons().contains("MISSING_LEAF_WETNESS_HOUR"));
    }

    @Test
    void retainsCompatibleImageWhenEnvironmentIsIncomplete() {
        var points = hours(168, 20, 95, 60);
        points.remove(0);
        var output = DiseaseRiskCalculator.evaluate("LATE_BLIGHT", "MID_SEASON", END,
            points, List.of(new DiseaseRiskCalculator.ImageEvidence("image-1", END,
                DiseaseRiskCalculator.LR_MODEL_VERSION, "late_blight", 0.84)), IMPACTS);
        assertEquals("INSUFFICIENT_DATA", output.status());
        assertEquals("image-1", output.trace().get("candidateImageId"));
        assertNull(output.hazardIndex());
    }

    @Test
    void seasonTotalRequiresCompletePeriodsAndImpactRequiresMatrixEntry() {
        var points = hours(168, 23, 95, 60);
        var season = DiseaseRiskCalculator.seasonTotals("EARLY_BLIGHT", END,
            END.minus(168, ChronoUnit.HOURS), points);
        assertEquals(28, season.get("seasonTotal"));
        points.remove(0);
        var incomplete = DiseaseRiskCalculator.seasonTotals("EARLY_BLIGHT", END,
            END.minus(168, ChronoUnit.HOURS), points);
        assertNull(incomplete.get("seasonTotal"));
        assertEquals(false, incomplete.get("seasonComplete"));
        var noImpact = DiseaseRiskCalculator.evaluate("EARLY_BLIGHT", "MID_SEASON", END,
            hours(168, 23, 95, 60), List.of(), Map.of());
        assertEquals("INSUFFICIENT_DATA", noImpact.status());
        assertTrue(noImpact.missingReasons().contains("MISSING_IMPACT_CONFIGURATION"));
    }
}

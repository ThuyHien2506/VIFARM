package vn.vifarm.core.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class HeatStressCalculator {
    static final String HAZARD_TYPE = "HEAT_STRESS";
    static final String CONFIG_VERSION = "heat-v1";
    static final double T_HIGH_C = 35.0;
    static final double T_LOW_C = 15.0;
    static final int WINDOW_HOURS = 72;
    static final double MIN_COVERAGE_RATIO = 0.75;
    static final double MAX_GAP_HOURS = 6.0;
    static final double HOT_SCALE_DEG_HOURS = 40.0;
    static final double COLD_SCALE_DEG_HOURS = 40.0;

    private static final Map<String, Double> STAGE_IMPACT = Map.of(
        "INITIAL", 0.50,
        "DEVELOPMENT", 0.70,
        "MID_SEASON", 0.90,
        "LATE_SEASON", 0.65
    );

    private HeatStressCalculator() {}

    record TemperatureSample(String id, Instant observedAt, double valueDegC) {}

    record EvaluationOutput(
        String status,
        BigDecimal hazardIndex,
        BigDecimal impactIndex,
        BigDecimal riskIndex,
        String riskLevel,
        List<String> missingReasons,
        Map<String, Object> parameters,
        Map<String, Object> trace
    ) {}

    static EvaluationOutput evaluate(Instant asOf, String growthStage, List<TemperatureSample> samples) {
        return evaluate(asOf, growthStage, samples, STAGE_IMPACT);
    }

    static EvaluationOutput evaluate(Instant asOf, String growthStage,
                                     List<TemperatureSample> samples,
                                     Map<String, Double> stageImpacts) {
        Instant windowStart = asOf.minus(Duration.ofHours(WINDOW_HOURS));
        List<TemperatureSample> ordered = samples.stream()
            .filter(s -> s.observedAt().isAfter(windowStart) && !s.observedAt().isAfter(asOf))
            .sorted(Comparator.comparing(TemperatureSample::observedAt))
            .toList();

        Map<String, Double> effectiveImpacts =
            stageImpacts == null || stageImpacts.isEmpty() ? STAGE_IMPACT : stageImpacts;
        Map<String, Object> params = defaultParameters(growthStage);
        if (ordered.isEmpty()) {
            Map<String, Object> trace = new LinkedHashMap<>();
            trace.put("windowStart", windowStart.toString());
            trace.put("asOf", asOf.toString());
            trace.put("observationCount", 0);
            trace.put("coveredHours", 0.0);
            trace.put("coverageRatio", 0.0);
            return new EvaluationOutput(
                "INSUFFICIENT_DATA", null, null, null, null,
                List.of("NO_TEMPERATURE_OBSERVATIONS"), params, trace);
        }

        double coveredHours = 0.0;
        double dhHot = 0.0;
        double dhCold = 0.0;

        for (int i = 0; i < ordered.size(); i++) {
            TemperatureSample current = ordered.get(i);
            double dtHours;
            if (i == 0) {
                double leadHours = Duration.between(windowStart, current.observedAt()).toMinutes() / 60.0;
                dtHours = leadHours <= MAX_GAP_HOURS ? Math.min(1.0, Math.max(0.0, leadHours)) : 0.0;
                if (dtHours == 0.0 && ordered.size() > 1) {
                    dtHours = 1.0;
                }
            } else {
                double gap = Duration.between(ordered.get(i - 1).observedAt(), current.observedAt()).toMinutes() / 60.0;
                dtHours = gap <= MAX_GAP_HOURS ? gap : 0.0;
            }
            if (dtHours > 0.0) {
                coveredHours += dtHours;
                dhHot += Math.max(0.0, current.valueDegC() - T_HIGH_C) * dtHours;
                dhCold += Math.max(0.0, T_LOW_C - current.valueDegC()) * dtHours;
            }
        }

        double coverageRatio = Math.min(1.0, coveredHours / WINDOW_HOURS);
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("windowStart", windowStart.toString());
        trace.put("asOf", asOf.toString());
        trace.put("observationCount", ordered.size());
        trace.put("coveredHours", round(coveredHours, 2).doubleValue());
        trace.put("coverageRatio", round(coverageRatio, 4).doubleValue());

        if (coverageRatio < MIN_COVERAGE_RATIO) {
            trace.put("requiredCoverageRatio", MIN_COVERAGE_RATIO);
            return new EvaluationOutput(
                "INSUFFICIENT_DATA", null, null, null, null,
                List.of("TEMPERATURE_COVERAGE_BELOW_THRESHOLD"), params, trace);
        }

        double hHot = Math.min(1.0, dhHot / HOT_SCALE_DEG_HOURS);
        double hCold = Math.min(1.0, dhCold / COLD_SCALE_DEG_HOURS);
        double hValue = Math.max(hHot, hCold);
        String dominantBranch = hValue == 0.0 ? "NONE" : (hHot >= hCold ? "HOT" : "COLD");
        double iValue = effectiveImpacts.getOrDefault(growthStage, STAGE_IMPACT.getOrDefault(growthStage, 0.70));
        double rValue = hValue * iValue;

        BigDecimal hScore = round(hValue, 5);
        BigDecimal iScore = round(iValue, 5);
        BigDecimal rScore = round(rValue, 5);
        String riskLevel = classifyRisk(rScore.doubleValue());

        trace.put("dhHot", round(dhHot, 3).doubleValue());
        trace.put("dhCold", round(dhCold, 3).doubleValue());
        trace.put("hHot", round(hHot, 5).doubleValue());
        trace.put("hCold", round(hCold, 5).doubleValue());
        trace.put("dominantBranch", dominantBranch);
        trace.put("growthStage", growthStage);

        return new EvaluationOutput(
            "SUCCEEDED", hScore, iScore, rScore, riskLevel,
            List.of(), params, trace);
    }

    private static Map<String, Object> defaultParameters(String growthStage) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("configVersion", CONFIG_VERSION);
        params.put("tHighC", T_HIGH_C);
        params.put("tLowC", T_LOW_C);
        params.put("windowHours", WINDOW_HOURS);
        params.put("minCoverageRatio", MIN_COVERAGE_RATIO);
        params.put("maxGapHours", MAX_GAP_HOURS);
        params.put("hotScaleDegHours", HOT_SCALE_DEG_HOURS);
        params.put("coldScaleDegHours", COLD_SCALE_DEG_HOURS);
        params.put("growthStage", growthStage);
        return params;
    }

    private static String classifyRisk(double r) {
        if (r >= 0.70) {
            return "HIGH";
        }
        if (r >= 0.30) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private static BigDecimal round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}

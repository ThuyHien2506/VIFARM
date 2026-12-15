package vn.vifarm.core.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class DiseaseRiskCalculator {
    static final String CONFIG_VERSION = "disease-lr-v1";
    static final double CLEAR_THRESHOLD = 0.80;
    static final double SUSPECT_THRESHOLD = 0.30;

    private static final Map<String, String> HAZARD_TO_CLASS = Map.of(
        "YELLOW_LEAF_CURL", "tylcv",
        "LATE_BLIGHT", "late_blight",
        "EARLY_BLIGHT", "early_blight",
        "LEAF_SPOT", "septoria"
    );

    // Exact LR values from Chuong7.tex Table tab:img-lr: [CLEAR, SUSPECT, NONE]
    private static final Map<String, double[]> LR_TABLE = Map.of(
        "YELLOW_LEAF_CURL", new double[] {72.5, 4.26, 0.06},
        "LATE_BLIGHT", new double[] {37.6, 4.58, 0.13},
        "EARLY_BLIGHT", new double[] {16.1, 5.42, 0.32},
        "LEAF_SPOT", new double[] {6.65, 2.03, 0.14}
    );

    private static final Map<String, Double> STAGE_IMPACT = Map.of(
        "INITIAL", 0.50,
        "DEVELOPMENT", 0.70,
        "MID_SEASON", 0.90,
        "LATE_SEASON", 0.65
    );

    private DiseaseRiskCalculator() {}

    static boolean supports(String hazardType) {
        return HAZARD_TO_CLASS.containsKey(hazardType);
    }

    static String aiClassFor(String hazardType) {
        return HAZARD_TO_CLASS.get(hazardType);
    }

    record EnvPoint(Instant observedAt, Double tempDegC, Double humidityPct) {}

    record ImageEvidence(
        String imageId,
        Instant capturedAt,
        String modelVersion,
        String predictedClass,
        double classProb
    ) {}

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

    static EvaluationOutput evaluate(String hazardType, String growthStage, Instant asOf,
                                     List<EnvPoint> envPoints, ImageEvidence image,
                                     Map<String, Double> stageImpacts) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("configVersion", CONFIG_VERSION);
        params.put("clearThreshold", CLEAR_THRESHOLD);
        params.put("suspectThreshold", SUSPECT_THRESHOLD);
        params.put("growthStage", growthStage);

        List<EnvPoint> validEnv = envPoints.stream()
            .filter(p -> p.tempDegC() != null && p.humidityPct() != null)
            .toList();

        if (validEnv.isEmpty()) {
            Map<String, Object> trace = new LinkedHashMap<>();
            trace.put("asOf", asOf.toString());
            trace.put("envCount", 0);
            trace.put("imageUsed", image != null);
            return new EvaluationOutput(
                "INSUFFICIENT_DATA", null, null, null, null,
                List.of("NO_ENV_OBSERVATIONS"), params, trace);
        }

        long favorable = validEnv.stream()
            .filter(p -> isFavorable(hazardType, p.tempDegC(), p.humidityPct()))
            .count();
        double favorableRatio = (double) favorable / validEnv.size();
        double p0 = favorableRatio >= 0.50 ? 0.85 : (favorableRatio >= 0.20 ? 0.50 : 0.15);

        double hValue = p0;
        String evidenceLevel = "NO_IMAGE";
        double lrUsed = 1.0;

        if (image != null) {
            double[] lrs = LR_TABLE.get(hazardType);
            if (image.classProb() >= CLEAR_THRESHOLD) {
                evidenceLevel = "CLEAR";
                lrUsed = lrs[0];
            } else if (image.classProb() >= SUSPECT_THRESHOLD) {
                evidenceLevel = "SUSPECT";
                lrUsed = lrs[1];
            } else {
                evidenceLevel = "NONE";
                lrUsed = lrs[2];
            }
            hValue = (p0 * lrUsed) / (1.0 - p0 + p0 * lrUsed);
        }

        Map<String, Double> effectiveImpacts =
            stageImpacts == null || stageImpacts.isEmpty() ? STAGE_IMPACT : stageImpacts;
        double iValue = effectiveImpacts.getOrDefault(
            growthStage, STAGE_IMPACT.getOrDefault(growthStage, 0.70));
        double rValue = hValue * iValue;

        BigDecimal hScore = round(hValue, 5);
        BigDecimal iScore = round(iValue, 5);
        BigDecimal rScore = round(rValue, 5);
        String riskLevel = rScore.doubleValue() >= 0.60 ? "HIGH"
            : (rScore.doubleValue() >= 0.30 ? "MEDIUM" : "LOW");

        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("asOf", asOf.toString());
        trace.put("envCount", validEnv.size());
        trace.put("favorableCount", favorable);
        trace.put("priorP0", p0);
        trace.put("imageUsed", image != null);
        trace.put("evidenceLevel", evidenceLevel);
        trace.put("lr", lrUsed);
        if (image != null) {
            trace.put("imageId", image.imageId());
            trace.put("imageProb", round(image.classProb(), 4).doubleValue());
            trace.put("modelVersion", image.modelVersion());
        }

        return new EvaluationOutput(
            "SUCCEEDED", hScore, iScore, rScore, riskLevel, List.of(), params, trace);
    }

    private static boolean isFavorable(String hazardType, double tempC, double rhPct) {
        if ("YELLOW_LEAF_CURL".equals(hazardType)) {
            return tempC >= 24.0 && rhPct <= 75.0;
        }
        return rhPct >= 80.0 && tempC >= 15.0 && tempC <= 30.0;
    }

    private static BigDecimal round(double value, int scale) {
        return BigDecimal.valueOf(value).setScale(scale, RoundingMode.HALF_UP);
    }
}

package vn.vifarm.core.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class WaterDeficitCalculator {
    static final String HAZARD_TYPE = "WATER_DEFICIT";
    static final String CONFIG_VERSION = "water-fao56-v1";
    static final int MAX_OBSERVATION_AGE_HOURS = 6;
    static final double P = 0.40;
    static final double INITIAL_ROOT_DEPTH_M = 0.20;
    static final double MAX_ROOT_DEPTH_M = 0.80;

    private WaterDeficitCalculator() {}

    record Layer(double fromM, double toM, double fieldCapacity, double wiltingPoint,
                 Double vwc, String observationId, String channelId,
                 String parameterSource, String sampledAt) {}

    record EvaluationOutput(String status, BigDecimal hazardIndex, BigDecimal impactIndex,
                            BigDecimal riskIndex, String riskLevel, List<String> missingReasons,
                            Map<String, Object> parameters, Map<String, Object> trace) {}

    static double rootDepthM(LocalDate transplantDate, LocalDate assessmentDate) {
        long day = Math.max(0, ChronoUnit.DAYS.between(transplantDate, assessmentDate));
        if (day <= 15) return INITIAL_ROOT_DEPTH_M;
        if (day >= 55) return MAX_ROOT_DEPTH_M;
        return INITIAL_ROOT_DEPTH_M + (MAX_ROOT_DEPTH_M - INITIAL_ROOT_DEPTH_M) * (day - 15) / 40.0;
    }

    static EvaluationOutput evaluate(double rootDepthM, String growthStage,
                                     List<Layer> layers, Map<String, Double> stageImpacts) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("configVersion", CONFIG_VERSION);
        params.put("p", P);
        params.put("rootDepthM", round(rootDepthM, 3));
        params.put("growthStage", growthStage);
        List<Map<String, Object>> layerParams = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        double taw = 0.0;
        double depletion = 0.0;
        double coveredTo = 0.0;

        for (Layer layer : layers.stream().sorted(java.util.Comparator.comparingDouble(Layer::fromM)).toList()) {
            if (layer.fromM() >= rootDepthM) break;
            double end = Math.min(rootDepthM, layer.toM());
            if (layer.fromM() > coveredTo + 0.000001) missing.add("SOIL_LAYER_GAP");
            if (layer.fromM() < coveredTo - 0.000001) missing.add("SOIL_LAYER_OVERLAP");
            double thickness = end - layer.fromM();
            if (thickness <= 0 || layer.fieldCapacity() <= layer.wiltingPoint()) {
                missing.add("INVALID_SOIL_LAYER");
                continue;
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("fromM", layer.fromM());
            detail.put("toM", layer.toM());
            detail.put("fieldCapacity", layer.fieldCapacity());
            detail.put("wiltingPoint", layer.wiltingPoint());
            detail.put("parameterSource", layer.parameterSource());
            detail.put("sampledAt", layer.sampledAt());
            layerParams.add(detail);
            taw += 1000 * (layer.fieldCapacity() - layer.wiltingPoint()) * thickness;
            if (layer.vwc() == null) {
                missing.add("MISSING_VWC_" + layer.fromM());
            } else if (layer.vwc() < layer.wiltingPoint() || layer.vwc() > layer.fieldCapacity()) {
                missing.add("VWC_OUTSIDE_MODEL_RANGE_" + layer.fromM());
            } else {
                depletion += 1000 * (layer.fieldCapacity() - layer.vwc()) * thickness;
            }
            coveredTo = Math.max(coveredTo, end);
        }
        if (coveredTo < rootDepthM - 0.000001) missing.add("SOIL_LAYER_GAP");
        params.put("soilLayers", layerParams);
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("tawMm", round(taw, 3));
        trace.put("rawMm", round(P * taw, 3));
        if (!missing.isEmpty() || taw <= 0) {
            if (taw <= 0) missing.add("INVALID_TAW");
            return new EvaluationOutput("INSUFFICIENT_DATA", null, null, null, null,
                missing.stream().distinct().toList(), params, trace);
        }
        double raw = P * taw;
        double ks = depletion <= raw ? 1.0 : (taw - depletion) / (taw - raw);
        double h = 1.0 - ks;
        Double impactValue = stageImpacts == null ? null : stageImpacts.get(growthStage);
        if (impactValue == null || !Double.isFinite(impactValue)
            || impactValue < 0 || impactValue > 1) {
            missing.add("MISSING_IMPACT_CONFIGURATION");
            return new EvaluationOutput("INSUFFICIENT_DATA", null, null, null, null,
                missing, params, trace);
        }
        double impact = impactValue;
        double risk = h * impact;
        trace.put("depletionMm", round(depletion, 3));
        trace.put("ks", round(ks, 5));
        trace.put("growthStage", growthStage);
        return new EvaluationOutput("SUCCEEDED", decimal(h), decimal(impact), decimal(risk),
            risk >= 0.70 ? "HIGH" : risk >= 0.30 ? "MEDIUM" : "LOW",
            List.of(), params, trace);
    }

    private static BigDecimal decimal(double value) {
        return BigDecimal.valueOf(value).setScale(5, RoundingMode.HALF_UP);
    }

    private static double round(double value, int places) {
        double scale = Math.pow(10, places);
        return Math.round(value * scale) / scale;
    }
}

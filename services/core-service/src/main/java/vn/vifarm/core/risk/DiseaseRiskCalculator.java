package vn.vifarm.core.risk;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class DiseaseRiskCalculator {
    static final String CONFIG_VERSION = "disease-environment-v3";
    static final double ESTIMATED_LEAF_WET_RH_THRESHOLD = 90.0;
    static final String LR_MODEL_VERSION = "convnext_base-calib-v1";
    static final double CLEAR_THRESHOLD = 0.80;
    static final double SUSPECT_THRESHOLD = 0.30;
    private static final Map<String, String> CLASSES = Map.of(
        "LATE_BLIGHT", "late_blight", "EARLY_BLIGHT", "early_blight", "LEAF_SPOT", "septoria");
    private static final Map<String, double[]> LR = Map.of(
        "LATE_BLIGHT", new double[] {37.6, 4.58, 0.13},
        "EARLY_BLIGHT", new double[] {16.1, 5.42, 0.32},
        "LEAF_SPOT", new double[] {6.65, 2.03, 0.14});
    private DiseaseRiskCalculator() {}
    static boolean supports(String type) { return CLASSES.containsKey(type) || "BACTERIAL_SPOT".equals(type); }
    static String aiClassFor(String type) { return CLASSES.get(type); }
    static Map<String, Object> seasonTotals(String type, Instant asOf, Instant seasonStart,
                                            List<EnvPoint> points) {
        Map<String, Object> totals = new LinkedHashMap<>();
        if ("BACTERIAL_SPOT".equals(type)) return totals;
        Instant end = asOf.truncatedTo(ChronoUnit.HOURS);
        Map<Instant, EnvPoint> byHour = new LinkedHashMap<>();
        for (EnvPoint point : points) byHour.put(point.observedAt(), resolveLeafWetness(point));
        List<Map<String, Object>> periods = new ArrayList<>();
        int total = 0;
        boolean complete = true;
        for (Instant periodEnd = end; !periodEnd.minus(24, ChronoUnit.HOURS).isBefore(seasonStart);
             periodEnd = periodEnd.minus(24, ChronoUnit.HOURS)) {
            List<EnvPoint> period = new ArrayList<>();
            for (int hour = 23; hour >= 0; hour--) {
                EnvPoint point = byHour.get(periodEnd.minus(hour, ChronoUnit.HOURS));
                if (point != null) period.add(point);
            }
            Integer score = period.size() == 24 ? scorePeriod(type, period) : null;
            if (score == null) complete = false;
            else total += score;
            periods.add(Map.of("periodEnd", periodEnd.toString(),
                "score", score == null ? "MISSING" : score));
        }
        periods.sort(Comparator.comparing(p -> p.get("periodEnd").toString()));
        totals.put("seasonPeriods", periods);
        totals.put("seasonTotal", complete ? total : null);
        totals.put("seasonComplete", complete);
        return totals;
    }

    private static Integer scorePeriod(String type, List<EnvPoint> period) {
        if (period.stream().anyMatch(p -> p.tempDegC() == null)) return null;
        if ("LATE_BLIGHT".equals(type)) {
            if (period.stream().anyMatch(p -> p.humidityPct() == null)) return null;
            List<EnvPoint> humid = period.stream().filter(p -> p.humidityPct() >= 90).toList();
            double t = humid.stream().mapToDouble(EnvPoint::tempDegC).average().orElse(Double.NaN);
            return wallinSv(t, humid.size());
        }
        if (period.stream().anyMatch(p -> p.leafWetMinutes() == null)) return null;
        double wetHours = period.stream().mapToDouble(p -> p.leafWetMinutes() / 60.0).sum();
        double t = wetHours > 0 ? period.stream()
            .mapToDouble(p -> p.tempDegC() * p.leafWetMinutes()).sum() / (wetHours * 60.0)
            : Double.NaN;
        return tomcastDsv(t, wetHours);
    }
    record EnvPoint(Instant observedAt, Double tempDegC, Double humidityPct,
                    Double leafWetMinutes, Double rainfallMm, String leafWetnessMethod) {
        EnvPoint(Instant observedAt, Double tempDegC, Double humidityPct,
                 Double leafWetMinutes, Double rainfallMm) {
            this(observedAt, tempDegC, humidityPct, leafWetMinutes, rainfallMm,
                leafWetMinutes == null ? null : "MEASURED");
        }
    }
    record ImageEvidence(String imageId, Instant capturedAt, String modelVersion,
                         String predictedClass, double classProb) {}
    record EvaluationOutput(String status, BigDecimal hazardIndex, BigDecimal impactIndex,
                            BigDecimal riskIndex, String riskLevel, List<String> missingReasons,
                            Map<String, Object> parameters, Map<String, Object> trace) {}

    static EvaluationOutput evaluate(String type, String stage, Instant asOf,
                                     List<EnvPoint> points, List<ImageEvidence> images,
                                     Map<String, Double> stageImpacts) {
        if (!supports(type)) throw new IllegalArgumentException("Unsupported disease: " + type);
        int required = "BACTERIAL_SPOT".equals(type) ? 48 : 168;
        Instant end = asOf.truncatedTo(ChronoUnit.HOURS);
        Instant start = end.minus(required, ChronoUnit.HOURS);
        Map<Instant, EnvPoint> byHour = new LinkedHashMap<>();
        for (EnvPoint p : points) if (p.observedAt().isAfter(start) && !p.observedAt().isAfter(end))
            byHour.put(p.observedAt(), resolveLeafWetness(p));
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("configVersion", CONFIG_VERSION);
        params.put("windowHours", required);
        params.put("growthStage", stage);
        params.put("riskMediumThreshold", 0.30);
        params.put("riskHighThreshold", 0.70);
        params.put("lrModelVersion", LR_MODEL_VERSION);
        params.put("estimatedLeafWetRhThresholdPercent", ESTIMATED_LEAF_WET_RH_THRESHOLD);
        Map<String, Object> trace = new LinkedHashMap<>();
        trace.put("asOf", asOf.toString());
        trace.put("windowStart", start.toString());
        trace.put("windowEnd", end.toString());
        trace.put("availableImageCount", images.size());
        ImageEvidence image = "BACTERIAL_SPOT".equals(type) ? null : images.stream()
            .filter(p -> LR_MODEL_VERSION.equals(p.modelVersion()))
            .filter(p -> p.capturedAt() != null && !p.capturedAt().isAfter(asOf)
                && !p.capturedAt().isBefore(asOf.minus(Duration.ofHours(48))))
            .filter(p -> Double.isFinite(p.classProb()) && p.classProb() >= 0 && p.classProb() <= 1)
            .max(Comparator.comparingDouble(ImageEvidence::classProb)
                .thenComparing(ImageEvidence::capturedAt)).orElse(null);
        trace.put("imageUsed", false);
        if (image != null) {
            trace.put("candidateImageId", image.imageId());
            trace.put("candidateImageCapturedAt", image.capturedAt().toString());
            trace.put("candidateImageProb", round(image.classProb(), 4));
            trace.put("candidateImageModelVersion", image.modelVersion());
        }
        List<String> missing = new ArrayList<>();
        List<EnvPoint> hours = new ArrayList<>();
        for (int i = 1; i <= required; i++) {
            EnvPoint p = byHour.get(start.plus(i, ChronoUnit.HOURS));
            if (p == null || p.tempDegC() == null) missing.add("MISSING_TEMPERATURE_HOUR");
            else if ("LATE_BLIGHT".equals(type) && p.humidityPct() == null)
                missing.add("MISSING_HUMIDITY_HOUR");
            else if (!"LATE_BLIGHT".equals(type) && p.leafWetMinutes() == null)
                missing.add("MISSING_LEAF_WETNESS_HOUR");
            else hours.add(p);
        }
        trace.put("completeHours", hours.size());
        if (!missing.isEmpty()) return insufficient(params, trace, missing);
        if (!"LATE_BLIGHT".equals(type)) {
            long estimatedHours = hours.stream()
                .filter(p -> "ESTIMATED_RH90".equals(p.leafWetnessMethod())).count();
            trace.put("estimatedLeafWetHours", estimatedHours);
            trace.put("leafWetnessMethod", estimatedHours == 0 ? "MEASURED"
                : estimatedHours == hours.size() ? "ESTIMATED_RH90" : "MIXED");
        }

        String level;
        if ("BACTERIAL_SPOT".equals(type)) {
            List<EnvPoint> longest = longestWetRun(hours);
            double t = longest.stream().mapToDouble(EnvPoint::tempDegC).average().orElse(Double.NaN);
            level = longest.size() >= 24 && t >= 24 && t <= 30 ? "HIGH"
                : longest.size() >= 6 && t >= 20 && t <= 30 ? "MEDIUM" : "LOW";
            trace.put("longestWetHours", longest.size());
            trace.put("wetRunMeanTemperatureC", Double.isNaN(t) ? null : round(t, 3));
            long rainHours = hours.stream().filter(p -> p.rainfallMm() != null).count();
            trace.put("rainfallHoursAvailable", rainHours);
            trace.put("rainfallMm", rainHours == 0 ? null : round(hours.stream()
                .filter(p -> p.rainfallMm() != null).mapToDouble(EnvPoint::rainfallMm).sum(), 3));
        } else {
            List<Map<String, Object>> periods = new ArrayList<>();
            int s7 = 0;
            for (int day = 0; day < 7; day++) {
                List<EnvPoint> period = hours.subList(day * 24, (day + 1) * 24);
                double wetHours;
                double meanTemp;
                if ("LATE_BLIGHT".equals(type)) {
                    List<EnvPoint> humid = period.stream().filter(p -> p.humidityPct() >= 90).toList();
                    wetHours = humid.size();
                    meanTemp = humid.stream().mapToDouble(EnvPoint::tempDegC).average().orElse(Double.NaN);
                } else {
                    wetHours = period.stream().mapToDouble(p -> p.leafWetMinutes() / 60.0).sum();
                    meanTemp = wetHours > 0 ? period.stream()
                        .mapToDouble(p -> p.tempDegC() * p.leafWetMinutes()).sum() / (wetHours * 60.0)
                        : Double.NaN;
                }
                Integer score = "LATE_BLIGHT".equals(type)
                    ? wallinSv(meanTemp, (int) wetHours) : tomcastDsv(meanTemp, wetHours);
                if (score == null) missing.add("TEMPERATURE_OUTSIDE_MODEL_TABLE");
                else s7 += score;
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("periodEnd", period.getLast().observedAt().toString());
                detail.put("wetHours", round(wetHours, 3));
                detail.put("meanWetTemperatureC", Double.isNaN(meanTemp) ? null : round(meanTemp, 3));
                detail.put("score", score);
                if (!"LATE_BLIGHT".equals(type)) {
                    detail.put("estimatedLeafWetHours", period.stream()
                        .filter(p -> "ESTIMATED_RH90".equals(p.leafWetnessMethod())).count());
                }
                periods.add(detail);
            }
            trace.put("periods", periods);
            if (!missing.isEmpty()) return insufficient(params, trace, missing);
            trace.put("s7", s7);
            level = s7 >= 18 ? "HIGH" : s7 >= 11 ? "MEDIUM" : "LOW";
        }
        trace.put("environmentLevel", level);
        double p0 = switch (level) { case "HIGH" -> 0.85; case "MEDIUM" -> 0.50; default -> 0.15; };
        trace.put("priorP0", p0);
        double h = p0;
        if (image != null) {
            trace.put("imageUsed", true);
            int evidence = image.classProb() >= CLEAR_THRESHOLD ? 0
                : image.classProb() >= SUSPECT_THRESHOLD ? 1 : 2;
            double lr = LR.get(type)[evidence];
            h = p0 * lr / (1 - p0 + p0 * lr);
            trace.put("evidenceLevel", new String[] {"CLEAR", "SUSPECT", "NONE"}[evidence]);
            trace.put("lr", lr);
            trace.put("imageId", image.imageId());
            trace.put("imageProb", round(image.classProb(), 4));
            trace.put("modelVersion", image.modelVersion());
        } else trace.put("imageReason", "BACTERIAL_SPOT".equals(type)
            ? "BACTERIAL_SPOT_ENVIRONMENT_ONLY" : "NO_COMPATIBLE_IMAGE");
        Double impactValue = stageImpacts == null ? null : stageImpacts.get(stage);
        if (impactValue == null || !Double.isFinite(impactValue)
            || impactValue < 0 || impactValue > 1) {
            missing.add("MISSING_IMPACT_CONFIGURATION");
            return insufficient(params, trace, missing);
        }
        double impact = impactValue;
        double risk = h * impact;
        return new EvaluationOutput("SUCCEEDED", decimal(h), decimal(impact), decimal(risk),
            risk >= 0.70 ? "HIGH" : risk >= 0.30 ? "MEDIUM" : "LOW",
            List.of(), params, trace);
    }

    private static EvaluationOutput insufficient(Map<String, Object> params, Map<String, Object> trace,
                                                 List<String> missing) {
        return new EvaluationOutput("INSUFFICIENT_DATA", null, null, null, null,
            missing.stream().distinct().toList(), params, trace);
    }

    private static EnvPoint resolveLeafWetness(EnvPoint point) {
        if (point.leafWetMinutes() != null || point.humidityPct() == null) return point;
        return new EnvPoint(point.observedAt(), point.tempDegC(), point.humidityPct(),
            point.humidityPct() >= ESTIMATED_LEAF_WET_RH_THRESHOLD ? 60.0 : 0.0,
            point.rainfallMm(), "ESTIMATED_RH90");
    }

    // An hourly aggregate counts as continuously wet only when all 60 minutes are wet.
    private static List<EnvPoint> longestWetRun(List<EnvPoint> hours) {
        List<EnvPoint> longest = List.of();
        List<EnvPoint> current = new ArrayList<>();
        for (EnvPoint p : hours) {
            if (p.leafWetMinutes() >= 60) {
                current.add(p);
                if (current.size() > longest.size()) longest = new ArrayList<>(current);
            } else current.clear();
        }
        return longest;
    }

    // UC IPM TOM-CAST/FAST lookup; floor fractional wet hours to published whole-hour bins.
    static Integer tomcastDsv(double t, double wetHours) {
        if (wetHours <= 0) return 0;
        int h = (int) Math.floor(wetHours);
        if (t >= 13 && t < 18) return h <= 6 ? 0 : h <= 15 ? 1 : h <= 20 ? 2 : 3;
        if ((t >= 18 && t < 21) || (t >= 26 && t < 30))
            return h <= 3 ? 0 : h <= 8 ? 1 : h <= 15 ? 2 : h <= 22 ? 3 : 4;
        if (t >= 21 && t < 26) return h <= 2 ? 0 : h <= 5 ? 1 : h <= 12 ? 2 : h <= 20 ? 3 : 4;
        return null;
    }

    // UC IPM Wallin table: mean temperature in the hours with RH >= 90%.
    static Integer wallinSv(double t, int h) {
        if (h == 0) return 0;
        if (t >= 7.2 && t < 11.7)
            return h <= 15 ? 0 : h <= 18 ? 1 : h <= 21 ? 2 : h <= 24 ? 3 : 4;
        if (t >= 11.7 && t < 15.1)
            return h <= 12 ? 0 : h <= 15 ? 1 : h <= 18 ? 2 : h <= 21 ? 3 : 4;
        if (t >= 15.1 && t <= 26.6)
            return h <= 9 ? 0 : h <= 12 ? 1 : h <= 15 ? 2 : h <= 18 ? 3 : 4;
        return null;
    }

    private static BigDecimal decimal(double v) {
        return BigDecimal.valueOf(v).setScale(5, RoundingMode.HALF_UP);
    }
    private static double round(double v, int places) {
        double factor = Math.pow(10, places);
        return Math.round(v * factor) / factor;
    }
}

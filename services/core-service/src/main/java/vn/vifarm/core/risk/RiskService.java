package vn.vifarm.core.risk;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class RiskService {
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    RiskService(EntityManager entityManager, ObjectMapper objectMapper) {
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
    }

    record AssessmentView(
        UUID id,
        UUID cycleId,
        UUID damageVersionId,
        String hazardType,
        String status,
        Instant assessedAt,
        BigDecimal hazardScore,
        BigDecimal impactScore,
        BigDecimal riskScore,
        String riskLevel,
        List<String> missingReasons,
        Map<String, Object> evidence,
        List<Map<String, Object>> inputs,
        Map<String, Object> parameters,
        String configVersion
    ) {}

    record RiskCounts(int high, int medium, int low, int insufficient) {}

    record MatrixCell(
        UUID zoneId,
        String zoneName,
        String hazardType,
        BigDecimal hazardScore,
        BigDecimal impactScore,
        BigDecimal riskScore,
        String riskLevel,
        String status,
        Instant assessedAt,
        List<String> missingReasons
    ) {}

    record DailyTrendPoint(String date, int high, int medium, int low, int insufficient) {}

    record HazardDayCount(String hazardType, int mediumOrHighDays, int totalDays) {}

    record DailyHazardCell(String hazardType, String date, String level) {}

    record RecentAssessmentRow(
        UUID id,
        UUID cycleId,
        UUID zoneId,
        String zoneName,
        String hazardType,
        BigDecimal hazardScore,
        BigDecimal impactScore,
        BigDecimal riskScore,
        String riskLevel,
        String status,
        String evidenceSource,
        Instant assessedAt,
        List<String> missingReasons,
        Map<String, Object> evidence
    ) {}

    record FarmRiskSummaryView(
        RiskCounts counts,
        Instant lastAssessedAt,
        List<MatrixCell> matrix,
        List<DailyTrendPoint> dailyTrend,
        List<HazardDayCount> hazardDays,
        List<DailyHazardCell> dailyMatrix,
        List<RecentAssessmentRow> recentAssessments
    ) {}

    private record ActiveDamageMatrix(UUID versionId, Map<String, Double> stageImpacts) {}

    @Transactional
    AssessmentView assessHeatStress(UUID cycleId, UUID zoneId, UUID farmId,
                                    String growthStage, Instant asOf) {
        Instant windowStart = asOf.minus(Duration.ofHours(HeatStressCalculator.WINDOW_HOURS));
        List<Object[]> rows = entityManager.createNativeQuery(
            "SELECT id, observed_at, value FROM observation "
                + "WHERE zone_id = :zoneId AND metric = 'air_temperature' AND unit = 'degC' "
                + "AND quality_status = 'VALID' AND observed_at > :windowStart AND observed_at <= :asOf "
                + "ORDER BY observed_at ASC")
            .setParameter("zoneId", zoneId)
            .setParameter("windowStart", Timestamp.from(windowStart))
            .setParameter("asOf", Timestamp.from(asOf))
            .getResultList();

        List<HeatStressCalculator.TemperatureSample> samples = rows.stream()
            .map(r -> new HeatStressCalculator.TemperatureSample(
                r[0].toString(),
                toInstant(r[1]),
                ((Number) r[2]).doubleValue()))
            .toList();

        ActiveDamageMatrix damageMatrix = loadActiveDamageMatrix(farmId, HeatStressCalculator.HAZARD_TYPE);
        HeatStressCalculator.EvaluationOutput output =
            HeatStressCalculator.evaluate(asOf, growthStage, samples, damageMatrix.stageImpacts());

        Map<String, Object> sampleReferences = new LinkedHashMap<>();
        sampleReferences.put("windowStart", windowStart.toString());
        sampleReferences.put("windowEnd", asOf.toString());
        sampleReferences.put("observationIds", samples.stream()
            .map(HeatStressCalculator.TemperatureSample::id).toList());
        List<Map<String, Object>> inputSnapshot = List.of(sampleReferences);

        HazardAssessment saved = new HazardAssessment(
            cycleId,
            damageMatrix.versionId(),
            HeatStressCalculator.HAZARD_TYPE,
            asOf,
            output.hazardIndex(),
            output.impactIndex(),
            output.riskIndex(),
            output.riskLevel(),
            output.status(),
            inputSnapshot,
            output.parameters(),
            output.missingReasons(),
            output.trace()
        );
        entityManager.persist(saved);
        return toView(saved);
    }

    @Transactional
    AssessmentView assessDisease(UUID cycleId, UUID zoneId, UUID farmId,
                                 String hazardType, String growthStage, Instant asOf) {
        Instant windowEnd = asOf.truncatedTo(java.time.temporal.ChronoUnit.HOURS);
        int windowHours = "BACTERIAL_SPOT".equals(hazardType) ? 48 : 168;
        Instant windowStart = windowEnd.minus(Duration.ofHours(windowHours));
        List<Object[]> cycleRows = entityManager.createNativeQuery(
            "SELECT c.planting_date, f.timezone FROM crop_cycle c "
                + "JOIN zone z ON z.id = c.zone_id JOIN farm f ON f.id = z.farm_id "
                + "WHERE c.id = :cycleId")
            .setParameter("cycleId", cycleId).getResultList();
        Object[] cycle = cycleRows.getFirst();
        java.time.LocalDate plantingDate = cycle[0] instanceof java.time.LocalDate date
            ? date : cycle[0] instanceof java.sql.Date sqlDate
                ? sqlDate.toLocalDate() : java.time.LocalDate.parse(cycle[0].toString());
        Instant seasonStart = plantingDate.atStartOfDay(ZoneId.of(cycle[1].toString())).toInstant();
        Instant observationStart = "BACTERIAL_SPOT".equals(hazardType)
            ? windowStart : seasonStart.isBefore(windowStart) ? seasonStart : windowStart;
        @SuppressWarnings("unchecked")
        List<Object[]> obsRows = entityManager.createNativeQuery(
            "SELECT date_trunc('hour', observed_at - interval '1 microsecond') "
                + "+ interval '1 hour' AS hr, "
                + "AVG(CASE WHEN metric = 'air_temperature' AND unit = 'degC' THEN value END), "
                + "AVG(CASE WHEN metric = 'relative_humidity' AND unit = 'percent' THEN value END), "
                + "AVG(CASE WHEN metric = 'leaf_wetness_1h' AND unit = 'min' THEN value END), "
                + "AVG(CASE WHEN metric = 'rainfall_1h' AND unit = 'mm' THEN value END) "
                + "FROM observation "
                + "WHERE zone_id = :zoneId AND quality_status = 'VALID' "
                + "AND metric IN ('air_temperature', 'relative_humidity', "
                + "'leaf_wetness_1h', 'rainfall_1h') "
                + "AND observed_at > :observationStart AND observed_at <= :windowEnd "
                + "GROUP BY hr ORDER BY hr ASC")
            .setParameter("zoneId", zoneId)
            .setParameter("observationStart", Timestamp.from(observationStart))
            .setParameter("windowEnd", Timestamp.from(windowEnd))
            .getResultList();

        List<DiseaseRiskCalculator.EnvPoint> envPoints = obsRows.stream()
            .map(r -> new DiseaseRiskCalculator.EnvPoint(
                toInstant(r[0]),
                r[1] != null ? ((Number) r[1]).doubleValue() : null,
                r[2] != null ? ((Number) r[2]).doubleValue() : null,
                r[3] != null ? ((Number) r[3]).doubleValue() : null,
                r[4] != null ? ((Number) r[4]).doubleValue() : null))
            .toList();

        List<DiseaseRiskCalculator.ImageEvidence> images = new ArrayList<>();
        if (!"BACTERIAL_SPOT".equals(hazardType)) {
            Instant imageCutoff = asOf.minus(Duration.ofHours(48));
            @SuppressWarnings("unchecked")
            List<Object[]> imgRows = entityManager.createNativeQuery(
                "SELECT id, captured_at, model_version, predicted_class, confidence, class_scores::text "
                    + "FROM leaf_image "
                    + "WHERE cycle_id = :cycleId "
                    + "AND processing_status = 'SUCCEEDED' "
                    + "AND captured_at >= :cutoff AND captured_at <= :asOf")
                .setParameter("cycleId", cycleId)
                .setParameter("cutoff", Timestamp.from(imageCutoff))
                .setParameter("asOf", Timestamp.from(asOf))
                .getResultList();
            String aiClass = DiseaseRiskCalculator.aiClassFor(hazardType);
            for (Object[] ir : imgRows) {
                Map<String, Object> scoresMap = parseMap(ir[5]);
                Double prob = null;
                if (scoresMap.get(aiClass) instanceof Number n) prob = n.doubleValue();
                else if (ir[3] != null && aiClass.equals(ir[3].toString())
                    && ir[4] instanceof Number n) prob = n.doubleValue();
                if (prob != null) images.add(new DiseaseRiskCalculator.ImageEvidence(
                    ir[0].toString(), toInstant(ir[1]),
                    ir[2] != null ? ir[2].toString() : "",
                    ir[3] != null ? ir[3].toString() : "", prob));
            }
        }

        ActiveDamageMatrix damageMatrix = loadActiveDamageMatrix(farmId, hazardType);
        DiseaseRiskCalculator.EvaluationOutput output = DiseaseRiskCalculator.evaluate(
            hazardType, growthStage, asOf, envPoints, images, damageMatrix.stageImpacts());
        if (!"BACTERIAL_SPOT".equals(hazardType)) {
            output.trace().put("seasonStart", seasonStart.toString());
            output.trace().putAll(DiseaseRiskCalculator.seasonTotals(
                hazardType, asOf, seasonStart, envPoints));
        }
        List<Object[]> sourceRows = entityManager.createNativeQuery(
            "SELECT metric, source_id FROM observation "
                + "WHERE zone_id = :zoneId AND quality_status = 'VALID' "
                + "AND metric IN ('air_temperature', 'relative_humidity', "
                + "'leaf_wetness_1h', 'rainfall_1h') "
                + "AND observed_at > :windowStart AND observed_at <= :windowEnd "
                + "GROUP BY metric, source_id")
            .setParameter("zoneId", zoneId)
            .setParameter("windowStart", Timestamp.from(windowStart))
            .setParameter("windowEnd", Timestamp.from(windowEnd))
            .getResultList();
        Map<String, List<String>> inputSources = new LinkedHashMap<>();
        for (Object[] source : sourceRows) {
            inputSources.computeIfAbsent(source[0].toString(), ignored -> new ArrayList<>())
                .add(source[1].toString());
        }
        Map<String, Object> trace = new LinkedHashMap<>(output.trace());
        trace.put("inputSources", inputSources);

        HazardAssessment saved = new HazardAssessment(
            cycleId,
            damageMatrix.versionId(),
            hazardType,
            asOf,
            output.hazardIndex(),
            output.impactIndex(),
            output.riskIndex(),
            output.riskLevel(),
            output.status(),
            List.of(Map.of("windowStart", windowStart.toString(),
                "windowEnd", windowEnd.toString(), "hourlyObservationCount", envPoints.stream()
                    .filter(p -> p.observedAt().isAfter(windowStart)).count(),
                "sources", inputSources)),
            output.parameters(),
            output.missingReasons(),
            trace
        );
        Object linkedImage = trace.containsKey("imageId")
            ? trace.get("imageId") : trace.get("candidateImageId");
        if (linkedImage instanceof String imageId) {
            saved.imageId = UUID.fromString(imageId);
        }
        entityManager.persist(saved);
        return toView(saved);
    }

    @Transactional
    AssessmentView assessWaterDeficit(UUID cycleId, UUID zoneId, UUID farmId,
                                      String growthStage, Instant asOf) {
        List<Object[]> cycleRows = entityManager.createNativeQuery(
            "SELECT c.planting_date, f.timezone FROM crop_cycle c "
                + "JOIN zone z ON z.id = c.zone_id JOIN farm f ON f.id = z.farm_id "
                + "WHERE c.id = :cycleId")
            .setParameter("cycleId", cycleId).getResultList();
        Object[] cycle = cycleRows.getFirst();
        java.time.LocalDate transplantDate = cycle[0] instanceof java.time.LocalDate date
            ? date : cycle[0] instanceof java.sql.Date sqlDate
                ? sqlDate.toLocalDate() : java.time.LocalDate.parse(cycle[0].toString());
        java.time.LocalDate assessmentDate = asOf.atZone(ZoneId.of(cycle[1].toString())).toLocalDate();
        double rootDepth = WaterDeficitCalculator.rootDepthM(transplantDate, assessmentDate);
        Instant freshnessStart = asOf.minus(Duration.ofHours(
            WaterDeficitCalculator.MAX_OBSERVATION_AGE_HOURS));

        List<Object[]> soilRows = entityManager.createNativeQuery(
            "SELECT depth_from_m, depth_to_m, field_capacity, wilting_point, parameter_source, sampled_at "
                + "FROM zone_soil_layer WHERE zone_id = :zoneId ORDER BY depth_from_m")
            .setParameter("zoneId", zoneId).getResultList();
        boolean referenceSoilProfile = soilRows.isEmpty();
        if (referenceSoilProfile) {
            List<Object[]> channelDepths = entityManager.createNativeQuery(
                "SELECT DISTINCT depth_from_m, depth_to_m FROM sensor_channel "
                    + "WHERE zone_id = :zoneId AND metric = 'soil_moisture' "
                    + "AND status = 'ACTIVE' AND depth_from_m IS NOT NULL "
                    + "AND depth_to_m IS NOT NULL ORDER BY depth_from_m, depth_to_m")
                .setParameter("zoneId", zoneId).getResultList();
            soilRows = channelDepths.stream()
                .map(depth -> new Object[] {depth[0], depth[1],
                    new BigDecimal("0.15"), new BigDecimal("0.07"),
                    "Dinh 2023, Don Duong reference; simulated", null})
                .toList();
        }
        List<WaterDeficitCalculator.Layer> layers = new ArrayList<>();
        List<Map<String, Object>> inputSnapshot = new ArrayList<>();
        for (Object[] soil : soilRows) {
            BigDecimal from = (BigDecimal) soil[0];
            BigDecimal to = (BigDecimal) soil[1];
            if (from.doubleValue() >= rootDepth) break;
            List<Object[]> measurements = entityManager.createNativeQuery(
                "SELECT o.id, o.value, o.observed_at, c.id FROM observation o "
                    + "JOIN sensor_channel c ON c.id = o.sensor_channel_id "
                    + "WHERE o.zone_id = :zoneId AND c.zone_id = :zoneId "
                    + "AND c.metric = 'soil_moisture' AND c.unit = 'm3/m3' "
                    + "AND c.depth_from_m = :fromDepth AND c.depth_to_m = :toDepth "
                    + "AND o.metric = 'soil_moisture' AND o.unit = 'm3/m3' "
                    + "AND o.quality_status = 'VALID' AND o.observed_at >= :freshnessStart "
                    + "AND o.observed_at <= :asOf ORDER BY o.observed_at DESC, o.received_at DESC LIMIT 1")
                .setParameter("zoneId", zoneId)
                .setParameter("fromDepth", from).setParameter("toDepth", to)
                .setParameter("freshnessStart", Timestamp.from(freshnessStart))
                .setParameter("asOf", Timestamp.from(asOf)).getResultList();
            Object[] observation = measurements.isEmpty() ? null : measurements.getFirst();
            Double vwc = observation == null ? null : ((Number) observation[1]).doubleValue();
            String observationId = observation == null ? null : observation[0].toString();
            String channelId = observation == null ? null : observation[3].toString();
            layers.add(new WaterDeficitCalculator.Layer(from.doubleValue(), to.doubleValue(),
                ((Number) soil[2]).doubleValue(), ((Number) soil[3]).doubleValue(),
                vwc, observationId, channelId, soil[4].toString(),
                soil[5] == null ? null : soil[5].toString()));
            if (observation != null) {
                inputSnapshot.add(Map.of(
                    "observationId", observationId, "channelId", channelId,
                    "observedAt", toInstant(observation[2]).toString(),
                    "value", vwc, "unit", "m3/m3"));
            }
        }

        ActiveDamageMatrix damageMatrix = loadActiveDamageMatrix(farmId, WaterDeficitCalculator.HAZARD_TYPE);
        WaterDeficitCalculator.EvaluationOutput output = WaterDeficitCalculator.evaluate(
            rootDepth, growthStage, layers, damageMatrix.stageImpacts());
        Map<String, Object> parameters = new LinkedHashMap<>(output.parameters());
        parameters.put("transplantDate", transplantDate.toString());
        parameters.put("maxObservationAgeHours", WaterDeficitCalculator.MAX_OBSERVATION_AGE_HOURS);
        parameters.put("soilProfileMethod",
            referenceSoilProfile ? "REFERENCE_SIMULATED" : "ZONE_PROFILE");
        HazardAssessment saved = new HazardAssessment(
            cycleId, damageMatrix.versionId(), WaterDeficitCalculator.HAZARD_TYPE, asOf,
            output.hazardIndex(), output.impactIndex(), output.riskIndex(),
            output.riskLevel(), output.status(), inputSnapshot, parameters,
            output.missingReasons(), output.trace());
        entityManager.persist(saved);
        return toView(saved);
    }

    @Transactional(readOnly = true)
    List<AssessmentView> listAssessments(UUID cycleId, String hazardType) {
        return entityManager.createQuery(
            "SELECT h FROM HazardAssessment h WHERE h.cycleId = :cycleId "
                + "AND (:hazardType IS NULL OR h.hazardType = :hazardType) "
                + "ORDER BY h.assessedAt DESC",
            HazardAssessment.class)
            .setParameter("cycleId", cycleId)
            .setParameter("hazardType", hazardType)
            .setMaxResults(50)
            .getResultStream()
            .map(RiskService::toView)
            .toList();
    }

    @Transactional(readOnly = true)
    AssessmentView getAssessment(UUID assessmentId) {
        HazardAssessment assessment = entityManager.find(HazardAssessment.class, assessmentId);
        return assessment == null ? null : toView(assessment);
    }

    private static AssessmentView toView(HazardAssessment entity) {
        Object version = entity.parameterSnapshot.getOrDefault("configVersion", HeatStressCalculator.CONFIG_VERSION);
        return new AssessmentView(
            entity.id,
            entity.cycleId,
            entity.damageVersionId,
            entity.hazardType,
            entity.assessmentStatus,
            entity.assessedAt,
            entity.hazardIndex,
            entity.impactIndex,
            entity.riskIndex,
            entity.riskLevel,
            entity.missingInputs,
            entity.calculationTrace,
            entity.inputSnapshot,
            entity.parameterSnapshot,
            version.toString()
        );
    }

    private ActiveDamageMatrix loadActiveDamageMatrix(UUID farmId, String hazardType) {
        List<Object[]> rows = entityManager.createNativeQuery(
            "SELECT id, damage_rates::text FROM damage_matrix_version "
                + "WHERE farm_id = :farmId AND status = 'ACTIVE' LIMIT 1")
            .setParameter("farmId", farmId)
            .getResultList();
        if (rows.isEmpty()) return new ActiveDamageMatrix(null, Map.of());
        Object[] row = rows.getFirst();
        UUID versionId = row[0] instanceof UUID u ? u : UUID.fromString(row[0].toString());
        Map<String, Double> impacts = new HashMap<>();
        try {
            List<Map<String, Object>> rates = objectMapper.readValue(
                row[1].toString(), new TypeReference<>() {});
            for (Map<String, Object> rate : rates) {
                if (hazardType.equals(rate.get("hazardType"))
                    && rate.get("growthStage") != null
                    && rate.get("impactIndex") instanceof Number num) {
                    impacts.put(rate.get("growthStage").toString(), num.doubleValue());
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid active damage matrix: " + versionId, ex);
        }
        return new ActiveDamageMatrix(versionId, impacts);
    }

    private static final DateTimeFormatter DAY_FMT =
        DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Transactional(readOnly = true)
    FarmRiskSummaryView summarizeFarmRisk(UUID farmId, UUID zoneId, String hazardType, Integer days) {
        Instant since = days != null && days > 0 ? Instant.now().minus(Duration.ofDays(days)) : null;
        StringBuilder sql = new StringBuilder(
            "SELECT h.id, h.cycle_id, z.id, z.name, h.hazard_type, h.assessment_status, "
                + "h.assessed_at, h.hazard_index, h.impact_index, h.risk_index, h.risk_level, "
                + "h.missing_inputs::text, h.calculation_trace::text, h.image_id "
                + "FROM hazard_assessment h "
                + "JOIN crop_cycle c ON c.id = h.cycle_id "
                + "JOIN zone z ON z.id = c.zone_id "
                + "WHERE z.farm_id = :farmId ");
        if (zoneId != null) {
            sql.append("AND z.id = :zoneId ");
        }
        if (hazardType != null && !hazardType.isBlank()) {
            sql.append("AND h.hazard_type = :hazardType ");
        }
        if (since != null) {
            sql.append("AND h.assessed_at >= :since ");
        }
        sql.append("ORDER BY h.assessed_at DESC LIMIT 500");

        var query = entityManager.createNativeQuery(sql.toString()).setParameter("farmId", farmId);
        if (zoneId != null) {
            query.setParameter("zoneId", zoneId);
        }
        if (hazardType != null && !hazardType.isBlank()) {
            query.setParameter("hazardType", hazardType.trim());
        }
        if (since != null) {
            query.setParameter("since", Timestamp.from(since));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();

        Map<String, MatrixCell> latestByPair = new LinkedHashMap<>();
        Map<String, int[]> dailyCounts = new TreeMap<>();
        Map<String, Map<String, String>> dailyMaxByHazard = new LinkedHashMap<>();
        Set<String> allDays = new TreeMap<String, String>().keySet();
        Set<String> daySet = new LinkedHashSet<>();
        List<RecentAssessmentRow> recent = new ArrayList<>();
        Instant lastAssessedAt = null;

        for (Object[] r : rows) {
            UUID id = toUuid(r[0]);
            UUID cId = toUuid(r[1]);
            UUID zId = toUuid(r[2]);
            String zName = r[3].toString();
            String hType = r[4].toString();
            String status = r[5].toString();
            Instant assessedAt = toInstant(r[6]);
            BigDecimal hScore = r[7] != null ? new BigDecimal(r[7].toString()) : null;
            BigDecimal iScore = r[8] != null ? new BigDecimal(r[8].toString()) : null;
            BigDecimal rScore = r[9] != null ? new BigDecimal(r[9].toString()) : null;
            String rLevel = r[10] != null ? r[10].toString() : null;
            List<String> missing = parseStringList(r[11]);
            Map<String, Object> trace = parseMap(r[12]);
            boolean hasImage = r[13] != null;

            if (lastAssessedAt == null || assessedAt.isAfter(lastAssessedAt)) {
                lastAssessedAt = assessedAt;
            }

            String pairKey = zId + "::" + hType;
            latestByPair.computeIfAbsent(pairKey, k -> new MatrixCell(
                zId, zName, hType, hScore, iScore, rScore, rLevel, status, assessedAt, missing));

            String day = DAY_FMT.format(assessedAt);
            daySet.add(day);
            int[] bucket = dailyCounts.computeIfAbsent(day, k -> new int[4]);
            String normalizedLevel = normalizeLevel(status, rLevel);
            switch (normalizedLevel) {
                case "HIGH" -> bucket[0]++;
                case "MEDIUM" -> bucket[1]++;
                case "LOW" -> bucket[2]++;
                default -> bucket[3]++;
            }

            dailyMaxByHazard
                .computeIfAbsent(hType, k -> new TreeMap<>())
                .merge(day, normalizedLevel, RiskService::maxSeverity);

            if (recent.size() < 20) {
                recent.add(new RecentAssessmentRow(
                    id, cId, zId, zName, hType, hScore, iScore, rScore, rLevel, status,
                    deriveEvidenceSource(status, hasImage, missing), assessedAt, missing, trace));
            }
        }

        int high = 0;
        int medium = 0;
        int low = 0;
        int insufficient = 0;
        for (MatrixCell cell : latestByPair.values()) {
            switch (normalizeLevel(cell.status(), cell.riskLevel())) {
                case "HIGH" -> high++;
                case "MEDIUM" -> medium++;
                case "LOW" -> low++;
                default -> insufficient++;
            }
        }

        List<DailyTrendPoint> trend = dailyCounts.entrySet().stream()
            .map(e -> new DailyTrendPoint(e.getKey(), e.getValue()[0], e.getValue()[1], e.getValue()[2], e.getValue()[3]))
            .toList();

        int totalDaysCount = days != null && days > 0 ? days : Math.max(daySet.size(), 1);
        List<HazardDayCount> hazardDays = new ArrayList<>();
        List<DailyHazardCell> dailyMatrix = new ArrayList<>();
        for (Map.Entry<String, Map<String, String>> entry : dailyMaxByHazard.entrySet()) {
            int medOrHigh = 0;
            for (Map.Entry<String, String> dayEntry : entry.getValue().entrySet()) {
                if ("HIGH".equals(dayEntry.getValue()) || "MEDIUM".equals(dayEntry.getValue())) {
                    medOrHigh++;
                }
                dailyMatrix.add(new DailyHazardCell(entry.getKey(), dayEntry.getKey(), dayEntry.getValue()));
            }
            hazardDays.add(new HazardDayCount(entry.getKey(), medOrHigh, totalDaysCount));
        }
        hazardDays.sort(Comparator.comparingInt(HazardDayCount::mediumOrHighDays).reversed());

        return new FarmRiskSummaryView(
            new RiskCounts(high, medium, low, insufficient),
            lastAssessedAt,
            new ArrayList<>(latestByPair.values()),
            trend,
            hazardDays,
            dailyMatrix,
            recent
        );
    }

    private static String normalizeLevel(String status, String riskLevel) {
        if (!"SUCCEEDED".equals(status) || riskLevel == null) {
            return "INSUFFICIENT_DATA";
        }
        return riskLevel;
    }

    private static String maxSeverity(String a, String b) {
        return severityRank(a) >= severityRank(b) ? a : b;
    }

    private static int severityRank(String level) {
        return switch (level) {
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            case "LOW" -> 1;
            default -> 0;
        };
    }

    private static String deriveEvidenceSource(String status, boolean hasImage, List<String> missing) {
        if (!"SUCCEEDED".equals(status)) {
            if (missing != null && !missing.isEmpty()) {
                return "MISSING_INPUTS";
            }
            return "INSUFFICIENT_DATA";
        }
        return hasImage ? "IMAGE_AND_ENV" : "ENV_IOT";
    }

    private List<String> parseStringList(Object raw) {
        if (raw == null) return List.of();
        try {
            return objectMapper.readValue(raw.toString(), new TypeReference<>() {});
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private Map<String, Object> parseMap(Object raw) {
        if (raw == null) return Map.of();
        try {
            return objectMapper.readValue(raw.toString(), new TypeReference<>() {});
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private static UUID toUuid(Object raw) {
        return raw instanceof UUID u ? u : UUID.fromString(raw.toString());
    }

    private static Instant toInstant(Object raw) {
        if (raw instanceof Instant instant) {
            return instant;
        }
        if (raw instanceof Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (raw instanceof java.time.OffsetDateTime odt) {
            return odt.toInstant();
        }
        return Instant.parse(raw.toString());
    }
}

package vn.vifarm.core.telemetry;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class ObservationController {
    private final CurrentManager currentManager;
    private final EntityManager entityManager;

    ObservationController(CurrentManager currentManager, EntityManager entityManager) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
    }

    record SourceView(UUID id, String name, String sourceType, String status) {}
    record SourceStatusView(UUID sourceId, String name, String sourceType, String status,
                            Instant lastObservedAt, Instant lastValidReceivedAt,
                            long validCount24h, long rejectedCount24h,
                            Instant lastRejectedAt, String lastRejectReason) {}
    record ObservationView(UUID id, UUID sourceId, UUID zoneId, UUID sensorChannelId, String messageId,
                           String metric, BigDecimal value, String unit,
                           Instant observedAt, Instant receivedAt, String qualityStatus) {}
    record ObservationVersionView(Instant lastReceivedAt) {}
    record SensorChannelView(UUID id, UUID sourceId, UUID zoneId, String channelKey,
                             String metric, String unit, BigDecimal installationDepthM,
                             BigDecimal depthFromM, BigDecimal depthToM, String status) {}
    record LeafImageView(UUID id, UUID cycleId, String fileUri,
                         Instant capturedAt, Instant uploadedAt,
                         String processingStatus, String modelVersion,
                         String predictedClass, BigDecimal confidence,
                         Instant inferredAt) {}

    @GetMapping("/zones/{zoneId}/sensor-channels")
    @Transactional(readOnly = true)
    @Operation(summary = "List sensor channels and representative depths for a zone")
    List<SensorChannelView> sensorChannels(@PathVariable UUID zoneId, Principal principal) {
        requireOwnedZone(zoneId, principal);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(
            "SELECT id, source_id, zone_id, channel_key, metric, unit, installation_depth_m, "
                + "depth_from_m, depth_to_m, status FROM sensor_channel WHERE zone_id = :zoneId "
                + "ORDER BY depth_from_m NULLS FIRST, channel_key")
            .setParameter("zoneId", zoneId).getResultList();
        return rows.stream().map(r -> new SensorChannelView(
            UUID.fromString(r[0].toString()), UUID.fromString(r[1].toString()),
            UUID.fromString(r[2].toString()), r[3].toString(), r[4].toString(),
            r[5].toString(), (BigDecimal) r[6], (BigDecimal) r[7],
            (BigDecimal) r[8], r[9].toString())).toList();
    }

    @GetMapping("/farms/{farmId}/sources")
    @Transactional(readOnly = true)
    @Operation(summary = "List data sources for a farm")
    List<SourceView> sources(@PathVariable UUID farmId, Principal principal) {
        requireOwnedFarm(farmId, principal);
        return entityManager.createQuery(
            "SELECT s FROM TelemetrySource s WHERE s.farmId = :farmId ORDER BY s.name",
            TelemetrySource.class)
            .setParameter("farmId", farmId)
            .getResultStream()
            .map(source -> new SourceView(source.id, source.name, source.sourceType, source.status))
            .toList();
    }

    @GetMapping("/farms/{farmId}/sources/status")
    @Transactional(readOnly = true)
    @Operation(summary = "Summarize valid observations and rejected messages by source")
    List<SourceStatusView> sourceStatus(@PathVariable UUID farmId, Principal principal) {
        requireOwnedFarm(farmId, principal);
        Instant since = Instant.now().minus(java.time.Duration.ofHours(24));
        return entityManager.createQuery(
            "SELECT s FROM TelemetrySource s WHERE s.farmId = :farmId ORDER BY s.name",
            TelemetrySource.class)
            .setParameter("farmId", farmId)
            .getResultStream()
            .map(source -> statusFor(source, since))
            .toList();
    }

    private SourceStatusView statusFor(TelemetrySource source, Instant since) {
        if ("API".equalsIgnoreCase(source.sourceType)) {
            Instant lastIssuedAt = entityManager.createQuery(
                "SELECT MAX(f.issuedAt) FROM Forecast f WHERE f.sourceId = :sourceId "
                    + "AND f.qualityStatus = 'VALID'", Instant.class)
                .setParameter("sourceId", source.id).getSingleResult();
            long validForecast24h = entityManager.createQuery(
                "SELECT COUNT(f) FROM Forecast f WHERE f.sourceId = :sourceId "
                    + "AND f.qualityStatus = 'VALID' AND f.issuedAt >= :since", Long.class)
                .setParameter("sourceId", source.id).setParameter("since", since).getSingleResult();
            return new SourceStatusView(source.id, source.name, source.sourceType, source.status,
                lastIssuedAt, lastIssuedAt, validForecast24h, 0L, null, null);
        }
        Instant lastObservedAt = entityManager.createQuery(
            "SELECT MAX(o.observedAt) FROM Observation o WHERE o.sourceId = :sourceId "
                + "AND o.qualityStatus = 'VALID'", Instant.class)
            .setParameter("sourceId", source.id).getSingleResult();
        Instant lastValidReceivedAt = entityManager.createQuery(
            "SELECT MAX(o.receivedAt) FROM Observation o WHERE o.sourceId = :sourceId "
                + "AND o.qualityStatus = 'VALID'", Instant.class)
            .setParameter("sourceId", source.id).getSingleResult();
        long validCount24h = entityManager.createQuery(
            "SELECT COUNT(o) FROM Observation o WHERE o.sourceId = :sourceId "
                + "AND o.qualityStatus = 'VALID' AND o.receivedAt >= :since", Long.class)
            .setParameter("sourceId", source.id).setParameter("since", since).getSingleResult();
        long rejectedCount24h = entityManager.createQuery(
            "SELECT COUNT(i) FROM ObservationIngestIssue i WHERE i.reportedSourceId = :sourceId "
                + "AND i.receivedAt >= :since", Long.class)
            .setParameter("sourceId", source.id).setParameter("since", since).getSingleResult();
        List<ObservationIngestIssue> recentIssues = entityManager.createQuery(
            "SELECT i FROM ObservationIngestIssue i WHERE i.reportedSourceId = :sourceId "
                + "ORDER BY i.receivedAt DESC", ObservationIngestIssue.class)
            .setParameter("sourceId", source.id).setMaxResults(1).getResultList();
        ObservationIngestIssue lastIssue = recentIssues.isEmpty() ? null : recentIssues.getFirst();
        return new SourceStatusView(source.id, source.name, source.sourceType, source.status,
            lastObservedAt, lastValidReceivedAt, validCount24h, rejectedCount24h,
            lastIssue == null ? null : lastIssue.receivedAt,
            lastIssue == null ? null : lastIssue.reasonCode);
    }

    @GetMapping("/zones/{zoneId}/observations/version")
    @Transactional(readOnly = true)
    @Operation(summary = "Get the latest accepted observation receipt time for a zone")
    ObservationVersionView observationVersion(@PathVariable UUID zoneId, Principal principal) {
        requireOwnedZone(zoneId, principal);
        Instant lastReceivedAt = entityManager.createQuery(
            "SELECT MAX(o.receivedAt) FROM Observation o WHERE o.zoneId = :zoneId "
                + "AND o.qualityStatus = 'VALID'", Instant.class)
            .setParameter("zoneId", zoneId).getSingleResult();
        return new ObservationVersionView(lastReceivedAt);
    }

    @GetMapping("/zones/{zoneId}/observations")
    @Transactional(readOnly = true)
    @Operation(summary = "List observations for a zone, newest first")
    List<ObservationView> observations(@PathVariable UUID zoneId,
                                       @RequestParam(required = false) String metric,
                                       @RequestParam(required = false) Instant from,
                                       @RequestParam(required = false) Instant to,
                                       @RequestParam(defaultValue = "200") int limit,
                                       Principal principal) {
        requireOwnedZone(zoneId, principal);
        if (limit < 1 || limit > 5000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 5000");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must not exceed to");
        }
        StringBuilder jpql = new StringBuilder(
            "SELECT o FROM Observation o WHERE o.zoneId = :zoneId ");
        if (metric != null && !metric.isBlank()) {
            jpql.append("AND o.metric = :metric ");
        }
        if (from != null) {
            jpql.append("AND o.observedAt >= :fromTime ");
        }
        if (to != null) {
            jpql.append("AND o.observedAt <= :toTime ");
        }
        jpql.append("ORDER BY o.observedAt DESC, o.receivedAt DESC");

        var query = entityManager.createQuery(jpql.toString(), Observation.class)
            .setParameter("zoneId", zoneId);
        if (metric != null && !metric.isBlank()) {
            query.setParameter("metric", metric.trim());
        }
        if (from != null) {
            query.setParameter("fromTime", from);
        }
        if (to != null) {
            query.setParameter("toTime", to);
        }
        return query
            .setMaxResults(limit)
            .getResultStream()
            .map(o -> new ObservationView(o.id, o.sourceId, o.zoneId, o.sensorChannelId, o.messageId,
                o.metric, o.value, o.unit, o.observedAt, o.receivedAt, o.qualityStatus))
            .toList();
    }

    @GetMapping("/zones/{zoneId}/leaf-images")
    @Transactional(readOnly = true)
    @Operation(summary = "List leaf image observations for a zone, newest first")
    List<LeafImageView> leafImages(@PathVariable UUID zoneId,
                                   @RequestParam(required = false) Instant from,
                                   @RequestParam(required = false) Instant to,
                                   Principal principal) {
        requireOwnedZone(zoneId, principal);
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must not exceed to");
        }
        StringBuilder sql = new StringBuilder(
            "SELECT li.id, li.cycle_id, li.file_uri, li.captured_at, li.uploaded_at, "
                + "li.processing_status, li.model_version, li.predicted_class, li.confidence, li.inferred_at "
                + "FROM leaf_image li JOIN crop_cycle cc ON cc.id = li.cycle_id "
                + "WHERE cc.zone_id = :zoneId ");
        if (from != null) {
            sql.append("AND li.captured_at >= :fromTime ");
        }
        if (to != null) {
            sql.append("AND li.captured_at <= :toTime ");
        }
        sql.append("ORDER BY li.captured_at DESC LIMIT 50");

        var query = entityManager.createNativeQuery(sql.toString()).setParameter("zoneId", zoneId);
        if (from != null) {
            query.setParameter("fromTime", java.sql.Timestamp.from(from));
        }
        if (to != null) {
            query.setParameter("toTime", java.sql.Timestamp.from(to));
        }

        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        return rows.stream().map(r -> new LeafImageView(
            r[0] instanceof UUID u ? u : UUID.fromString(r[0].toString()),
            r[1] instanceof UUID u ? u : UUID.fromString(r[1].toString()),
            r[2].toString(),
            toInstant(r[3]),
            toInstant(r[4]),
            r[5].toString(),
            r[6] != null ? r[6].toString() : null,
            r[7] != null ? r[7].toString() : null,
            r[8] != null ? new BigDecimal(r[8].toString()) : null,
            r[9] != null ? toInstant(r[9]) : null
        )).toList();
    }

    private static Instant toInstant(Object raw) {
        if (raw instanceof Instant i) return i;
        if (raw instanceof java.sql.Timestamp ts) return ts.toInstant();
        if (raw instanceof java.time.OffsetDateTime odt) return odt.toInstant();
        return Instant.parse(raw.toString());
    }

    private void requireOwnedFarm(UUID farmId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        boolean owned = !entityManager.createNativeQuery(
            "SELECT 1 FROM farm WHERE id = :farmId AND manager_id = :managerId")
            .setParameter("farmId", farmId).setParameter("managerId", managerId)
            .setMaxResults(1).getResultList().isEmpty();
        if (!owned) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Farm not found");
    }

    private void requireOwnedZone(UUID zoneId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        boolean owned = !entityManager.createNativeQuery(
            "SELECT 1 FROM zone JOIN farm ON farm.id = zone.farm_id "
                + "WHERE zone.id = :zoneId AND farm.manager_id = :managerId")
            .setParameter("zoneId", zoneId).setParameter("managerId", managerId)
            .setMaxResults(1).getResultList().isEmpty();
        if (!owned) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Zone not found");
    }
}

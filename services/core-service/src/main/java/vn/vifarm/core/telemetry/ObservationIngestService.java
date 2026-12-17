package vn.vifarm.core.telemetry;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ObservationIngestService {
    private static final Map<String, MetricSpec> METRICS = Map.of(
        "air_temperature", new MetricSpec("degC", null, null),
        "relative_humidity", new MetricSpec("percent", BigDecimal.ZERO, new BigDecimal("100")),
        "soil_moisture", new MetricSpec("m3/m3", BigDecimal.ZERO, BigDecimal.ONE),
        "leaf_wetness_1h", new MetricSpec("min", BigDecimal.ZERO, new BigDecimal("60")),
        "rainfall_1h", new MetricSpec("mm", BigDecimal.ZERO, null),
        "wind_speed", new MetricSpec("km/h", BigDecimal.ZERO, null));

    private final EntityManager entityManager;

    ObservationIngestService(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional
    boolean ingest(ObservationMessage message) {
        validate(message);
        TelemetrySource source = entityManager.find(TelemetrySource.class, message.sourceId());
        if (source == null) throw new IngestRejectedException("UNKNOWN_SOURCE", "Unknown source");
        if (!"ACTIVE".equals(source.status)) {
            throw new IngestRejectedException("SOURCE_INACTIVE", "Inactive source");
        }
        boolean zoneMatches = !entityManager.createNativeQuery(
            "SELECT 1 FROM zone WHERE id = :zoneId AND farm_id = :farmId AND status = 'ACTIVE'")
            .setParameter("zoneId", message.zoneId())
            .setParameter("farmId", source.farmId)
            .setMaxResults(1).getResultList().isEmpty();
        if (!zoneMatches) throw new IngestRejectedException("ZONE_MISMATCH", "Source and zone do not match");
        boolean exists = !entityManager.createQuery(
            "SELECT o.id FROM Observation o WHERE o.sourceId = :sourceId AND o.messageId = :messageId",
            java.util.UUID.class)
            .setParameter("sourceId", message.sourceId())
            .setParameter("messageId", message.messageId())
            .setMaxResults(1).getResultList().isEmpty();
        if (exists) return false;
        java.util.UUID channelId = null;
        if (message.channelKey() != null && !message.channelKey().isBlank()) {
            var channels = entityManager.createNativeQuery(
                "SELECT id FROM sensor_channel WHERE source_id = :sourceId AND zone_id = :zoneId "
                    + "AND channel_key = :channelKey AND metric = :metric AND unit = :unit "
                    + "AND status = 'ACTIVE'")
                .setParameter("sourceId", message.sourceId())
                .setParameter("zoneId", message.zoneId())
                .setParameter("channelKey", message.channelKey())
                .setParameter("metric", message.metric())
                .setParameter("unit", message.unit()).setMaxResults(1).getResultList();
            if (channels.isEmpty()) {
                throw new IngestRejectedException("UNKNOWN_CHANNEL", "Channel does not match source, zone or metric");
            }
            Object rawId = channels.getFirst();
            channelId = rawId instanceof java.util.UUID id ? id : java.util.UUID.fromString(rawId.toString());
        } else if ("soil_moisture".equals(message.metric())
            || "leaf_wetness_1h".equals(message.metric())) {
            throw new IngestRejectedException("MISSING_CHANNEL", "This metric requires a sensor channel");
        }
        entityManager.persist(new Observation(message, channelId));
        return true;
    }

    private void validate(ObservationMessage message) {
        if (message == null || message.sourceId() == null || message.zoneId() == null
            || message.messageId() == null || message.messageId().isBlank()
            || message.messageId().length() > 160 || message.metric() == null
            || message.value() == null || message.unit() == null || message.observedAt() == null) {
            throw new IngestRejectedException("MISSING_FIELD", "Missing or invalid required field");
        }
        MetricSpec spec = METRICS.get(message.metric());
        if (spec == null || !spec.unit().equals(message.unit())) {
            throw new IngestRejectedException("UNSUPPORTED_METRIC_UNIT", "Unsupported metric or unit");
        }
        if ((spec.min() != null && message.value().compareTo(spec.min()) < 0)
            || (spec.max() != null && message.value().compareTo(spec.max()) > 0)) {
            throw new IngestRejectedException("INVALID_VALUE", "Value outside supported range");
        }
        if (message.observedAt().isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            throw new IngestRejectedException("FUTURE_TIMESTAMP", "Observation time is in the future");
        }
        if (("leaf_wetness_1h".equals(message.metric()) || "rainfall_1h".equals(message.metric()))
            && !message.observedAt().equals(message.observedAt().truncatedTo(java.time.temporal.ChronoUnit.HOURS))) {
            throw new IngestRejectedException("INVALID_INTERVAL_END", "Hourly aggregate must end on the hour");
        }
    }

    private record MetricSpec(String unit, BigDecimal min, BigDecimal max) {}
}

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
        "soil_moisture", new MetricSpec("m3/m3", BigDecimal.ZERO, BigDecimal.ONE));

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
        entityManager.persist(new Observation(message));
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
    }

    private record MetricSpec(String unit, BigDecimal min, BigDecimal max) {}
}

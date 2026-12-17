package vn.vifarm.core.weather;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class WeatherService {
    static final String OPEN_METEO_SOURCE = "Open-Meteo";

    private final EntityManager entityManager;
    private final OpenMeteoClient client;

    WeatherService(EntityManager entityManager, OpenMeteoClient client) {
        this.entityManager = entityManager;
        this.client = client;
    }

    record SyncResult(UUID sourceId, Instant issuedAt, int savedCount) {}

    record ForecastView(UUID id, UUID sourceId, String metric, BigDecimal value, String unit,
                        Instant issuedAt, Instant validAt, String qualityStatus) {}
    record HistoricalView(String source, String metric, BigDecimal value, String unit,
                          Instant validAt) {}

    List<HistoricalView> historicalWeather(double latitude, double longitude,
                                           LocalDate from, LocalDate to) {
        return client.fetchHistorical(latitude, longitude, from, to).stream()
            .map(point -> new HistoricalView("OPEN_METEO_REANALYSIS", point.metric(),
                point.value(), point.unit(), point.validAt())).toList();
    }

    @Transactional
    SyncResult syncOpenMeteo(UUID farmId, double latitude, double longitude) {
        UUID sourceId = ensureOpenMeteoSource(farmId);
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<OpenMeteoClient.ForecastPoint> points = client.fetchHourly(latitude, longitude, 3);
        int saved = 0;
        for (OpenMeteoClient.ForecastPoint point : points) {
            boolean exists = !entityManager.createQuery(
                "SELECT f.id FROM Forecast f WHERE f.sourceId = :sourceId AND f.metric = :metric "
                    + "AND f.issuedAt = :issuedAt AND f.validAt = :validAt",
                UUID.class)
                .setParameter("sourceId", sourceId)
                .setParameter("metric", point.metric())
                .setParameter("issuedAt", issuedAt)
                .setParameter("validAt", point.validAt())
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
            if (!exists) {
                entityManager.persist(new Forecast(
                    sourceId, point.metric(), point.value(), point.unit(),
                    issuedAt, point.validAt(), "VALID"));
                saved++;
            }
        }
        return new SyncResult(sourceId, issuedAt, saved);
    }

    @Transactional(readOnly = true)
    List<ForecastView> listForecasts(UUID farmId, String metric, Instant from, Instant to) {
        List<UUID> sourceIds = entityManager.createNativeQuery(
            "SELECT id FROM data_source WHERE farm_id = :farmId AND source_type = 'API'")
            .setParameter("farmId", farmId)
            .getResultStream()
            .map(id -> id instanceof UUID uuid ? uuid : UUID.fromString(id.toString()))
            .toList();
        if (sourceIds.isEmpty()) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder(
            "SELECT f FROM Forecast f WHERE f.sourceId IN :sourceIds ");
        if (metric != null && !metric.isBlank()) {
            jpql.append("AND f.metric = :metric ");
        }
        if (from != null) {
            jpql.append("AND f.validAt >= :fromTime ");
        }
        if (to != null) {
            jpql.append("AND f.validAt <= :toTime ");
        }
        jpql.append("ORDER BY f.validAt ASC, f.issuedAt DESC");

        var query = entityManager.createQuery(jpql.toString(), Forecast.class)
            .setParameter("sourceIds", sourceIds);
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
            .setMaxResults(300)
            .getResultStream()
            .map(f -> new ForecastView(
                f.id, f.sourceId, f.metric, f.value, f.unit,
                f.issuedAt, f.validAt, f.qualityStatus))
            .toList();
    }

    private UUID ensureOpenMeteoSource(UUID farmId) {
        entityManager.createNativeQuery(
            "INSERT INTO data_source (farm_id, name, source_type, status) "
                + "VALUES (:farmId, :name, 'API', 'ACTIVE') "
                + "ON CONFLICT (farm_id, name) DO NOTHING")
            .setParameter("farmId", farmId)
            .setParameter("name", OPEN_METEO_SOURCE)
            .executeUpdate();
        Object rawId = entityManager.createNativeQuery(
            "SELECT id FROM data_source WHERE farm_id = :farmId AND name = :name")
            .setParameter("farmId", farmId)
            .setParameter("name", OPEN_METEO_SOURCE)
            .getSingleResult();
        return rawId instanceof UUID uuid ? uuid : UUID.fromString(rawId.toString());
    }
}

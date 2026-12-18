package vn.vifarm.core.weather;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    record ForecastPageView(List<ForecastView> items, int page, int size, long totalItems,
                            int totalPages, Instant latestIssuedAt) {}
    record HourlyForecastView(Instant validAt, BigDecimal temperature, BigDecimal humidity,
                              BigDecimal precipitation, BigDecimal windSpeed) {}
    record HourlyForecastPageView(List<HourlyForecastView> items, int page, int size,
                                  long totalItems, int totalPages, Instant latestIssuedAt) {}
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
        List<OpenMeteoClient.ForecastPoint> points = client.fetchHourly(latitude, longitude, 4);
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
            "SELECT f FROM Forecast f WHERE f.sourceId IN :sourceIds "
                + "AND f.issuedAt = (SELECT MAX(recent.issuedAt) FROM Forecast recent "
                + "WHERE recent.sourceId = f.sourceId) ");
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

    @Transactional(readOnly = true)
    ForecastPageView listForecastsPage(UUID farmId, String metric, Instant from, Instant to,
                                       int page, int size) {
        List<UUID> sourceIds = entityManager.createNativeQuery(
            "SELECT id FROM data_source WHERE farm_id = :farmId "
                + "AND source_type = 'API' AND name = :name")
            .setParameter("farmId", farmId)
            .setParameter("name", OPEN_METEO_SOURCE)
            .getResultStream()
            .map(id -> id instanceof UUID uuid ? uuid : UUID.fromString(id.toString()))
            .toList();
        if (sourceIds.isEmpty()) {
            return new ForecastPageView(List.of(), page, size, 0, 0, null);
        }
        StringBuilder where = new StringBuilder(
            " FROM Forecast f WHERE f.sourceId IN :sourceIds "
                + "AND f.issuedAt = (SELECT MAX(recent.issuedAt) FROM Forecast recent "
                + "WHERE recent.sourceId = f.sourceId) ");
        if (metric != null && !metric.isBlank()) where.append("AND f.metric = :metric ");
        if (from != null) where.append("AND f.validAt >= :fromTime ");
        if (to != null) where.append("AND f.validAt <= :toTime ");

        var countQuery = entityManager.createQuery("SELECT COUNT(f)" + where, Long.class)
            .setParameter("sourceIds", sourceIds);
        var itemQuery = entityManager.createQuery(
            "SELECT f" + where + "ORDER BY f.validAt ASC, f.metric ASC, f.id ASC", Forecast.class)
            .setParameter("sourceIds", sourceIds);
        if (metric != null && !metric.isBlank()) {
            countQuery.setParameter("metric", metric.trim());
            itemQuery.setParameter("metric", metric.trim());
        }
        if (from != null) {
            countQuery.setParameter("fromTime", from);
            itemQuery.setParameter("fromTime", from);
        }
        if (to != null) {
            countQuery.setParameter("toTime", to);
            itemQuery.setParameter("toTime", to);
        }
        long total = countQuery.getSingleResult();
        int totalPages = (int) ((total + size - 1) / size);
        Instant latestIssuedAt = entityManager.createQuery(
            "SELECT MAX(f.issuedAt) FROM Forecast f WHERE f.sourceId IN :sourceIds", Instant.class)
            .setParameter("sourceIds", sourceIds).getSingleResult();
        List<ForecastView> items = itemQuery
            .setFirstResult(page * size)
            .setMaxResults(size)
            .getResultStream()
            .map(f -> new ForecastView(f.id, f.sourceId, f.metric, f.value, f.unit,
                f.issuedAt, f.validAt, f.qualityStatus))
            .toList();
        return new ForecastPageView(items, page, size, total, totalPages, latestIssuedAt);
    }

    @Transactional(readOnly = true)
    HourlyForecastPageView listHourlyForecastsPage(UUID farmId, Instant from, Instant to,
                                                    int page, int size) {
        List<UUID> sourceIds = entityManager.createNativeQuery(
            "SELECT id FROM data_source WHERE farm_id = :farmId "
                + "AND source_type = 'API' AND name = :name")
            .setParameter("farmId", farmId)
            .setParameter("name", OPEN_METEO_SOURCE)
            .getResultStream()
            .map(id -> id instanceof UUID uuid ? uuid : UUID.fromString(id.toString()))
            .toList();
        if (sourceIds.isEmpty()) {
            return new HourlyForecastPageView(List.of(), page, size, 0, 0, null);
        }

        String where = " FROM Forecast f WHERE f.sourceId IN :sourceIds "
            + "AND f.issuedAt = (SELECT MAX(recent.issuedAt) FROM Forecast recent "
            + "WHERE recent.sourceId = f.sourceId) "
            + "AND f.validAt >= :fromTime AND f.validAt <= :toTime";
        long total = entityManager.createQuery("SELECT COUNT(DISTINCT f.validAt)" + where, Long.class)
            .setParameter("sourceIds", sourceIds)
            .setParameter("fromTime", from)
            .setParameter("toTime", to)
            .getSingleResult();
        int totalPages = (int) ((total + size - 1) / size);
        Instant latestIssuedAt = entityManager.createQuery(
            "SELECT MAX(f.issuedAt) FROM Forecast f WHERE f.sourceId IN :sourceIds", Instant.class)
            .setParameter("sourceIds", sourceIds).getSingleResult();
        List<Instant> hours = entityManager.createQuery(
            "SELECT DISTINCT f.validAt" + where + " ORDER BY f.validAt ASC", Instant.class)
            .setParameter("sourceIds", sourceIds)
            .setParameter("fromTime", from)
            .setParameter("toTime", to)
            .setFirstResult(page * size)
            .setMaxResults(size)
            .getResultList();
        if (hours.isEmpty()) {
            return new HourlyForecastPageView(List.of(), page, size, total, totalPages, latestIssuedAt);
        }
        List<Forecast> readings = entityManager.createQuery(
            "SELECT f FROM Forecast f WHERE f.sourceId IN :sourceIds "
                + "AND f.issuedAt = (SELECT MAX(recent.issuedAt) FROM Forecast recent "
                + "WHERE recent.sourceId = f.sourceId) AND f.validAt IN :hours "
                + "ORDER BY f.validAt ASC, f.metric ASC", Forecast.class)
            .setParameter("sourceIds", sourceIds)
            .setParameter("hours", hours)
            .getResultList();
        Map<Instant, Map<String, BigDecimal>> valuesByHour = new LinkedHashMap<>();
        for (Instant hour : hours) valuesByHour.put(hour, new LinkedHashMap<>());
        for (Forecast reading : readings) {
            if ("VALID".equals(reading.qualityStatus)) {
                valuesByHour.get(reading.validAt).put(reading.metric, reading.value);
            }
        }
        List<HourlyForecastView> items = new ArrayList<>();
        for (var entry : valuesByHour.entrySet()) {
            Map<String, BigDecimal> metrics = entry.getValue();
            items.add(new HourlyForecastView(entry.getKey(), metrics.get("air_temperature"),
                metrics.get("relative_humidity"), metrics.get("precipitation"),
                metrics.get("wind_speed")));
        }
        return new HourlyForecastPageView(items, page, size, total, totalPages, latestIssuedAt);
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

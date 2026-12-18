package vn.vifarm.core.weather;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class WeatherController {
    private static final double DEFAULT_LAM_DONG_LAT = 11.75;
    private static final double DEFAULT_LAM_DONG_LON = 108.50;

    private final CurrentManager currentManager;
    private final EntityManager entityManager;
    private final WeatherService weatherService;

    WeatherController(CurrentManager currentManager, EntityManager entityManager,
                      WeatherService weatherService) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
        this.weatherService = weatherService;
    }

    @PostMapping("/zones/{zoneId}/weather/sync")
    @Operation(summary = "Sync 72-hour hourly weather forecast from Open-Meteo for the zone's farm")
    WeatherService.SyncResult sync(@PathVariable UUID zoneId,
                                   @RequestParam(defaultValue = "" + DEFAULT_LAM_DONG_LAT) double latitude,
                                   @RequestParam(defaultValue = "" + DEFAULT_LAM_DONG_LON) double longitude,
                                   Principal principal) {
        UUID farmId = requireOwnedZoneFarmId(zoneId, principal);
        return weatherService.syncOpenMeteo(farmId, latitude, longitude);
    }

    @GetMapping("/zones/{zoneId}/weather")
    @Transactional(readOnly = true)
    @Operation(summary = "List weather forecasts for the zone's farm with issuedAt and validAt")
    List<WeatherService.ForecastView> list(@PathVariable UUID zoneId,
                                           @RequestParam(required = false) String metric,
                                           @RequestParam(required = false) Instant from,
                                           @RequestParam(required = false) Instant to,
                                           Principal principal) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "from must not exceed to");
        }
        UUID farmId = requireOwnedZoneFarmId(zoneId, principal);
        return weatherService.listForecasts(farmId, metric, from, to);
    }

    @GetMapping("/zones/{zoneId}/weather/page")
    @Transactional(readOnly = true)
    @Operation(summary = "Page the latest Open-Meteo forecast run for a zone's farm")
    WeatherService.ForecastPageView page(@PathVariable UUID zoneId,
                                        @RequestParam(required = false) String metric,
                                        @RequestParam(required = false) Instant from,
                                        @RequestParam(required = false) Instant to,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size,
                                        Principal principal) {
        if (page < 0 || size < 1 || size > 100 ||
            (from != null && to != null && from.isAfter(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid weather page or time range");
        }
        UUID farmId = requireOwnedZoneFarmId(zoneId, principal);
        return weatherService.listForecastsPage(farmId, metric, from, to, page, size);
    }

    @GetMapping("/zones/{zoneId}/weather/hourly/page")
    @Transactional(readOnly = true)
    @Operation(summary = "Page the latest Open-Meteo forecast by hour, with metrics in one row")
    WeatherService.HourlyForecastPageView hourlyPage(@PathVariable UUID zoneId,
                                                      @RequestParam Instant from,
                                                      @RequestParam Instant to,
                                                      @RequestParam(defaultValue = "0") int page,
                                                      @RequestParam(defaultValue = "20") int size,
                                                      Principal principal) {
        if (page < 0 || size < 1 || size > 100 || from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid weather page or time range");
        }
        UUID farmId = requireOwnedZoneFarmId(zoneId, principal);
        return weatherService.listHourlyForecastsPage(farmId, from, to, page, size);
    }

    @GetMapping("/zones/{zoneId}/weather/history")
    @Operation(summary = "Get Open-Meteo hourly historical reanalysis; not an IoT observation")
    List<WeatherService.HistoricalView> history(@PathVariable UUID zoneId,
                                                @RequestParam LocalDate from,
                                                @RequestParam LocalDate to,
                                                @RequestParam(required = false) Double latitude,
                                                @RequestParam(required = false) Double longitude,
                                                Principal principal) {
        UUID farmId = requireOwnedZoneFarmId(zoneId, principal);
        if (from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > 30) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Historical range must be between 1 and 31 days");
        }
        Object[] coordinates = (Object[]) entityManager.createNativeQuery(
            "SELECT latitude, longitude FROM farm WHERE id = :farmId")
            .setParameter("farmId", farmId).getSingleResult();
        Double lat = latitude != null ? latitude
            : coordinates[0] == null ? null : ((Number) coordinates[0]).doubleValue();
        Double lon = longitude != null ? longitude
            : coordinates[1] == null ? null : ((Number) coordinates[1]).doubleValue();
        if (lat == null || lon == null || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Farm coordinates or valid latitude and longitude are required");
        }
        return weatherService.historicalWeather(lat, lon, from, to);
    }

    private UUID requireOwnedZoneFarmId(UUID zoneId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        List<?> rows = entityManager.createNativeQuery(
            "SELECT f.id FROM zone z JOIN farm f ON f.id = z.farm_id "
                + "WHERE z.id = :zoneId AND f.manager_id = :managerId")
            .setParameter("zoneId", zoneId)
            .setParameter("managerId", managerId)
            .setMaxResults(1)
            .getResultList();
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Zone not found");
        }
        Object rawId = rows.getFirst();
        return rawId instanceof UUID uuid ? uuid : UUID.fromString(rawId.toString());
    }
}

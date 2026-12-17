package vn.vifarm.core.weather;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Component
class OpenMeteoClient {
    private final RestClient restClient;
    private final String baseUrl;
    private final String historicalUrl;

    OpenMeteoClient(RestClient.Builder builder,
                    @Value("${vifarm.weather.open-meteo-url:https://api.open-meteo.com/v1/forecast}") String baseUrl,
                    @Value("${vifarm.weather.open-meteo-history-url:https://archive-api.open-meteo.com/v1/archive}")
                    String historicalUrl) {
        this.restClient = builder.build();
        this.baseUrl = baseUrl;
        this.historicalUrl = historicalUrl;
    }

    record ForecastPoint(String metric, BigDecimal value, String unit, Instant validAt) {}

    record OpenMeteoResponse(Hourly hourly) {}

    record Hourly(
        List<String> time,
        List<Double> temperature_2m,
        List<Double> relative_humidity_2m,
        List<Double> precipitation,
        List<Double> wind_speed_10m
    ) {}

    List<ForecastPoint> fetchHourly(double latitude, double longitude, int forecastDays) {
        OpenMeteoResponse response;
        try {
            response = restClient.get()
                .uri(baseUrl + "?latitude={lat}&longitude={lon}"
                    + "&hourly=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m"
                    + "&temperature_unit=celsius&wind_speed_unit=kmh&precipitation_unit=mm"
                    + "&timezone=UTC&forecast_days={days}",
                    latitude, longitude, forecastDays)
                .retrieve()
                .body(OpenMeteoResponse.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Failed to fetch Open-Meteo forecast", ex);
        }
        return parseResponse(response);
    }

    List<ForecastPoint> fetchHistorical(double latitude, double longitude,
                                        LocalDate from, LocalDate to) {
        OpenMeteoResponse response;
        try {
            response = restClient.get()
                .uri(historicalUrl
                    + "?latitude={lat}&longitude={lon}&start_date={from}&end_date={to}"
                    + "&hourly=temperature_2m,relative_humidity_2m,precipitation,wind_speed_10m"
                    + "&temperature_unit=celsius&wind_speed_unit=kmh&precipitation_unit=mm"
                    + "&timezone=UTC",
                    latitude, longitude, from, to)
                .retrieve()
                .body(OpenMeteoResponse.class);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Failed to fetch Open-Meteo historical weather", ex);
        }
        return parseResponse(response);
    }

    static List<ForecastPoint> parseResponse(OpenMeteoResponse response) {
        if (response == null || response.hourly() == null || response.hourly().time() == null) {
            return List.of();
        }
        Hourly hourly = response.hourly();
        List<ForecastPoint> points = new ArrayList<>();
        for (int i = 0; i < hourly.time().size(); i++) {
            Instant validAt = parseUtcTime(hourly.time().get(i));
            addIfPresent(points, "air_temperature", "degC", hourly.temperature_2m(), i, validAt);
            addIfPresent(points, "relative_humidity", "percent", hourly.relative_humidity_2m(), i, validAt);
            addIfPresent(points, "precipitation", "mm", hourly.precipitation(), i, validAt);
            addIfPresent(points, "wind_speed", "km/h", hourly.wind_speed_10m(), i, validAt);
        }
        return points;
    }

    private static Instant parseUtcTime(String raw) {
        if (raw.endsWith("Z") || raw.contains("+")) {
            return Instant.parse(raw);
        }
        return LocalDateTime.parse(raw).toInstant(ZoneOffset.UTC);
    }

    private static void addIfPresent(List<ForecastPoint> points, String metric, String unit,
                                     List<Double> values, int index, Instant validAt) {
        if (values == null || index >= values.size() || values.get(index) == null) {
            return;
        }
        Double raw = values.get(index);
        if (!Double.isFinite(raw)) {
            return;
        }
        points.add(new ForecastPoint(metric, BigDecimal.valueOf(raw), unit, validAt));
    }
}

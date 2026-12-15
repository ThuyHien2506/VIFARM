package vn.vifarm.core.weather;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenMeteoClientTest {
    @Test
    void parsesHourlyForecastAndSkipsNullValues() {
        OpenMeteoClient.Hourly hourly = new OpenMeteoClient.Hourly(
            List.of("2026-12-16T00:00", "2026-12-16T01:00"),
            Arrays.asList(24.5, null),
            List.of(78.0, 80.0),
            List.of(0.0, 1.2),
            List.of(8.5, 9.0)
        );
        List<OpenMeteoClient.ForecastPoint> points =
            OpenMeteoClient.parseResponse(new OpenMeteoClient.OpenMeteoResponse(hourly));

        assertEquals(7, points.size());
        assertEquals("air_temperature", points.getFirst().metric());
        assertEquals(0, new BigDecimal("24.5").compareTo(points.getFirst().value()));
        assertEquals("degC", points.getFirst().unit());
        assertEquals(Instant.parse("2026-12-16T00:00:00Z"), points.getFirst().validAt());
    }
}

package vn.vifarm.core.weather;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

class WeatherControllerTest {
    private final CurrentManager manager = mock(CurrentManager.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final WeatherService weather = mock(WeatherService.class);
    private final WeatherController controller = new WeatherController(manager, entityManager, weather);
    private final Principal principal = () -> "manager@example.test";
    private final UUID zoneId = UUID.randomUUID();
    private final UUID farmId = UUID.randomUUID();

    private void ownedZoneWithCoordinates(Object latitude, Object longitude) {
        Query owned = mock(Query.class);
        Query coordinates = mock(Query.class);
        when(manager.id(principal)).thenReturn(UUID.randomUUID());
        when(entityManager.createNativeQuery(anyString())).thenReturn(owned, coordinates);
        when(owned.setParameter(eq("zoneId"), eq(zoneId))).thenReturn(owned);
        when(owned.setParameter(eq("managerId"), org.mockito.ArgumentMatchers.any())).thenReturn(owned);
        when(owned.setMaxResults(1)).thenReturn(owned);
        when(owned.getResultList()).thenReturn(List.of(farmId));
        when(coordinates.setParameter("farmId", farmId)).thenReturn(coordinates);
        when(coordinates.getSingleResult()).thenReturn(new Object[] {latitude, longitude});
    }

    @Test
    void synchronizesUsingFarmCoordinates() {
        ownedZoneWithCoordinates(11.75, 108.50);
        WeatherService.SyncResult result = new WeatherService.SyncResult(
            UUID.randomUUID(), Instant.parse("2026-12-20T00:00:00Z"), 72);
        when(weather.syncOpenMeteo(farmId, 11.75, 108.50)).thenReturn(result);

        assertEquals(result, controller.sync(zoneId, principal));
        verify(weather).syncOpenMeteo(farmId, 11.75, 108.50);
    }

    @Test
    void reportsMissingFarmCoordinatesBeforeCallingOpenMeteo() {
        ownedZoneWithCoordinates(null, null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
            () -> controller.sync(zoneId, principal));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatusCode());
    }
}

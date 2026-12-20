package vn.vifarm.core.risk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.security.Principal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.vifarm.core.auth.CurrentManager;

class RiskControllerTest {
    private final CurrentManager manager = mock(CurrentManager.class);
    private final EntityManager entityManager = mock(EntityManager.class);
    private final RiskService service = mock(RiskService.class);
    private final RiskController controller = new RiskController(manager, entityManager, service);
    private final Principal principal = () -> "manager@example.test";
    private final UUID farmId = UUID.randomUUID();
    private final UUID zoneId = UUID.randomUUID();
    private final UUID cycleId = UUID.randomUUID();
    private final Instant asOf = Instant.parse("2026-12-20T06:00:00Z");

    private void activeCycle() {
        Query ownership = mock(Query.class);
        Query cycles = mock(Query.class);
        when(manager.id(principal)).thenReturn(UUID.randomUUID());
        when(entityManager.createNativeQuery(anyString())).thenReturn(ownership, cycles);
        when(ownership.setParameter(eq("farmId"), eq(farmId))).thenReturn(ownership);
        when(ownership.setParameter(eq("managerId"), org.mockito.ArgumentMatchers.any()))
            .thenReturn(ownership);
        when(ownership.setMaxResults(1)).thenReturn(ownership);
        when(ownership.getResultList()).thenReturn(List.of(1));
        when(cycles.setParameter("farmId", farmId)).thenReturn(cycles);
        when(cycles.setParameter("zoneId", zoneId)).thenReturn(cycles);
        when(cycles.getResultList()).thenReturn(
            Collections.singletonList(new Object[] {cycleId, zoneId, farmId, "FLOWERING"}));
    }

    private RiskService.AssessmentView assessment(String hazardType) {
        return new RiskService.AssessmentView(UUID.randomUUID(), cycleId, null, hazardType,
            "INSUFFICIENT_DATA", asOf, null, null, null, null, List.of(), Map.of(),
            List.of(), Map.of(), "risk-v1");
    }

    @Test
    void assessesAllSixHazardsForTheSelectedActiveCycle() {
        activeCycle();
        when(service.assessHeatStress(cycleId, zoneId, farmId, "FLOWERING", asOf))
            .thenReturn(assessment("HEAT_STRESS"));
        when(service.assessWaterDeficit(cycleId, zoneId, farmId, "FLOWERING", asOf))
            .thenReturn(assessment("WATER_DEFICIT"));
        when(service.assessDisease(eq(cycleId), eq(zoneId), eq(farmId), anyString(),
            eq("FLOWERING"), eq(asOf))).thenAnswer(invocation ->
                assessment(invocation.getArgument(3)));

        RiskController.AssessAllResponse response = controller.assessAll(farmId,
            new RiskController.AssessAllRequest(asOf, zoneId), principal);

        assertEquals(asOf, response.asOf());
        assertEquals(List.of("HEAT_STRESS", "WATER_DEFICIT", "LATE_BLIGHT",
            "EARLY_BLIGHT", "LEAF_SPOT", "BACTERIAL_SPOT"),
            response.results().stream().map(RiskController.HazardAssessmentResult::hazardType).toList());
        assertEquals(6, response.results().stream()
            .filter(result -> "INSUFFICIENT_DATA".equals(result.status())).count());
    }

    @Test
    void failureOfOneHazardDoesNotSkipTheRemainingHazards() {
        activeCycle();
        when(service.assessHeatStress(cycleId, zoneId, farmId, "FLOWERING", asOf))
            .thenThrow(new IllegalStateException("broken calculation"));
        when(service.assessWaterDeficit(cycleId, zoneId, farmId, "FLOWERING", asOf))
            .thenReturn(assessment("WATER_DEFICIT"));
        when(service.assessDisease(eq(cycleId), eq(zoneId), eq(farmId), anyString(),
            eq("FLOWERING"), eq(asOf))).thenAnswer(invocation ->
                assessment(invocation.getArgument(3)));

        RiskController.AssessAllResponse response = controller.assessAll(farmId,
            new RiskController.AssessAllRequest(asOf, null), principal);

        assertEquals(6, response.results().size());
        assertEquals("FAILED", response.results().getFirst().status());
        assertNull(response.results().getFirst().assessment());
        assertEquals("INSUFFICIENT_DATA", response.results().get(5).status());
    }
}

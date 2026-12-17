package vn.vifarm.core.risk;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class RiskController {
    private final CurrentManager currentManager;
    private final EntityManager entityManager;
    private final RiskService riskService;

    RiskController(CurrentManager currentManager, EntityManager entityManager, RiskService riskService) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
        this.riskService = riskService;
    }

    record AssessRequest(Instant asOf, String hazardType) {}

    private record CycleContext(UUID cycleId, UUID zoneId, UUID farmId, String currentStage) {}

    @PostMapping("/cycles/{cycleId}/assessments")
    @Operation(summary = "Run risk assessment for HEAT_STRESS, WATER_DEFICIT or supported disease")
    RiskService.AssessmentView assess(@PathVariable UUID cycleId,
                                      @RequestBody(required = false) AssessRequest body,
                                      Principal principal) {
        CycleContext context = requireOwnedCycle(cycleId, principal);
        String hazardType = body != null && body.hazardType() != null && !body.hazardType().isBlank()
            ? body.hazardType().trim().toUpperCase() : HeatStressCalculator.HAZARD_TYPE;
        Instant asOf = body != null && body.asOf() != null ? body.asOf() : Instant.now();
        if (HeatStressCalculator.HAZARD_TYPE.equals(hazardType)) {
            return riskService.assessHeatStress(
                context.cycleId(), context.zoneId(), context.farmId(), context.currentStage(), asOf);
        }
        if (WaterDeficitCalculator.HAZARD_TYPE.equals(hazardType)) {
            return riskService.assessWaterDeficit(
                context.cycleId(), context.zoneId(), context.farmId(), context.currentStage(), asOf);
        }
        if (DiseaseRiskCalculator.supports(hazardType)) {
            return riskService.assessDisease(
                context.cycleId(), context.zoneId(), context.farmId(),
                hazardType, context.currentStage(), asOf);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported hazardType: " + hazardType);
    }

    @GetMapping("/cycles/{cycleId}/assessments")
    @Transactional(readOnly = true)
    @Operation(summary = "List risk assessments for a crop cycle")
    List<RiskService.AssessmentView> list(@PathVariable UUID cycleId,
                                          @RequestParam(required = false) String hazardType,
                                          Principal principal) {
        requireOwnedCycle(cycleId, principal);
        return riskService.listAssessments(cycleId, hazardType);
    }

    @GetMapping("/farms/{farmId}/risk-summary")
    @Transactional(readOnly = true)
    @Operation(summary = "Summarize risk assessments across a farm for dashboard and matrix views")
    RiskService.FarmRiskSummaryView farmRiskSummary(@PathVariable UUID farmId,
                                                    @RequestParam(required = false) UUID zoneId,
                                                    @RequestParam(required = false) String hazardType,
                                                    @RequestParam(required = false) Integer days,
                                                    Principal principal) {
        requireOwnedFarm(farmId, principal);
        return riskService.summarizeFarmRisk(farmId, zoneId, hazardType, days);
    }

    private void requireOwnedFarm(UUID farmId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        boolean owned = !entityManager.createNativeQuery(
            "SELECT 1 FROM farm WHERE id = :farmId AND manager_id = :managerId")
            .setParameter("farmId", farmId).setParameter("managerId", managerId)
            .setMaxResults(1).getResultList().isEmpty();
        if (!owned) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Farm not found");
        }
    }

    private CycleContext requireOwnedCycle(UUID cycleId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        List<Object[]> rows = entityManager.createNativeQuery(
            "SELECT c.id, c.zone_id, f.id, c.current_stage FROM crop_cycle c "
                + "JOIN zone z ON z.id = c.zone_id "
                + "JOIN farm f ON f.id = z.farm_id "
                + "WHERE c.id = :cycleId AND f.manager_id = :managerId")
            .setParameter("cycleId", cycleId)
            .setParameter("managerId", managerId)
            .setMaxResults(1)
            .getResultList();
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Crop cycle not found");
        }
        Object[] row = rows.getFirst();
        UUID foundCycleId = row[0] instanceof UUID u ? u : UUID.fromString(row[0].toString());
        UUID foundZoneId = row[1] instanceof UUID u ? u : UUID.fromString(row[1].toString());
        UUID foundFarmId = row[2] instanceof UUID u ? u : UUID.fromString(row[2].toString());
        return new CycleContext(foundCycleId, foundZoneId, foundFarmId, row[3].toString());
    }
}

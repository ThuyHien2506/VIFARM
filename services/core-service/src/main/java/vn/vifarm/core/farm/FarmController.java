package vn.vifarm.core.farm;

import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class FarmController {
    private final CurrentManager currentManager;
    private final EntityManager entityManager;
    private final FarmRepository farms;
    private final ZoneRepository zones;
    private final CropCycleRepository cycles;

    FarmController(CurrentManager currentManager, EntityManager entityManager,
                   FarmRepository farms, ZoneRepository zones, CropCycleRepository cycles) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
        this.farms = farms;
        this.zones = zones;
        this.cycles = cycles;
    }

    record CreateFarm(@NotBlank String name, String location, String timezone,
                      BigDecimal latitude, BigDecimal longitude) {}
    record UpdateCoordinates(@NotNull BigDecimal latitude, @NotNull BigDecimal longitude) {}
    record CreateZone(@NotBlank String name, @NotNull @Positive BigDecimal area) {}
    record CreateCycle(@NotBlank String cultivar, @NotNull LocalDate plantingDate) {}
    record UpdateStage(@NotBlank String stage) {}
    record Id(UUID id) {}
    record FarmView(UUID id, String name, String location, String timezone, String status,
                    BigDecimal latitude, BigDecimal longitude) {}
    record ZoneView(UUID id, String name, BigDecimal area, String status) {}
    record CycleView(UUID id, String cultivar, LocalDate plantingDate,
                     String currentStage, String status) {}
    record OverviewZoneRow(UUID zoneId, String zoneName, UUID cycleId, String cultivar,
                           LocalDate plantingDate, String currentStage, String cycleStatus) {}
    record ResourceSummary(long activeWorkers, long totalWorkers,
                           long readyEquipment, long totalEquipment,
                           long availableMaterials, long totalMaterials,
                           BigDecimal availableWaterLiters, BigDecimal capacityWaterLiters) {}
    record TaskProgress(long completed, long inProgress, long overdue, long pending) {}
    record MaintenanceEquipment(String name, int unavailableCount, int totalCount) {}
    record BlockedTaskItem(String title, String reason, String status) {}
    record FarmOverviewView(List<OverviewZoneRow> zones, ResourceSummary resources,
                            TaskProgress taskProgress, long pendingProposals,
                            List<String> pendingProposalTitles,
                            List<MaintenanceEquipment> maintenanceEquipment,
                            List<BlockedTaskItem> blockedTasks) {}

    private Farm ownedFarm(UUID farmId, Principal principal) {
        return farms.findByIdAndManagerId(farmId, currentManager.id(principal))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Farm not found"));
    }

    private Zone ownedZone(UUID zoneId, Principal principal) {
        Zone zone = zones.findById(zoneId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Zone not found"));
        ownedFarm(zone.farmId, principal);
        return zone;
    }

    private static void validateCoordinates(BigDecimal latitude, BigDecimal longitude) {
        if ((latitude == null) != (longitude == null)
            || (latitude != null && (latitude.compareTo(BigDecimal.valueOf(-90)) < 0
                || latitude.compareTo(BigDecimal.valueOf(90)) > 0
                || longitude.compareTo(BigDecimal.valueOf(-180)) < 0
                || longitude.compareTo(BigDecimal.valueOf(180)) > 0))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid farm coordinates");
        }
    }

    @PostMapping("/farms")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Id createFarm(@Valid @RequestBody CreateFarm body, Principal principal) {
        validateCoordinates(body.latitude(), body.longitude());
        String timezone = body.timezone() == null || body.timezone().isBlank()
            ? "Asia/Ho_Chi_Minh" : body.timezone();
        try { ZoneId.of(timezone); }
        catch (Exception ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timezone"); }
        Farm farm = farms.save(new Farm(currentManager.id(principal),
            body.name().trim(), body.location(), timezone, body.latitude(), body.longitude()));
        return new Id(farm.id);
    }

    @org.springframework.web.bind.annotation.PatchMapping("/farms/{farmId}/coordinates")
    @Transactional
    FarmView updateCoordinates(@PathVariable UUID farmId,
                               @Valid @RequestBody UpdateCoordinates body, Principal principal) {
        validateCoordinates(body.latitude(), body.longitude());
        Farm farm = ownedFarm(farmId, principal);
        farm.latitude = body.latitude();
        farm.longitude = body.longitude();
        farms.save(farm);
        return new FarmView(farm.id, farm.name, farm.location, farm.timezone, farm.status,
            farm.latitude, farm.longitude);
    }

    @GetMapping("/farms")
    @Transactional(readOnly = true)
    List<FarmView> farms(Principal principal) {
        return farms.findByManagerIdOrderByName(currentManager.id(principal)).stream()
            .map(f -> new FarmView(f.id, f.name, f.location, f.timezone, f.status,
                f.latitude, f.longitude)).toList();
    }

    @PostMapping("/farms/{farmId}/zones")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Id createZone(@PathVariable UUID farmId, @Valid @RequestBody CreateZone body,
                  Principal principal) {
        ownedFarm(farmId, principal);
        return new Id(zones.save(new Zone(farmId, body.name().trim(), body.area())).id);
    }

    @GetMapping("/farms/{farmId}/zones")
    @Transactional(readOnly = true)
    List<ZoneView> zones(@PathVariable UUID farmId, Principal principal) {
        ownedFarm(farmId, principal);
        return zones.findByFarmIdOrderByName(farmId).stream()
            .map(z -> new ZoneView(z.id, z.name, z.area, z.status)).toList();
    }

    @PostMapping("/zones/{zoneId}/cycles")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Id createCycle(@PathVariable UUID zoneId, @Valid @RequestBody CreateCycle body,
                   Principal principal) {
        ownedZone(zoneId, principal);
        return new Id(cycles.save(new CropCycle(zoneId, body.cultivar().trim(),
            body.plantingDate())).id);
    }

    @GetMapping("/zones/{zoneId}/cycles")
    @Transactional(readOnly = true)
    List<CycleView> cycles(@PathVariable UUID zoneId, Principal principal) {
        ownedZone(zoneId, principal);
        return cycles.findByZoneIdOrderByPlantingDateDesc(zoneId).stream()
            .map(c -> new CycleView(c.id, c.cultivar, c.plantingDate,
                c.currentStage, c.status)).toList();
    }

    @org.springframework.web.bind.annotation.PatchMapping("/cycles/{cycleId}/stage")
    @Transactional
    CycleView updateStage(@PathVariable UUID cycleId, @Valid @RequestBody UpdateStage body,
                          Principal principal) {
        String nextStage = body.stage().trim().toUpperCase();
        if (!List.of("INITIAL", "DEVELOPMENT", "MID_SEASON", "LATE_SEASON").contains(nextStage)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid growth stage");
        }
        CropCycle cycle = cycles.findById(cycleId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Crop cycle not found"));
        ownedZone(cycle.zoneId, principal);
        cycle.currentStage = nextStage;
        cycles.save(cycle);

        entityManager.createNativeQuery(
            "INSERT INTO growth_stage_record (cycle_id, stage, started_at) "
                + "VALUES (:cycleId, :stage, now())")
            .setParameter("cycleId", cycle.id)
            .setParameter("stage", nextStage)
            .executeUpdate();

        return new CycleView(cycle.id, cycle.cultivar, cycle.plantingDate,
            cycle.currentStage, cycle.status);
    }

    @GetMapping("/farms/{farmId}/overview")
    @Transactional(readOnly = true)
    FarmOverviewView overview(@PathVariable UUID farmId, Principal principal) {
        ownedFarm(farmId, principal);

        @SuppressWarnings("unchecked")
        List<Object[]> zoneRows = entityManager.createNativeQuery(
            "SELECT z.id, z.name, c.id, c.cultivar, c.planting_date, c.current_stage, c.status "
                + "FROM zone z "
                + "LEFT JOIN LATERAL ("
                + "  SELECT cc.id, cc.cultivar, cc.planting_date, cc.current_stage, cc.status "
                + "  FROM crop_cycle cc WHERE cc.zone_id = z.id "
                + "  ORDER BY (cc.status = 'ACTIVE') DESC, cc.planting_date DESC LIMIT 1"
                + ") c ON true "
                + "WHERE z.farm_id = :farmId ORDER BY z.name")
            .setParameter("farmId", farmId)
            .getResultList();

        List<OverviewZoneRow> overviewZones = zoneRows.stream().map(r -> new OverviewZoneRow(
            r[0] instanceof UUID u ? u : UUID.fromString(r[0].toString()),
            r[1].toString(),
            r[2] == null ? null : (r[2] instanceof UUID u ? u : UUID.fromString(r[2].toString())),
            r[3] == null ? null : r[3].toString(),
            r[4] == null ? null : ((java.sql.Date) r[4]).toLocalDate(),
            r[5] == null ? null : r[5].toString(),
            r[6] == null ? null : r[6].toString()
        )).toList();

        long activeWorkers = countLong(
            "SELECT COUNT(*) FROM worker WHERE farm_id = :farmId AND employment_status = 'ACTIVE'", farmId);
        long totalWorkers = countLong(
            "SELECT COUNT(*) FROM worker WHERE farm_id = :farmId", farmId);

        Object[] equipRow = (Object[]) entityManager.createNativeQuery(
            "SELECT COALESCE(SUM(CASE WHEN status = 'ACTIVE' THEN active_quantity ELSE 0 END), 0), "
                + "COALESCE(SUM(total_quantity), 0) "
                + "FROM equipment WHERE farm_id = :farmId")
            .setParameter("farmId", farmId)
            .getSingleResult();
        long readyEquipment = ((Number) equipRow[0]).longValue();
        long totalEquipment = ((Number) equipRow[1]).longValue();

        long availableMaterials = countLong(
            "SELECT COUNT(*) FROM material WHERE farm_id = :farmId AND status = 'ACTIVE'", farmId);
        long totalMaterials = countLong(
            "SELECT COUNT(*) FROM material WHERE farm_id = :farmId", farmId);

        Object waterFlow = entityManager.createNativeQuery(
            "SELECT COALESCE(SUM(flow_rate), 0) "
                + "FROM water_source WHERE farm_id = :farmId AND status = 'ACTIVE'")
            .setParameter("farmId", farmId)
            .getSingleResult();
        BigDecimal availWater = new BigDecimal(waterFlow.toString());
        BigDecimal capWater = availWater;

        long pendingProposals = countLong(
            "SELECT COUNT(*) FROM task_proposal tp "
                + "JOIN crop_cycle cc ON cc.id = tp.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND tp.status = 'PENDING' "
                + "AND (tp.source_type = 'RULE' OR tp.due_at <= now() + interval '12 hours')", farmId);

        long completedTasks = countLong(
            "SELECT COUNT(*) FROM task t JOIN crop_cycle cc ON cc.id = t.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND t.status = 'COMPLETED'", farmId);
        long inProgressTasks = countLong(
            "SELECT COUNT(*) FROM task t JOIN crop_cycle cc ON cc.id = t.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND t.status = 'IN_PROGRESS'", farmId);
        long overdueTasks = countLong(
            "SELECT COUNT(*) FROM task t JOIN crop_cycle cc ON cc.id = t.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND t.status IN ('INCOMPLETE','CANCELLED')", farmId);
        long pendingTasks = countLong(
            "SELECT COUNT(*) FROM task t JOIN crop_cycle cc ON cc.id = t.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND t.status = 'SCHEDULED'", farmId);

        @SuppressWarnings("unchecked")
        List<Object[]> maintRows = entityManager.createNativeQuery(
            "SELECT name, total_quantity, "
                + "CASE WHEN status = 'ACTIVE' THEN active_quantity ELSE 0 END AS ready_qty "
                + "FROM equipment WHERE farm_id = :farmId "
                + "AND (status = 'INACTIVE' OR active_quantity < total_quantity) "
                + "ORDER BY name LIMIT 5")
            .setParameter("farmId", farmId)
            .getResultList();
        List<MaintenanceEquipment> maintenanceEquipment = maintRows.stream()
            .map(r -> new MaintenanceEquipment(
                r[0].toString(),
                ((Number) r[1]).intValue() - ((Number) r[2]).intValue(),
                ((Number) r[1]).intValue()))
            .toList();

        @SuppressWarnings("unchecked")
        List<String> pendingProposalTitles = entityManager.createNativeQuery(
            "SELECT tp.title FROM task_proposal tp "
                + "JOIN crop_cycle cc ON cc.id = tp.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND tp.status = 'PENDING' "
                + "AND (tp.source_type = 'RULE' OR tp.due_at <= now() + interval '12 hours') "
                + "ORDER BY tp.earliest_start_at ASC LIMIT 5")
            .setParameter("farmId", farmId)
            .getResultList();

        @SuppressWarnings("unchecked")
        List<Object[]> blockedRows = entityManager.createNativeQuery(
            "SELECT t.title, t.incomplete_reason, t.status FROM task t "
                + "JOIN crop_cycle cc ON cc.id = t.cycle_id "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "WHERE z.farm_id = :farmId AND t.status IN ('INCOMPLETE','CANCELLED') "
                + "ORDER BY t.due_at DESC LIMIT 5")
            .setParameter("farmId", farmId)
            .getResultList();
        List<BlockedTaskItem> blockedTasks = blockedRows.stream()
            .map(r -> new BlockedTaskItem(
                r[0].toString(),
                r[1] != null ? r[1].toString() : "",
                r[2].toString()))
            .toList();

        return new FarmOverviewView(
            overviewZones,
            new ResourceSummary(activeWorkers, totalWorkers, readyEquipment, totalEquipment,
                availableMaterials, totalMaterials, availWater, capWater),
            new TaskProgress(completedTasks, inProgressTasks, overdueTasks, pendingTasks),
            pendingProposals,
            pendingProposalTitles,
            maintenanceEquipment,
            blockedTasks
        );
    }

    private long countLong(String sql, UUID farmId) {
        Object res = entityManager.createNativeQuery(sql)
            .setParameter("farmId", farmId)
            .getSingleResult();
        return ((Number) res).longValue();
    }
}

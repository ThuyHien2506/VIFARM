package vn.vifarm.core.farm;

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
    private final FarmRepository farms;
    private final ZoneRepository zones;
    private final CropCycleRepository cycles;

    FarmController(CurrentManager currentManager, FarmRepository farms,
                   ZoneRepository zones, CropCycleRepository cycles) {
        this.currentManager = currentManager;
        this.farms = farms;
        this.zones = zones;
        this.cycles = cycles;
    }

    record CreateFarm(@NotBlank String name, String location, String timezone) {}
    record CreateZone(@NotBlank String name, @NotNull @Positive BigDecimal area) {}
    record CreateCycle(@NotBlank String cultivar, @NotNull LocalDate plantingDate) {}
    record Id(UUID id) {}
    record FarmView(UUID id, String name, String location, String timezone, String status) {}
    record ZoneView(UUID id, String name, BigDecimal area, String status) {}
    record CycleView(UUID id, String cultivar, LocalDate plantingDate,
                     String currentStage, String status) {}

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

    @PostMapping("/farms")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Id createFarm(@Valid @RequestBody CreateFarm body, Principal principal) {
        String timezone = body.timezone() == null || body.timezone().isBlank()
            ? "Asia/Ho_Chi_Minh" : body.timezone();
        try { ZoneId.of(timezone); }
        catch (Exception ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timezone"); }
        Farm farm = farms.save(new Farm(currentManager.id(principal),
            body.name().trim(), body.location(), timezone));
        return new Id(farm.id);
    }

    @GetMapping("/farms")
    @Transactional(readOnly = true)
    List<FarmView> farms(Principal principal) {
        return farms.findByManagerIdOrderByName(currentManager.id(principal)).stream()
            .map(f -> new FarmView(f.id, f.name, f.location, f.timezone, f.status)).toList();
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
}

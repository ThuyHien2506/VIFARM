package vn.vifarm.core.telemetry;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api/zones/{zoneId}")
class SoilSetupController {
    private final CurrentManager currentManager;
    private final EntityManager entityManager;

    SoilSetupController(CurrentManager currentManager, EntityManager entityManager) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
    }

    record SoilLayerRequest(BigDecimal depthFromM, BigDecimal depthToM,
                            BigDecimal fieldCapacity, BigDecimal wiltingPoint,
                            String parameterSource, LocalDate sampledAt) {}
    record SoilLayerView(UUID id, BigDecimal depthFromM, BigDecimal depthToM,
                         BigDecimal fieldCapacity, BigDecimal wiltingPoint,
                         String parameterSource, LocalDate sampledAt) {}
    record ChannelRequest(UUID sourceId, String channelKey, String metric,
                          BigDecimal installationDepthM, BigDecimal depthFromM, BigDecimal depthToM) {}
    record ChannelView(UUID id, String channelKey, String metric, String unit,
                       BigDecimal installationDepthM,
                       BigDecimal depthFromM, BigDecimal depthToM) {}

    @GetMapping("/soil-layers")
    @Transactional(readOnly = true)
    @Operation(summary = "Read field capacity and wilting point by soil depth")
    List<SoilLayerView> soilLayers(@PathVariable UUID zoneId, Principal principal) {
        requireOwnedZone(zoneId, principal);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery(
            "SELECT id, depth_from_m, depth_to_m, field_capacity, wilting_point, "
                + "parameter_source, sampled_at FROM zone_soil_layer "
                + "WHERE zone_id = :zoneId ORDER BY depth_from_m")
            .setParameter("zoneId", zoneId).getResultList();
        return rows.stream().map(r -> new SoilLayerView(UUID.fromString(r[0].toString()),
            (BigDecimal) r[1], (BigDecimal) r[2], (BigDecimal) r[3], (BigDecimal) r[4],
            r[5].toString(), r[6] == null ? null : r[6] instanceof LocalDate date
                ? date : r[6] instanceof java.sql.Date sqlDate
                    ? sqlDate.toLocalDate() : LocalDate.parse(r[6].toString()))).toList();
    }

    @PutMapping("/soil-layers")
    @Transactional
    @Operation(summary = "Replace current soil layer parameters; past assessments retain snapshots")
    List<SoilLayerView> replaceSoilLayers(@PathVariable UUID zoneId,
                                          @RequestBody List<SoilLayerRequest> requested,
                                          Principal principal) {
        requireOwnedZone(zoneId, principal);
        if (requested == null || requested.isEmpty()) badRequest("At least one soil layer is required");
        if (requested.stream().anyMatch(layer -> layer == null || layer.depthFromM() == null)) {
            badRequest("Each soil layer needs a starting depth");
        }
        List<SoilLayerRequest> ordered = requested.stream()
            .sorted(Comparator.comparing(SoilLayerRequest::depthFromM)).toList();
        BigDecimal previousEnd = BigDecimal.ZERO;
        for (SoilLayerRequest layer : ordered) {
            if (layer.depthFromM() == null || layer.depthToM() == null
                || layer.fieldCapacity() == null || layer.wiltingPoint() == null
                || layer.parameterSource() == null || layer.parameterSource().isBlank()
                || layer.parameterSource().length() > 160
                || layer.depthFromM().compareTo(BigDecimal.ZERO) < 0
                || layer.depthToM().compareTo(layer.depthFromM()) <= 0
                || layer.fieldCapacity().compareTo(BigDecimal.ZERO) <= 0
                || layer.fieldCapacity().compareTo(BigDecimal.ONE) > 0
                || layer.wiltingPoint().compareTo(BigDecimal.ZERO) < 0
                || layer.wiltingPoint().compareTo(layer.fieldCapacity()) >= 0
                || layer.depthFromM().compareTo(previousEnd) < 0) {
                badRequest("Invalid or overlapping soil layer");
            }
            previousEnd = layer.depthToM();
        }
        entityManager.createNativeQuery("DELETE FROM zone_soil_layer WHERE zone_id = :zoneId")
            .setParameter("zoneId", zoneId).executeUpdate();
        for (SoilLayerRequest layer : ordered) {
            entityManager.createNativeQuery(
                "INSERT INTO zone_soil_layer (zone_id, depth_from_m, depth_to_m, "
                    + "field_capacity, wilting_point, parameter_source, sampled_at) "
                    + "VALUES (:zoneId, :fromM, :toM, :fc, :wp, :source, :sampledAt)")
                .setParameter("zoneId", zoneId)
                .setParameter("fromM", layer.depthFromM())
                .setParameter("toM", layer.depthToM())
                .setParameter("fc", layer.fieldCapacity())
                .setParameter("wp", layer.wiltingPoint())
                .setParameter("source", layer.parameterSource())
                .setParameter("sampledAt", layer.sampledAt()).executeUpdate();
        }
        return soilLayers(zoneId, principal);
    }

    @PostMapping("/sensor-channels")
    @Transactional
    @Operation(summary = "Register a soil moisture or hourly leaf wetness sensor channel")
    ChannelView registerChannel(@PathVariable UUID zoneId, @RequestBody ChannelRequest request,
                                Principal principal) {
        UUID farmId = requireOwnedZone(zoneId, principal);
        if (request == null || request.sourceId() == null || request.channelKey() == null
            || request.channelKey().isBlank() || request.channelKey().length() > 120) {
            badRequest("Invalid channel key or source");
        }
        String unit;
        if ("soil_moisture".equals(request.metric())) {
            unit = "m3/m3";
            if (request.depthFromM() == null || request.depthToM() == null
                || request.installationDepthM() == null
                || request.depthFromM().compareTo(BigDecimal.ZERO) < 0
                || request.depthToM().compareTo(request.depthFromM()) <= 0
                || request.installationDepthM().compareTo(request.depthFromM()) < 0
                || request.installationDepthM().compareTo(request.depthToM()) >= 0) {
                badRequest("Soil channel requires a valid representative depth range");
            }
        } else if ("leaf_wetness_1h".equals(request.metric())) {
            unit = "min";
            if (request.installationDepthM() != null || request.depthFromM() != null
                || request.depthToM() != null) {
                badRequest("Leaf wetness channel has no soil depth");
            }
        } else {
            badRequest("Only soil_moisture and leaf_wetness_1h require registered channels");
            return null;
        }
        boolean validSource = !entityManager.createNativeQuery(
            "SELECT 1 FROM data_source WHERE id = :sourceId AND farm_id = :farmId AND status = 'ACTIVE'")
            .setParameter("sourceId", request.sourceId())
            .setParameter("farmId", farmId).setMaxResults(1).getResultList().isEmpty();
        if (!validSource) badRequest("Active source not found in this farm");
        boolean duplicate = !entityManager.createNativeQuery(
            "SELECT 1 FROM sensor_channel WHERE source_id = :sourceId AND channel_key = :channelKey")
            .setParameter("sourceId", request.sourceId())
            .setParameter("channelKey", request.channelKey()).setMaxResults(1).getResultList().isEmpty();
        if (duplicate) throw new ResponseStatusException(HttpStatus.CONFLICT, "Channel key already exists");
        UUID id = UUID.randomUUID();
        entityManager.createNativeQuery(
            "INSERT INTO sensor_channel (id, source_id, zone_id, channel_key, metric, unit, "
                + "installation_depth_m, depth_from_m, depth_to_m) "
                + "VALUES (:id, :sourceId, :zoneId, :channelKey, :metric, :unit, "
                + ":installationDepth, :fromM, :toM)")
            .setParameter("id", id).setParameter("sourceId", request.sourceId())
            .setParameter("zoneId", zoneId).setParameter("channelKey", request.channelKey())
            .setParameter("metric", request.metric()).setParameter("unit", unit)
            .setParameter("installationDepth", request.installationDepthM())
            .setParameter("fromM", request.depthFromM())
            .setParameter("toM", request.depthToM()).executeUpdate();
        return new ChannelView(id, request.channelKey(), request.metric(), unit,
            request.installationDepthM(),
            request.depthFromM(), request.depthToM());
    }

    private UUID requireOwnedZone(UUID zoneId, Principal principal) {
        List<?> rows = entityManager.createNativeQuery(
            "SELECT z.farm_id FROM zone z JOIN farm f ON f.id = z.farm_id "
                + "WHERE z.id = :zoneId AND f.manager_id = :managerId")
            .setParameter("zoneId", zoneId)
            .setParameter("managerId", currentManager.id(principal))
            .setMaxResults(1).getResultList();
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Zone not found");
        return UUID.fromString(rows.getFirst().toString());
    }

    private static void badRequest(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}

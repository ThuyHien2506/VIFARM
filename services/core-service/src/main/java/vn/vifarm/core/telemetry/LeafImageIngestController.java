package vn.vifarm.core.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.security.Principal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class LeafImageIngestController {
    private static final List<String> AI_CLASSES = List.of(
        "late_blight", "early_blight", "bacterial_spot", "tylcv",
        "spider_mite", "leaf_mold", "septoria", "target_spot", "healthy", "other"
    );

    private final CurrentManager currentManager;
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;
    private final String aiServiceUrl;

    LeafImageIngestController(CurrentManager currentManager,
                              EntityManager entityManager,
                              ObjectMapper objectMapper,
                              @Value("${VIFARM_AI_URL:}") String aiServiceUrl) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
        this.aiServiceUrl = aiServiceUrl;
    }

    record DevImageResultRequest(
        UUID cycleId,
        String fileUri,
        Instant capturedAt,
        String predictedClass,
        BigDecimal confidence,
        Map<String, Double> classScores,
        String modelVersion
    ) {}

    record LeafImageResultView(
        UUID id,
        UUID cycleId,
        String fileUri,
        Instant capturedAt,
        Instant uploadedAt,
        String processingStatus,
        String modelVersion,
        String predictedClass,
        BigDecimal confidence,
        Map<String, Double> classScores,
        Instant inferredAt
    ) {}

    @PostMapping("/dev/image-results")
    @Transactional
    @Operation(summary = "Ingest simulated or external AI leaf image result into leaf_image")
    LeafImageResultView ingestResult(@RequestBody DevImageResultRequest body, Principal principal) {
        if (body == null || body.cycleId() == null || body.predictedClass() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cycleId and predictedClass are required");
        }
        UUID managerId = requireOwnedCycleManager(body.cycleId(), principal);
        Instant capturedAt = body.capturedAt() != null ? body.capturedAt() : Instant.now();
        String fileUri = body.fileUri() != null && !body.fileUri().isBlank()
            ? body.fileUri().trim() : "leaf-sample.jpg";
        String modelVersion = body.modelVersion() != null && !body.modelVersion().isBlank()
            ? body.modelVersion().trim() : "convnext_base-calib-v1";
        BigDecimal confidence = body.confidence() != null
            ? body.confidence() : BigDecimal.valueOf(0.85);
        Map<String, Double> scores = body.classScores() != null && !body.classScores().isEmpty()
            ? body.classScores() : defaultScores(body.predictedClass(), confidence.doubleValue());

        return saveLeafImage(body.cycleId(), managerId, fileUri, capturedAt,
            modelVersion, body.predictedClass(), confidence, scores, Instant.now());
    }

    @PostMapping(value = "/cycles/{cycleId}/leaf-images/analyze", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    @Operation(summary = "Upload a leaf image, run AI classification (or dev fallback), and save result")
    LeafImageResultView analyzeImage(@PathVariable UUID cycleId,
                                     @RequestParam("file") MultipartFile file,
                                     @RequestParam(required = false) Instant capturedAt,
                                     Principal principal) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image file is required");
        }
        UUID managerId = requireOwnedCycleManager(cycleId, principal);
        Instant effectiveCaptured = capturedAt != null ? capturedAt : Instant.now();
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "leaf.jpg";

        AiPrediction prediction = callAiOrFallback(file, filename);
        return saveLeafImage(cycleId, managerId, "uploads/" + filename, effectiveCaptured,
            prediction.modelVersion(), prediction.predictedClass(),
            BigDecimal.valueOf(prediction.confidence()), prediction.classScores(), Instant.now());
    }

    private record AiPrediction(
        String modelVersion,
        String predictedClass,
        double confidence,
        Map<String, Double> classScores
    ) {}

    @SuppressWarnings("unchecked")
    private AiPrediction callAiOrFallback(MultipartFile file, String filename) {
        if (aiServiceUrl != null && !aiServiceUrl.isBlank()) {
            try {
                MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
                byte[] bytes = file.getBytes();
                parts.add("file", new ByteArrayResource(bytes) {
                    @Override
                    public String getFilename() {
                        return filename;
                    }
                });
                Map<String, Object> resp = RestClient.create(aiServiceUrl)
                    .post()
                    .uri("/predict")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(parts)
                    .retrieve()
                    .body(Map.class);
                if (resp != null && resp.get("predictedClass") != null) {
                    Map<String, Double> parsedScores = new LinkedHashMap<>();
                    Object rawScores = resp.get("classScores");
                    if (rawScores instanceof Map<?, ?> m) {
                        for (Map.Entry<?, ?> e : m.entrySet()) {
                            if (e.getValue() instanceof Number n) {
                                parsedScores.put(e.getKey().toString(), n.doubleValue());
                            }
                        }
                    }
                    double conf = resp.get("confidence") instanceof Number n ? n.doubleValue() : 0.85;
                    String mv = resp.get("modelVersion") != null ? resp.get("modelVersion").toString() : "convnext_base";
                    return new AiPrediction(mv, resp.get("predictedClass").toString(), conf, parsedScores);
                }
            } catch (Exception ignored) {
                // Fall back to deterministic dev output when AI service is not running
            }
        }
        String lower = filename.toLowerCase();
        String predicted = lower.contains("late") || lower.contains("moc") ? "late_blight"
            : lower.contains("early") || lower.contains("vong") ? "early_blight"
            : lower.contains("tylcv") || lower.contains("xoan") ? "tylcv"
            : lower.contains("septoria") || lower.contains("dom") ? "septoria"
            : "healthy";
        double conf = 0.84;
        return new AiPrediction("dev-local-fallback", predicted, conf, defaultScores(predicted, conf));
    }

    private static Map<String, Double> defaultScores(String predictedClass, double confidence) {
        Map<String, Double> map = new LinkedHashMap<>();
        double rem = Math.max(0.0, 1.0 - confidence) / (AI_CLASSES.size() - 1);
        for (String cls : AI_CLASSES) {
            map.put(cls, cls.equals(predictedClass) ? confidence : Math.round(rem * 10000.0) / 10000.0);
        }
        return map;
    }

    private LeafImageResultView saveLeafImage(UUID cycleId, UUID uploadedBy, String fileUri,
                                              Instant capturedAt, String modelVersion,
                                              String predictedClass, BigDecimal confidence,
                                              Map<String, Double> classScores, Instant inferredAt) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        String scoresJson;
        try {
            scoresJson = objectMapper.writeValueAsString(classScores);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to serialize classScores");
        }
        entityManager.createNativeQuery(
            "INSERT INTO leaf_image (id, cycle_id, uploaded_by, file_uri, captured_at, uploaded_at, "
                + "processing_status, model_version, predicted_class, confidence, class_scores, inferred_at) "
                + "VALUES (:id, :cycleId, :uploadedBy, :fileUri, :capturedAt, :uploadedAt, "
                + "'SUCCEEDED', :modelVersion, :predictedClass, :confidence, CAST(:scores AS jsonb), :inferredAt)")
            .setParameter("id", id)
            .setParameter("cycleId", cycleId)
            .setParameter("uploadedBy", uploadedBy)
            .setParameter("fileUri", fileUri)
            .setParameter("capturedAt", Timestamp.from(capturedAt))
            .setParameter("uploadedAt", Timestamp.from(now))
            .setParameter("modelVersion", modelVersion)
            .setParameter("predictedClass", predictedClass)
            .setParameter("confidence", confidence)
            .setParameter("scores", scoresJson)
            .setParameter("inferredAt", Timestamp.from(inferredAt))
            .executeUpdate();

        return new LeafImageResultView(id, cycleId, fileUri, capturedAt, now,
            "SUCCEEDED", modelVersion, predictedClass, confidence, classScores, inferredAt);
    }

    private UUID requireOwnedCycleManager(UUID cycleId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        boolean owned = !entityManager.createNativeQuery(
            "SELECT 1 FROM crop_cycle cc "
                + "JOIN zone z ON z.id = cc.zone_id "
                + "JOIN farm f ON f.id = z.farm_id "
                + "WHERE cc.id = :cycleId AND f.manager_id = :managerId")
            .setParameter("cycleId", cycleId)
            .setParameter("managerId", managerId)
            .setMaxResults(1)
            .getResultList().isEmpty();
        if (!owned) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Crop cycle not found");
        }
        return managerId;
    }
}

package vn.vifarm.core.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.Principal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.vifarm.core.auth.CurrentManager;

@RestController
@RequestMapping("/api")
class LeafImageIngestController {
    private static final Logger log = LoggerFactory.getLogger(LeafImageIngestController.class);
    private static final long MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private static final List<String> AI_CLASSES = List.of(
        "late_blight", "early_blight", "bacterial_spot", "tylcv",
        "spider_mite", "leaf_mold", "septoria", "target_spot", "healthy", "other"
    );

    private final CurrentManager currentManager;
    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;
    private final String aiServiceUrl;
    private final Path imageStoragePath;

    LeafImageIngestController(CurrentManager currentManager,
                              EntityManager entityManager,
                              ObjectMapper objectMapper,
                              @Value("${VIFARM_AI_URL:}") String aiServiceUrl,
                              @Value("${VIFARM_IMAGE_STORAGE_PATH:./data/leaf-images}") String imageStoragePath) {
        this.currentManager = currentManager;
        this.entityManager = entityManager;
        this.objectMapper = objectMapper;
        this.aiServiceUrl = aiServiceUrl;
        this.imageStoragePath = Path.of(imageStoragePath).toAbsolutePath().normalize();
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
        String modelVersion = "dev-simulated-v1";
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
        if (file.getSize() > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Image exceeds 10 MB");
        }
        UUID managerId = requireOwnedCycleManager(cycleId, principal);
        Instant effectiveCaptured = capturedAt != null ? capturedAt : Instant.now();
        byte[] bytes;
        try { bytes = file.getBytes(); }
        catch (IOException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read image", ex); }
        String extension = imageExtension(bytes);
        AiPrediction prediction = callAiOrFallback(file, "leaf." + extension);
        String storedName = UUID.randomUUID() + "." + extension;
        Path target = imageStoragePath.resolve(storedName);
        try {
            Files.createDirectories(imageStoragePath);
            Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
            LeafImageResultView saved = saveLeafImage(cycleId, managerId, "stored/" + storedName, effectiveCaptured,
                prediction.modelVersion(), prediction.predictedClass(),
                BigDecimal.valueOf(prediction.confidence()), prediction.classScores(), Instant.now());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        try { Files.deleteIfExists(target); } catch (IOException ignored) { }
                    }
                }
            });
            return saved;
        } catch (Exception ex) {
            try { Files.deleteIfExists(target); } catch (IOException ignored) { }
            if (ex instanceof ResponseStatusException response) throw response;
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Cannot save image", ex);
        }
    }

    @GetMapping("/leaf-images/{imageId}/file")
    @Operation(summary = "View a stored leaf image from an owned crop cycle")
    ResponseEntity<FileSystemResource> imageFile(@PathVariable UUID imageId, Principal principal) {
        UUID managerId = currentManager.id(principal);
        List<?> rows = entityManager.createNativeQuery(
            "SELECT li.file_uri FROM leaf_image li JOIN crop_cycle c ON c.id = li.cycle_id "
                + "JOIN zone z ON z.id = c.zone_id JOIN farm f ON f.id = z.farm_id "
                + "WHERE li.id = :imageId AND f.manager_id = :managerId")
            .setParameter("imageId", imageId).setParameter("managerId", managerId)
            .setMaxResults(1).getResultList();
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image not found");
        String uri = rows.getFirst().toString();
        if (!uri.matches("stored/[0-9a-fA-F-]{36}\\.(jpg|png)")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image file is unavailable");
        }
        Path path = imageStoragePath.resolve(uri.substring("stored/".length())).normalize();
        if (!path.startsWith(imageStoragePath) || !Files.isRegularFile(path)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Image file is unavailable");
        }
        MediaType type = uri.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok().contentType(type).body(new FileSystemResource(path));
    }

    private static String imageExtension(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xff && (bytes[1] & 0xff) == 0xd8
            && (bytes[2] & 0xff) == 0xff) return "jpg";
        if (bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P'
            && bytes[2] == 'N' && bytes[3] == 'G') return "png";
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only JPEG and PNG images are supported");
    }

    private record AiPrediction(
        String modelVersion,
        String predictedClass,
        double confidence,
        Map<String, Double> classScores
    ) {}

    @SuppressWarnings("unchecked")
    private AiPrediction callAiOrFallback(MultipartFile file, String filename) {
        if (aiServiceUrl == null || aiServiceUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "AI service URL is not configured");
        }
        try {
                byte[] bytes = file.getBytes();
                String boundary = "vifarm-" + UUID.randomUUID();
                ByteArrayOutputStream payload = new ByteArrayOutputStream();
                payload.writeBytes(("--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: " + (filename.endsWith(".png") ? "image/png" : "image/jpeg")
                    + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                payload.writeBytes(bytes);
                payload.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                HttpRequest request = HttpRequest.newBuilder(URI.create(aiServiceUrl + "/predict"))
                    .version(HttpClient.Version.HTTP_1_1)
                    .timeout(Duration.ofSeconds(90))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload.toByteArray()))
                    .build();
                HttpResponse<String> response = HttpClient.newBuilder()
                    .version(HttpClient.Version.HTTP_1_1).build().send(request,
                    HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() != 200) {
                    log.warn("AI response status={}, body={}", response.statusCode(), response.body());
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service request failed");
                }
                Map<String, Object> resp = objectMapper.readValue(response.body(), Map.class);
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
                    if (mv.contains("fallback") || mv.contains("unloaded")) {
                        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "AI model is not loaded; refusing simulated prediction");
                    }
                    return new AiPrediction(mv, resp.get("predictedClass").toString(), conf, parsedScores);
                }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI response is missing predictedClass");
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI service request failed", exception);
        }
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

package vn.vifarm.core.telemetry;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.integration.annotation.ServiceActivator;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "vifarm.mqtt.enabled", havingValue = "true")
class MqttObservationHandler {
    private static final Logger log = LoggerFactory.getLogger(MqttObservationHandler.class);
    private final ObjectMapper objectMapper;
    private final ObservationIngestService observations;
    private final ObservationIssueRecorder issues;

    MqttObservationHandler(ObjectMapper objectMapper, ObservationIngestService observations,
                           ObservationIssueRecorder issues) {
        this.objectMapper = objectMapper;
        this.observations = observations;
        this.issues = issues;
    }

    @ServiceActivator(inputChannel = "observationMqttChannel")
    public void handle(Message<String> mqttMessage) {
        JsonNode payload = null;
        try {
            payload = objectMapper.readTree(mqttMessage.getPayload());
            if (payload == null || !payload.isObject()) {
                throw new IngestRejectedException("MALFORMED_PAYLOAD", "Expected a JSON object");
            }
            ObservationMessage message = objectMapper.treeToValue(payload, ObservationMessage.class);
            if (!observations.ingest(message)) log.info("Ignored duplicate observation: {}", message.messageId());
        } catch (JsonProcessingException ex) {
            recordIssue(payload, "MALFORMED_PAYLOAD");
        } catch (IngestRejectedException ex) {
            recordIssue(payload, ex.reasonCode());
        } catch (RuntimeException ex) {
            log.error("MQTT observation processing failed; message was not classified as invalid data", ex);
            throw ex;
        }
    }

    private void recordIssue(JsonNode payload, String reasonCode) {
        UUID sourceId = uuidField(payload, "sourceId");
        UUID zoneId = uuidField(payload, "zoneId");
        String messageId = textField(payload, "messageId");
        issues.record(sourceId, zoneId, messageId, reasonCode);
        log.warn("Rejected MQTT observation: reason={}, sourceId={}, messageId={}",
            reasonCode, sourceId, messageId);
    }

    private UUID uuidField(JsonNode payload, String field) {
        String value = textField(payload, field);
        if (value == null) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private String textField(JsonNode payload, String field) {
        if (payload == null || !payload.path(field).isTextual()) return null;
        String value = payload.path(field).textValue();
        return value.length() <= 160 ? value : null;
    }
}

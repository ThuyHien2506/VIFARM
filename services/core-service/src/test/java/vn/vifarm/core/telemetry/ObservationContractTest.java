package vn.vifarm.core.telemetry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.support.MessageBuilder;

class ObservationContractTest {
    @Test
    void mqttPayloadDeserializesWithOffsetTime() throws Exception {
        String json = """
            {"sourceId":"00000000-0000-0000-0000-000000000001",
             "zoneId":"00000000-0000-0000-0000-000000000002",
             "messageId":"sample-1","metric":"air_temperature",
             "value":"29.5","unit":"degC",
             "observedAt":"2026-12-15T08:00:00+07:00"}
            """;
        ObservationMessage message = new ObjectMapper().findAndRegisterModules()
            .readValue(json, ObservationMessage.class);
        assertEquals(Instant.parse("2026-12-15T01:00:00Z"), message.observedAt());
        assertEquals(new BigDecimal("29.5"), message.value());
    }

    @Test
    void soilObservationCarriesTheRegisteredChannelKey() throws Exception {
        String json = """
            {"sourceId":"00000000-0000-0000-0000-000000000001",
             "zoneId":"00000000-0000-0000-0000-000000000002",
             "messageId":"soil-1","metric":"soil_moisture",
             "value":0.11,"unit":"m3/m3",
             "observedAt":"2026-12-15T08:00:00+07:00",
             "channelKey":"soil-10cm"}
            """;
        ObservationMessage message = new ObjectMapper().findAndRegisterModules()
            .readValue(json, ObservationMessage.class);
        assertEquals("soil-10cm", message.channelKey());
    }

    @Test
    void invalidMetricUnitIsRejectedBeforeStorage() {
        ObservationIngestService service = new ObservationIngestService(mock(EntityManager.class));
        ObservationMessage message = new ObservationMessage(UUID.randomUUID(), UUID.randomUUID(),
            "sample-2", "air_temperature", new BigDecimal("29.5"), "percent", Instant.now(), null);
        assertThrows(IllegalArgumentException.class, () -> service.ingest(message));
    }

    @Test
    void missingValueAndOutOfRangeHumidityAreRejected() {
        ObservationIngestService service = new ObservationIngestService(mock(EntityManager.class));
        UUID source = UUID.randomUUID();
        UUID zone = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "missing", "relative_humidity",
                null, "percent", Instant.now(), null)));
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "over-range", "relative_humidity",
                new BigDecimal("130"), "percent", Instant.now(), null)));
    }

    @Test
    void invalidHourlyLeafAndRainMeasurementsAreRejectedBeforeStorage() {
        ObservationIngestService service = new ObservationIngestService(mock(EntityManager.class));
        UUID source = UUID.randomUUID();
        UUID zone = UUID.randomUUID();
        Instant hourEnd = Instant.parse("2026-12-17T08:00:00Z");
        assertThrows(IngestRejectedException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "leaf-61", "leaf_wetness_1h",
                new BigDecimal("61"), "min", hourEnd, "leaf-channel")));
        assertThrows(IngestRejectedException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "rain-negative", "rainfall_1h",
                new BigDecimal("-1"), "mm", hourEnd, null)));
        assertThrows(IngestRejectedException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "rain-unaligned", "rainfall_1h",
                new BigDecimal("2"), "mm", hourEnd.plusSeconds(60), null)));
    }

    @Test
    void futureObservationAndUnknownSourceAreRejected() {
        ObservationIngestService service = new ObservationIngestService(mock(EntityManager.class));
        UUID source = UUID.randomUUID();
        UUID zone = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "future", "air_temperature",
                new BigDecimal("30"), "degC", Instant.now().plusSeconds(600), null)));
        assertThrows(IllegalArgumentException.class, () -> service.ingest(
            new ObservationMessage(source, zone, "unknown-source", "air_temperature",
                new BigDecimal("30"), "degC", Instant.now(), null)));
    }

    @Test
    void malformedPayloadRecordsOnlyReadableMetadata() {
        ObservationIssueRecorder issues = mock(ObservationIssueRecorder.class);
        MqttObservationHandler handler = new MqttObservationHandler(
            new ObjectMapper().findAndRegisterModules(), mock(ObservationIngestService.class), issues);
        handler.handle(MessageBuilder.withPayload("""
            {"sourceId":"00000000-0000-0000-0000-000000000001",
             "messageId":"broken-1","observedAt":"not-a-time"}
            """).build());
        verify(issues).record(UUID.fromString("00000000-0000-0000-0000-000000000001"),
            null, "broken-1", "MALFORMED_PAYLOAD");
    }

    @Test
    void validationFailureIsRecordedButStorageFailurePropagates() {
        ObservationIngestService observations = mock(ObservationIngestService.class);
        ObservationIssueRecorder issues = mock(ObservationIssueRecorder.class);
        MqttObservationHandler handler = new MqttObservationHandler(
            new ObjectMapper().findAndRegisterModules(), observations, issues);
        String payload = """
            {"sourceId":"00000000-0000-0000-0000-000000000001",
             "zoneId":"00000000-0000-0000-0000-000000000002",
             "messageId":"sample-1","metric":"air_temperature",
             "value":29.5,"unit":"degC","observedAt":"2026-12-15T01:00:00Z"}
            """;
        when(observations.ingest(org.mockito.ArgumentMatchers.any()))
            .thenThrow(new IngestRejectedException("UNKNOWN_SOURCE", "Unknown source"))
            .thenThrow(new IllegalStateException("Database unavailable"));
        handler.handle(MessageBuilder.withPayload(payload).build());
        verify(issues).record(UUID.fromString("00000000-0000-0000-0000-000000000001"),
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            "sample-1", "UNKNOWN_SOURCE");
        assertThrows(IllegalStateException.class,
            () -> handler.handle(MessageBuilder.withPayload(payload).build()));
        org.mockito.Mockito.verifyNoMoreInteractions(issues);
    }

    @Test
    void duplicateMessageDoesNotCreateAnIssue() {
        ObservationIngestService observations = mock(ObservationIngestService.class);
        ObservationIssueRecorder issues = mock(ObservationIssueRecorder.class);
        MqttObservationHandler handler = new MqttObservationHandler(
            new ObjectMapper().findAndRegisterModules(), observations, issues);
        handler.handle(MessageBuilder.withPayload("""
            {"sourceId":"00000000-0000-0000-0000-000000000001",
             "zoneId":"00000000-0000-0000-0000-000000000002",
             "messageId":"duplicate-1","metric":"air_temperature",
             "value":29.5,"unit":"degC","observedAt":"2026-12-15T01:00:00Z"}
            """).build());
        verifyNoInteractions(issues);
    }
}

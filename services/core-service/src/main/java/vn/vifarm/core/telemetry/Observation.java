package vn.vifarm.core.telemetry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "observation")
class Observation {
    @Id
    UUID id;
    @Column(name = "source_id", nullable = false)
    UUID sourceId;
    @Column(name = "zone_id", nullable = false)
    UUID zoneId;
    @Column(name = "sensor_channel_id")
    UUID sensorChannelId;
    @Column(name = "message_id", nullable = false)
    String messageId;
    @Column(nullable = false)
    String metric;
    @Column(nullable = false)
    BigDecimal value;
    @Column(nullable = false)
    String unit;
    @Column(name = "observed_at", nullable = false)
    Instant observedAt;
    @Column(name = "received_at", nullable = false)
    Instant receivedAt;
    @Column(name = "quality_status", nullable = false)
    String qualityStatus;

    protected Observation() {}

    Observation(ObservationMessage message, UUID sensorChannelId) {
        id = UUID.randomUUID();
        sourceId = message.sourceId();
        zoneId = message.zoneId();
        this.sensorChannelId = sensorChannelId;
        messageId = message.messageId();
        metric = message.metric();
        value = message.value();
        unit = message.unit();
        observedAt = message.observedAt();
        receivedAt = Instant.now();
        qualityStatus = "VALID";
    }
}

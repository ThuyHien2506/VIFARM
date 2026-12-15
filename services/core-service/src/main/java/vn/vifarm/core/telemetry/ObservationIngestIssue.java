package vn.vifarm.core.telemetry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "observation_ingest_issue")
class ObservationIngestIssue {
    @Id
    UUID id;
    @Column(name = "reported_source_id")
    UUID reportedSourceId;
    @Column(name = "reported_zone_id")
    UUID reportedZoneId;
    @Column(name = "message_id", length = 160)
    String messageId;
    @Column(name = "reason_code", nullable = false, length = 48)
    String reasonCode;
    @Column(name = "received_at", nullable = false)
    Instant receivedAt;

    protected ObservationIngestIssue() {}

    ObservationIngestIssue(UUID sourceId, UUID zoneId, String messageId, String reasonCode) {
        id = UUID.randomUUID();
        reportedSourceId = sourceId;
        reportedZoneId = zoneId;
        this.messageId = messageId != null && messageId.length() <= 160 ? messageId : null;
        this.reasonCode = reasonCode;
        receivedAt = Instant.now();
    }
}

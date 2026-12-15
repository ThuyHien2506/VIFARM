package vn.vifarm.core.telemetry;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "data_source")
class TelemetrySource {
    @Id
    UUID id;
    @Column(name = "farm_id", nullable = false)
    UUID farmId;
    @Column(nullable = false)
    String name;
    @Column(name = "source_type", nullable = false)
    String sourceType;
    @Column(nullable = false)
    String status;

    protected TelemetrySource() {}
}

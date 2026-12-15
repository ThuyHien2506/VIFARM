package vn.vifarm.core.weather;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "forecast")
class Forecast {
    @Id
    UUID id;

    @Column(name = "source_id", nullable = false)
    UUID sourceId;

    @Column(nullable = false)
    String metric;

    @Column(nullable = false)
    BigDecimal value;

    @Column(nullable = false)
    String unit;

    @Column(name = "issued_at", nullable = false)
    Instant issuedAt;

    @Column(name = "valid_at", nullable = false)
    Instant validAt;

    @Column(name = "quality_status", nullable = false)
    String qualityStatus;

    protected Forecast() {}

    Forecast(UUID sourceId, String metric, BigDecimal value, String unit,
             Instant issuedAt, Instant validAt, String qualityStatus) {
        this.id = UUID.randomUUID();
        this.sourceId = sourceId;
        this.metric = metric;
        this.value = value;
        this.unit = unit;
        this.issuedAt = issuedAt;
        this.validAt = validAt;
        this.qualityStatus = qualityStatus;
    }
}

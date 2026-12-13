package vn.vifarm.core.farm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "zone")
class Zone {
    @Id
    UUID id;
    @Column(name = "farm_id", nullable = false)
    UUID farmId;
    @Column(nullable = false)
    String name;
    @Column(nullable = false)
    BigDecimal area;
    @Column(nullable = false)
    String status;

    protected Zone() {}

    Zone(UUID farmId, String name, BigDecimal area) {
        this.id = UUID.randomUUID();
        this.farmId = farmId;
        this.name = name;
        this.area = area;
        this.status = "ACTIVE";
    }
}

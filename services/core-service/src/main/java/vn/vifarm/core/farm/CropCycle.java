package vn.vifarm.core.farm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "crop_cycle")
class CropCycle {
    @Id
    UUID id;
    @Column(name = "zone_id", nullable = false)
    UUID zoneId;
    @Column(nullable = false)
    String cultivar;
    @Column(name = "planting_date", nullable = false)
    LocalDate plantingDate;
    @Column(name = "current_stage", nullable = false)
    String currentStage;
    @Column(nullable = false)
    String status;

    protected CropCycle() {}

    CropCycle(UUID zoneId, String cultivar, LocalDate plantingDate) {
        this.id = UUID.randomUUID();
        this.zoneId = zoneId;
        this.cultivar = cultivar;
        this.plantingDate = plantingDate;
        this.currentStage = "INITIAL";
        this.status = "ACTIVE";
    }
}

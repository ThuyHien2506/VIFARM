package vn.vifarm.core.farm;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "farm")
class Farm {
    @Id
    UUID id;
    @Column(name = "manager_id", nullable = false)
    UUID managerId;
    @Column(nullable = false)
    String name;
    String location;
    @Column(nullable = false)
    String timezone;
    @Column(nullable = false)
    String status;

    protected Farm() {}

    Farm(UUID managerId, String name, String location, String timezone) {
        this.id = UUID.randomUUID();
        this.managerId = managerId;
        this.name = name;
        this.location = location;
        this.timezone = timezone;
        this.status = "ACTIVE";
    }
}

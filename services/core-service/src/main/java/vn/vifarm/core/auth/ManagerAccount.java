package vn.vifarm.core.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "manager")
class ManagerAccount {
    @Id
    UUID userId;

    protected ManagerAccount() {}

    ManagerAccount(UUID userId) {
        this.userId = userId;
    }
}

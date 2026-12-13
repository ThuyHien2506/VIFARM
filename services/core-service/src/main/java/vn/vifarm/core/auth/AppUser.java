package vn.vifarm.core.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "app_user")
class AppUser {
    @Id
    UUID id;
    @Column(nullable = false)
    String username;
    @Column(nullable = false)
    String email;
    @Column(name = "password_hash", nullable = false)
    String passwordHash;
    @Column(name = "full_name", nullable = false)
    String fullName;
    @Column(name = "account_status", nullable = false)
    String accountStatus;

    protected AppUser() {}

    AppUser(UUID id, String username, String email, String passwordHash, String fullName) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.accountStatus = "ACTIVE";
    }
}

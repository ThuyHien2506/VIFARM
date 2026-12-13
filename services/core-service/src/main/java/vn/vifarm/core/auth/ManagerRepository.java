package vn.vifarm.core.auth;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ManagerRepository extends JpaRepository<ManagerAccount, UUID> {}

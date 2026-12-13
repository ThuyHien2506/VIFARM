package vn.vifarm.core.farm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface FarmRepository extends JpaRepository<Farm, UUID> {
    List<Farm> findByManagerIdOrderByName(UUID managerId);
    Optional<Farm> findByIdAndManagerId(UUID id, UUID managerId);
}

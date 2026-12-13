package vn.vifarm.core.farm;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ZoneRepository extends JpaRepository<Zone, UUID> {
    List<Zone> findByFarmIdOrderByName(UUID farmId);
    Optional<Zone> findByIdAndFarmId(UUID id, UUID farmId);
}

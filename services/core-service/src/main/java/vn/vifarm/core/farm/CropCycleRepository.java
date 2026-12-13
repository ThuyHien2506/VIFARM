package vn.vifarm.core.farm;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CropCycleRepository extends JpaRepository<CropCycle, UUID> {
    List<CropCycle> findByZoneIdOrderByPlantingDateDesc(UUID zoneId);
}

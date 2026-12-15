package vn.vifarm.core.telemetry;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class ObservationIssueRecorder {
    private final EntityManager entityManager;

    ObservationIssueRecorder(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    void record(UUID sourceId, UUID zoneId, String messageId, String reasonCode) {
        entityManager.persist(new ObservationIngestIssue(sourceId, zoneId, messageId, reasonCode));
    }
}

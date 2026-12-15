package vn.vifarm.core.risk;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "hazard_assessment")
class HazardAssessment {
    @Id
    UUID id;

    @Column(name = "cycle_id", nullable = false)
    UUID cycleId;

    @Column(name = "image_id")
    UUID imageId;

    @Column(name = "damage_version_id")
    UUID damageVersionId;

    @Column(name = "hazard_type", nullable = false)
    String hazardType;

    @Column(name = "assessed_at", nullable = false)
    Instant assessedAt;

    @Column(name = "hazard_index")
    BigDecimal hazardIndex;

    @Column(name = "impact_index")
    BigDecimal impactIndex;

    @Column(name = "risk_index")
    BigDecimal riskIndex;

    @Column(name = "risk_level")
    String riskLevel;

    @Column(name = "assessment_status", nullable = false)
    String assessmentStatus;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "input_snapshot", nullable = false, columnDefinition = "jsonb")
    List<Map<String, Object>> inputSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parameter_snapshot", nullable = false, columnDefinition = "jsonb")
    Map<String, Object> parameterSnapshot;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "missing_inputs", nullable = false, columnDefinition = "jsonb")
    List<String> missingInputs;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "calculation_trace", nullable = false, columnDefinition = "jsonb")
    Map<String, Object> calculationTrace;

    protected HazardAssessment() {}

    HazardAssessment(UUID cycleId, UUID damageVersionId, String hazardType, Instant assessedAt,
                     BigDecimal hazardIndex, BigDecimal impactIndex, BigDecimal riskIndex,
                     String riskLevel, String assessmentStatus,
                     List<Map<String, Object>> inputSnapshot,
                     Map<String, Object> parameterSnapshot,
                     List<String> missingInputs,
                     Map<String, Object> calculationTrace) {
        this.id = UUID.randomUUID();
        this.cycleId = cycleId;
        this.damageVersionId = damageVersionId;
        this.hazardType = hazardType;
        this.assessedAt = assessedAt;
        this.hazardIndex = hazardIndex;
        this.impactIndex = impactIndex;
        this.riskIndex = riskIndex;
        this.riskLevel = riskLevel;
        this.assessmentStatus = assessmentStatus;
        this.inputSnapshot = inputSnapshot;
        this.parameterSnapshot = parameterSnapshot;
        this.missingInputs = missingInputs;
        this.calculationTrace = calculationTrace;
    }
}

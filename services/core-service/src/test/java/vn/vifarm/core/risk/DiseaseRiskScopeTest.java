package vn.vifarm.core.risk;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DiseaseRiskScopeTest {
    @Test
    void onlyDiseasesWithEnvironmentModelsCanBeAssessed() {
        assertTrue(DiseaseRiskCalculator.supports("LATE_BLIGHT"));
        assertTrue(DiseaseRiskCalculator.supports("EARLY_BLIGHT"));
        assertTrue(DiseaseRiskCalculator.supports("LEAF_SPOT"));
        assertTrue(DiseaseRiskCalculator.supports("BACTERIAL_SPOT"));
        assertFalse(DiseaseRiskCalculator.supports("YELLOW_LEAF_CURL"));
    }
}

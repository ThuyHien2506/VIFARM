package vn.vifarm.core;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModuleStructureTest {
    @Test
    void modulesHaveNoIllegalDependencies() {
        ApplicationModules.of(VifarmApplication.class).verify();
    }
}

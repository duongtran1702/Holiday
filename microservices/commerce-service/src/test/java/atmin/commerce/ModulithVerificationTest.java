package atmin.commerce;

import atmin.modules.CommerceModulesMarker;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModulithVerificationTest {

    @Test
    void verifyModuleBoundaries() {
        ApplicationModules modules = ApplicationModules.of(CommerceModulesMarker.class);
        modules.forEach(m -> System.out.println("Module: " + m.getIdentifier()));
        modules.verify();
    }
}

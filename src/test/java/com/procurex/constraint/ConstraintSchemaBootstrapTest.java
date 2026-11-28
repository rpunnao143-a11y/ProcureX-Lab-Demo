package com.procurex.constraint;

import com.procurex.ProcurexApplication;
import com.procurex.testsupport.ConstraintTestDatabaseIsolationInitializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/** One-time Hibernate schema bootstrap for a freshly provisioned constraint-test database. */
class ConstraintSchemaBootstrapTest {

    @Test
    @EnabledIfSystemProperty(
            named = "procurex.constraint-bootstrap.confirm",
            matches = "CREATE_ONLY")
    void createsMappedSchemaInTheGuardedDisposableDatabase() {
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(
                ProcurexApplication.class)
                .web(WebApplicationType.NONE)
                .profiles("constraint-bootstrap")
                .initializers(new ConstraintTestDatabaseIsolationInitializer())
                .run()) {
            assertNotNull(context);
        }
    }
}

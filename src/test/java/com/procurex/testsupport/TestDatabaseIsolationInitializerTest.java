package com.procurex.testsupport;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TestDatabaseIsolationInitializerTest {

    private static final String SAFE_TEST_URL =
            "jdbc:mysql://127.0.0.1:3306/procurex_concurrency_test?useSSL=false";

    @Test
    void acceptsOnlyTheDedicatedTestDatabaseAndProfile() {
        MockEnvironment environment = validEnvironment();

        assertDoesNotThrow(() -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsWhenTestProfileIsNotActive() {
        MockEnvironment environment = validEnvironment();
        environment.setActiveProfiles("dev");

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsTheValuableDevelopmentDatabase() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty(
                "TEST_DB_URL", "jdbc:mysql://127.0.0.1:3306/procurex_db");
        environment.setProperty(
                "spring.datasource.url", "jdbc:mysql://127.0.0.1:3306/procurex_db");

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsAnEffectiveDatasourceThatDiffersFromTheTestUrl() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty(
                "spring.datasource.url", "jdbc:mysql://127.0.0.1:3306/procurex_db");

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsAnotherDatabaseName() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty(
                "TEST_DB_URL", "jdbc:mysql://127.0.0.1:3306/procurex_other_test");
        environment.setProperty(
                "spring.datasource.url", "jdbc:mysql://127.0.0.1:3306/procurex_other_test");

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsMissingTestCredentials() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("TEST_DB_URL", SAFE_TEST_URL);
        environment.setProperty("spring.datasource.url", SAFE_TEST_URL);
        environment.setProperty("TEST_DB_USERNAME", UUID.randomUUID().toString());

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsMissingTestDatabaseUrl() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("TEST_DB_USERNAME", UUID.randomUUID().toString());
        environment.setProperty("TEST_DB_PASSWORD", UUID.randomUUID().toString());
        environment.setProperty("spring.datasource.url", SAFE_TEST_URL);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsMissingTestDatabaseUsername() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("TEST_DB_URL", SAFE_TEST_URL);
        environment.setProperty("TEST_DB_PASSWORD", UUID.randomUUID().toString());
        environment.setProperty("spring.datasource.url", SAFE_TEST_URL);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsEffectiveDatasourceUsernameOverride() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty("spring.datasource.username", UUID.randomUUID().toString());

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsEffectiveDatasourcePasswordOverride() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty("spring.datasource.password", UUID.randomUUID().toString());

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsDatasourcePoolRoutingOverride() {
        MockEnvironment environment = validEnvironment();
        environment.setProperty(
                "spring.datasource.hikari.jdbc-url",
                "jdbc:mysql://localhost:3306/procurex_db");

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsRemoteTestDatabaseHost() {
        MockEnvironment environment = validEnvironment();
        String remoteUrl = SAFE_TEST_URL.replace("127.0.0.1", "db.example.invalid");
        environment.setProperty("TEST_DB_URL", remoteUrl);
        environment.setProperty("spring.datasource.url", remoteUrl);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsNonstandardTestDatabasePort() {
        MockEnvironment environment = validEnvironment();
        String nonstandardPortUrl = SAFE_TEST_URL.replace(":3306/", ":3307/");
        environment.setProperty("TEST_DB_URL", nonstandardPortUrl);
        environment.setProperty("spring.datasource.url", nonstandardPortUrl);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsCredentialBearingJdbcUrls() {
        MockEnvironment environment = validEnvironment();
        String credentialBearingUrl = SAFE_TEST_URL
                + "&password=" + UUID.randomUUID();
        environment.setProperty("TEST_DB_URL", credentialBearingUrl);
        environment.setProperty("spring.datasource.url", credentialBearingUrl);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    @Test
    void rejectsJdbcUrlThatCanCreateTheDatabaseAutomatically() {
        MockEnvironment environment = validEnvironment();
        String databaseCreationUrl = SAFE_TEST_URL + "&createDatabaseIfNotExist=true";
        environment.setProperty("TEST_DB_URL", databaseCreationUrl);
        environment.setProperty("spring.datasource.url", databaseCreationUrl);

        assertThrows(IllegalStateException.class,
                () -> TestDatabaseIsolationInitializer.validate(environment));
    }

    private MockEnvironment validEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("test");
        environment.setProperty("TEST_DB_URL", SAFE_TEST_URL);
        environment.setProperty("spring.datasource.url", SAFE_TEST_URL);
        String username = UUID.randomUUID().toString();
        String password = UUID.randomUUID().toString();
        environment.setProperty("TEST_DB_USERNAME", username);
        environment.setProperty("spring.datasource.username", username);
        environment.setProperty("TEST_DB_PASSWORD", password);
        environment.setProperty("spring.datasource.password", password);
        return environment;
    }
}

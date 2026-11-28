package com.procurex.testsupport;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Validates the disposable constraint-test datasource before Spring creates the context. */
public final class ConstraintTestDatabaseIsolationInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Set<String> ALLOWED_PROFILES = Set.of(
            "constraint-bootstrap",
            "constraint-test");
    private static final String DATABASE_NAME = "procurex_constraint_test";
    private static final String BOOTSTRAP_PROFILE = "constraint-bootstrap";
    private static final String BOOTSTRAP_CONFIRMATION_PROPERTY =
            "procurex.constraint-bootstrap.confirm";
    private static final String BOOTSTRAP_CONFIRMATION_VALUE = "CREATE_ONLY";
    private static final String MYSQL_DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";
    /**
     * These exact Spring Boot 4.0.9 sources are safe despite not being enumerable:
     * the configuration adapter delegates to the source list checked below, and
     * RandomValuePropertySource only resolves the unrelated random.* namespace.
     */
    private static final Map<String, String> ALLOWED_NON_ENUMERABLE_PROPERTY_SOURCES = Map.of(
            "configurationProperties",
            "org.springframework.boot.context.properties.source.ConfigurationPropertySourcesPropertySource",
            "random",
            "org.springframework.boot.env.RandomValuePropertySource");
    private static final Set<String> STANDARD_DATASOURCE_KEYS = Set.of(
            "url",
            "username",
            "password",
            "driver-class-name");
    private static final Set<String> STANDARD_SQL_INITIALIZATION_KEYS = Set.of("mode");
    private static final Set<String> FORBIDDEN_DATASOURCE_OVERRIDE_PROPERTIES = Set.of(
            "spring.datasource.jndi-name",
            "spring.datasource.type",
            "spring.datasource.hikari.jdbc-url",
            "spring.datasource.hikari.data-source-class-name",
            "spring.datasource.hikari.data-source-jndi-name",
            "spring.datasource.hikari.data-source-properties",
            "spring.datasource.hikari.username",
            "spring.datasource.hikari.password",
            "spring.datasource.hikari.credentials-provider-class-name",
            "spring.datasource.hikari.catalog",
            "spring.datasource.hikari.schema",
            "spring.datasource.hikari.connection-init-sql",
            "spring.datasource.hikari.connection-test-query");
    private static final Set<String> FORBIDDEN_SCHEMA_OVERRIDE_PROPERTIES = Set.of(
            "spring.jpa.properties.hibernate.hbm2ddl.auto",
            "spring.jpa.properties.hibernate.hbm2ddl.import_files",
            "spring.jpa.properties.hibernate.default_catalog",
            "spring.jpa.properties.hibernate.default_schema",
            "hibernate.hbm2ddl.auto",
            "hibernate.hbm2ddl.create_namespaces",
            "hibernate.hbm2ddl.import_files",
            "hibernate.default_catalog",
            "hibernate.default_schema",
            "jakarta.persistence.schema-generation.database.action",
            "javax.persistence.schema-generation.database.action",
            "jakarta.persistence.create-database-schemas",
            "javax.persistence.create-database-schemas",
            "jakarta.persistence.sql-load-script-source",
            "javax.persistence.sql-load-script-source");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        validate(applicationContext.getEnvironment());
        applicationContext.addBeanFactoryPostProcessor(
                beanFactory -> validate(applicationContext.getEnvironment()));
    }

    static void validate(Environment environment) {
        String[] activeProfiles = environment.getActiveProfiles();
        if (activeProfiles.length != 1 || !ALLOWED_PROFILES.contains(activeProfiles[0])) {
            throw new IllegalStateException(
                    "Constraint tests require exactly one designated constraint-test profile.");
        }
        String activeProfile = activeProfiles[0];
        if (BOOTSTRAP_PROFILE.equals(activeProfile)
                && !BOOTSTRAP_CONFIRMATION_VALUE.equals(
                        System.getProperty(BOOTSTRAP_CONFIRMATION_PROPERTY))) {
            throw new IllegalStateException(
                    "Constraint schema bootstrap requires the explicit "
                            + "procurex.constraint-bootstrap.confirm=CREATE_ONLY system property.");
        }

        validatePropertySourceInventory(environment);

        String configuredUrl = required(environment, "CONSTRAINT_TEST_DB_URL");
        String configuredUsername = required(environment, "CONSTRAINT_TEST_DB_USERNAME");
        String configuredPassword = required(environment, "CONSTRAINT_TEST_DB_PASSWORD");

        String datasourceUrl = required(environment, "spring.datasource.url");
        String datasourceUsername = required(environment, "spring.datasource.username");
        String datasourcePassword = required(environment, "spring.datasource.password");
        if (!configuredUrl.equals(datasourceUrl)) {
            throw new IllegalStateException(
                    "The active constraint-test datasource URL must match "
                            + "CONSTRAINT_TEST_DB_URL exactly.");
        }
        if (!configuredUsername.equals(datasourceUsername)) {
            throw new IllegalStateException(
                    "The active datasource username must match "
                            + "CONSTRAINT_TEST_DB_USERNAME exactly.");
        }
        if (!sameSecret(configuredPassword, datasourcePassword)) {
            throw new IllegalStateException(
                    "The active datasource password must match "
                            + "CONSTRAINT_TEST_DB_PASSWORD.");
        }

        validateStandardDatasourceConfiguration(environment);
        validateDedicatedDatabaseUrl(configuredUrl);
        validateDedicatedDatabaseUrl(datasourceUrl);
        validateSchemaActions(environment, activeProfile);
        validateSqlInitialization(environment);
    }

    private static void validatePropertySourceInventory(Environment environment) {
        if (!(environment instanceof ConfigurableEnvironment configurableEnvironment)) {
            throw new IllegalStateException(
                    "A configurable Spring environment is required for constraint tests.");
        }

        for (PropertySource<?> propertySource : configurableEnvironment.getPropertySources()) {
            if (propertySource instanceof EnumerablePropertySource<?>) {
                continue;
            }

            String expectedClassName = ALLOWED_NON_ENUMERABLE_PROPERTY_SOURCES.get(
                    propertySource.getName());
            if (expectedClassName == null
                    || !expectedClassName.equals(propertySource.getClass().getName())) {
                throw new IllegalStateException(
                        "An unrecognized non-enumerable property source is not permitted "
                                + "for isolated constraint tests.");
            }
        }
    }

    private static String required(Environment environment, String propertyName) {
        String value = environment.getProperty(propertyName);
        if (value == null || value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalStateException(
                    propertyName + " must be configured for isolated constraint tests.");
        }
        return value;
    }

    private static void validateDedicatedDatabaseUrl(String jdbcUrl) {
        String normalizedUrl = jdbcUrl.toLowerCase(Locale.ROOT);
        if (!jdbcUrl.startsWith("jdbc:mysql://")
                || normalizedUrl.contains("procurex_db")
                || normalizedUrl.contains("procurex_concurrency_test")) {
            throw unsafeDatabaseUrl();
        }

        final URI uri;
        try {
            uri = URI.create(jdbcUrl.substring("jdbc:".length()));
        } catch (IllegalArgumentException exception) {
            throw unsafeDatabaseUrl();
        }

        if (!"mysql".equalsIgnoreCase(uri.getScheme())
                || !"localhost".equalsIgnoreCase(uri.getHost())
                || uri.getPort() != 3306
                || !"localhost:3306".equalsIgnoreCase(uri.getRawAuthority())
                || uri.getRawUserInfo() != null
                || !("/" + DATABASE_NAME).equals(uri.getRawPath())
                || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            throw unsafeDatabaseUrl();
        }
    }

    private static void validateStandardDatasourceConfiguration(Environment environment) {
        rejectPresentProperties(
                environment,
                FORBIDDEN_DATASOURCE_OVERRIDE_PROPERTIES,
                "Datasource routing or pool-specific overrides are not permitted.");
        requireOnlyPropertiesUnderPrefix(
                environment,
                "spring.datasource",
                STANDARD_DATASOURCE_KEYS,
                "Only the standard constraint-test datasource URL and credentials are allowed.");
        String driverClassName = environment.getProperty("spring.datasource.driver-class-name");
        if (driverClassName != null
                && !MYSQL_DRIVER_CLASS.equals(driverClassName)) {
            throw new IllegalStateException(
                    "Only the standard MySQL Connector/J driver is allowed for constraint tests.");
        }
    }

    private static void validateSchemaActions(Environment environment, String activeProfile) {
        String expectedAction = BOOTSTRAP_PROFILE.equals(activeProfile) ? "create-only" : "validate";
        String effectiveAction = required(environment, "spring.jpa.hibernate.ddl-auto");
        if (!expectedAction.equals(effectiveAction)) {
            throw new IllegalStateException(
                    "The effective Hibernate schema action does not match the active "
                            + "constraint-test profile.");
        }

        requireOnlyPropertiesUnderPrefix(
                environment,
                "spring.jpa.hibernate",
                Set.of("ddl-auto"),
                "Alternate Hibernate schema-generation settings are not permitted.");
        rejectPropertiesUnderPrefix(environment, "spring.jpa.properties");
        rejectPropertiesUnderPrefix(environment, "hibernate");
        rejectPropertiesUnderPrefix(environment, "jakarta.persistence");
        rejectPropertiesUnderPrefix(environment, "javax.persistence");
        rejectPresentProperties(
                environment,
                FORBIDDEN_SCHEMA_OVERRIDE_PROPERTIES,
                "Alternate Hibernate or JPA schema-generation settings are not permitted.");

        String generateDdl = environment.getProperty("spring.jpa.generate-ddl");
        if (generateDdl != null && !"false".equalsIgnoreCase(generateDdl.trim())) {
            throw new IllegalStateException(
                    "spring.jpa.generate-ddl must be disabled for constraint tests.");
        }
        if (BOOTSTRAP_PROFILE.equals(activeProfile)) {
            validateNoHibernateImportScript();
        }
    }

    private static void validateSqlInitialization(Environment environment) {
        String mode = required(environment, "spring.sql.init.mode");
        if (!"never".equalsIgnoreCase(mode)) {
            throw new IllegalStateException(
                    "SQL initialization must be disabled for constraint tests.");
        }
        requireOnlyPropertiesUnderPrefix(
                environment,
                "spring.sql.init",
                STANDARD_SQL_INITIALIZATION_KEYS,
                "Additional SQL initialization settings are not permitted for constraint tests.");
        if (!"false".equalsIgnoreCase(required(environment, "spring.jpa.show-sql"))) {
            throw new IllegalStateException(
                    "SQL statement logging must be disabled for constraint tests.");
        }
    }

    private static void requireOnlyPropertiesUnderPrefix(
            Environment environment,
            String prefix,
            Set<String> allowedSuffixes,
            String errorMessage) {
        if (!(environment instanceof ConfigurableEnvironment configurableEnvironment)) {
            throw new IllegalStateException(
                    "A configurable Spring environment is required for constraint tests.");
        }

        String normalizedPrefix = normalizeKey(prefix);
        Set<String> normalizedAllowedSuffixes = allowedSuffixes.stream()
                .map(ConstraintTestDatabaseIsolationInitializer::normalizeKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        for (PropertySource<?> propertySource : configurableEnvironment.getPropertySources()) {
            if (propertySource instanceof EnumerablePropertySource<?> enumerablePropertySource) {
                for (String propertyName : enumerablePropertySource.getPropertyNames()) {
                    String normalizedName = normalizeKey(propertyName);
                    if (normalizedName.startsWith(normalizedPrefix)) {
                        String suffix = normalizedName.substring(normalizedPrefix.length());
                        if (suffix.isEmpty() || !normalizedAllowedSuffixes.contains(suffix)) {
                            throw new IllegalStateException(errorMessage);
                        }
                    }
                }
            }
        }
    }

    private static void rejectPropertiesUnderPrefix(Environment environment, String prefix) {
        if (!(environment instanceof ConfigurableEnvironment configurableEnvironment)) {
            throw new IllegalStateException(
                    "A configurable Spring environment is required for constraint tests.");
        }

        String normalizedPrefix = normalizeKey(prefix);
        for (PropertySource<?> propertySource : configurableEnvironment.getPropertySources()) {
            if (propertySource instanceof EnumerablePropertySource<?> enumerablePropertySource) {
                for (String propertyName : enumerablePropertySource.getPropertyNames()) {
                    if (normalizeKey(propertyName).startsWith(normalizedPrefix)) {
                        throw new IllegalStateException(
                                "Alternate Hibernate or JPA schema-generation settings are not permitted.");
                    }
                }
            }
        }
    }

    private static void rejectPresentProperties(
            Environment environment,
            Set<String> propertyNames,
            String errorMessage) {
        if (propertyNames.stream().anyMatch(environment::containsProperty)) {
            throw new IllegalStateException(errorMessage);
        }
    }

    private static void validateNoHibernateImportScript() {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = ConstraintTestDatabaseIsolationInitializer.class.getClassLoader();
        }
        try {
            if (classLoader != null && classLoader.getResources("import.sql").hasMoreElements()) {
                throw new IllegalStateException(
                        "Hibernate import.sql scripts are not permitted during schema bootstrap.");
            }
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Hibernate import.sql scripts could not be checked safely.");
        }
    }

    private static String normalizeKey(String key) {
        return key.replaceAll("([a-z0-9])([A-Z])", "$1-$2")
                .replace(".", "")
                .replace("-", "")
                .replace("_", "")
                .toLowerCase(Locale.ROOT);
    }

    private static boolean sameSecret(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static IllegalStateException unsafeDatabaseUrl() {
        return new IllegalStateException(
                "CONSTRAINT_TEST_DB_URL must identify only the procurex_constraint_test "
                        + "MySQL database; other databases are not permitted.");
    }
}

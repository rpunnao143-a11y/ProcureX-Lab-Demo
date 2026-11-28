package com.procurex.testsupport;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/** Validates test datasource isolation before Spring creates the application context. */
public final class TestDatabaseIsolationInitializer
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final String TEST_PROFILE = "test";
    private static final String DATABASE_NAME = "procurex_concurrency_test";
    private static final String MYSQL_DRIVER_CLASS = "com.mysql.cj.jdbc.Driver";
    private static final Set<String> STANDARD_DATASOURCE_KEYS = Set.of(
            "url", "username", "password", "driver-class-name");
    private static final Set<String> FORBIDDEN_DATASOURCE_OVERRIDE_PROPERTIES = Set.of(
            "spring.datasource.jndi-name",
            "spring.datasource.type",
            "spring.datasource.hikari.jdbc-url",
            "spring.datasource.hikari.data-source-class-name",
            "spring.datasource.hikari.data-source-jndi-name",
            "spring.datasource.hikari.data-source-properties",
            "spring.datasource.hikari.username",
            "spring.datasource.hikari.password",
            "spring.datasource.hikari.catalog",
            "spring.datasource.hikari.schema",
            "spring.datasource.hikari.connection-init-sql",
            "spring.datasource.hikari.connection-test-query");
    private static final Set<String> FORBIDDEN_JDBC_ROUTING_PROPERTIES = Set.of(
            "spring.jpa.properties.hibernate.connection.url",
            "spring.jpa.properties.hibernate.connection.username",
            "spring.jpa.properties.hibernate.connection.password",
            "hibernate.connection.url",
            "hibernate.connection.username",
            "hibernate.connection.password",
            "jakarta.persistence.jdbc.url",
            "jakarta.persistence.jdbc.user",
            "jakarta.persistence.jdbc.password",
            "javax.persistence.jdbc.url",
            "javax.persistence.jdbc.user",
            "javax.persistence.jdbc.password");
    private static final Set<String> FORBIDDEN_JDBC_QUERY_PARAMETERS = Set.of(
            "user", "username", "password", "createdatabaseifnotexist",
            "socketfactory", "socketfactoryarg", "propertiestransform", "connectioninitsql");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        validate(applicationContext.getEnvironment());
    }

    static void validate(Environment environment) {
        String[] activeProfiles = environment.getActiveProfiles();
        if (activeProfiles.length != 1 || !TEST_PROFILE.equals(activeProfiles[0])) {
            throw new IllegalStateException(
                    "Integration tests require test to be the only active Spring profile.");
        }

        String testUrl = required(environment, "TEST_DB_URL");
        String testUsername = required(environment, "TEST_DB_USERNAME");
        String testPassword = required(environment, "TEST_DB_PASSWORD");

        String datasourceUrl = required(environment, "spring.datasource.url");
        String datasourceUsername = required(environment, "spring.datasource.username");
        String datasourcePassword = required(environment, "spring.datasource.password");
        if (!testUrl.equals(datasourceUrl)) {
            throw new IllegalStateException(
                    "The active datasource URL must exactly match TEST_DB_URL.");
        }
        if (!testUsername.equals(datasourceUsername)) {
            throw new IllegalStateException(
                    "The active datasource username must match TEST_DB_USERNAME.");
        }
        if (!sameSecret(testPassword, datasourcePassword)) {
            throw new IllegalStateException(
                    "The active datasource password must match TEST_DB_PASSWORD.");
        }

        validateStandardDatasourceConfiguration(environment);
        validateNoAlternateJdbcRouting(environment);
        validateDedicatedDatabaseUrl(testUrl);
        validateDedicatedDatabaseUrl(datasourceUrl);
    }

    private static void validateStandardDatasourceConfiguration(Environment environment) {
        if (FORBIDDEN_DATASOURCE_OVERRIDE_PROPERTIES.stream().anyMatch(environment::containsProperty)) {
            throw new IllegalStateException(
                    "Datasource routing or pool-specific overrides are not permitted for integration tests.");
        }

        if (!(environment instanceof ConfigurableEnvironment configurableEnvironment)) {
            throw new IllegalStateException(
                    "A configurable Spring environment is required for integration tests.");
        }

        String prefix = normalizeKey("spring.datasource");
        Set<String> allowedSuffixes = STANDARD_DATASOURCE_KEYS.stream()
                .map(TestDatabaseIsolationInitializer::normalizeKey)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());

        for (PropertySource<?> propertySource : configurableEnvironment.getPropertySources()) {
            if (!(propertySource instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String propertyName : enumerable.getPropertyNames()) {
                String normalizedName = normalizeKey(propertyName);
                if (normalizedName.startsWith(prefix)) {
                    String suffix = normalizedName.substring(prefix.length());
                    if (suffix.isEmpty() || !allowedSuffixes.contains(suffix)) {
                        throw new IllegalStateException(
                                "Only the standard test datasource URL and credentials are permitted.");
                    }
                }
            }
        }

        String driver = environment.getProperty("spring.datasource.driver-class-name");
        if (driver != null && !MYSQL_DRIVER_CLASS.equals(driver)) {
            throw new IllegalStateException(
                    "Only the standard MySQL test driver is permitted.");
        }
    }

    private static void validateNoAlternateJdbcRouting(Environment environment) {
        if (FORBIDDEN_JDBC_ROUTING_PROPERTIES.stream().anyMatch(environment::containsProperty)) {
            throw new IllegalStateException(
                    "Alternate JDBC routing properties are not permitted for integration tests.");
        }

        for (String prefix : Set.of(
                "spring.jpa.properties.hibernate.connection",
                "hibernate.connection",
                "jakarta.persistence.jdbc",
                "javax.persistence.jdbc")) {
            rejectPropertiesUnderPrefix(environment, prefix);
        }
    }

    private static void rejectPropertiesUnderPrefix(Environment environment, String prefix) {
        if (!(environment instanceof ConfigurableEnvironment configurableEnvironment)) {
            throw new IllegalStateException(
                    "A configurable Spring environment is required for integration tests.");
        }

        String normalizedPrefix = normalizeKey(prefix);
        for (PropertySource<?> propertySource : configurableEnvironment.getPropertySources()) {
            if (!(propertySource instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String propertyName : enumerable.getPropertyNames()) {
                if (normalizeKey(propertyName).startsWith(normalizedPrefix)) {
                    throw new IllegalStateException(
                            "Alternate JDBC routing properties are not permitted for integration tests.");
                }
            }
        }
    }

    private static String required(Environment environment, String propertyName) {
        String value = environment.getProperty(propertyName);
        if (value == null || value.isBlank() || !value.equals(value.trim())) {
            throw new IllegalStateException(
                    propertyName + " must be configured for isolated integration tests.");
        }
        return value;
    }

    private static void validateDedicatedDatabaseUrl(String jdbcUrl) {
        if (jdbcUrl.toLowerCase(Locale.ROOT).contains("procurex_db")
                || !jdbcUrl.startsWith("jdbc:mysql://")) {
            throw unsafeDatabaseUrl();
        }

        final URI uri;
        try {
            uri = URI.create(jdbcUrl.substring("jdbc:".length()));
        } catch (IllegalArgumentException exception) {
            throw unsafeDatabaseUrl();
        }

        if (!"mysql".equalsIgnoreCase(uri.getScheme())
                || !isLoopbackHost(uri.getHost())
                || uri.getPort() != 3306
                || uri.getRawUserInfo() != null
                || !("/" + DATABASE_NAME).equals(uri.getRawPath())
                || containsUnsafeQueryParameter(uri.getRawQuery())) {
            throw unsafeDatabaseUrl();
        }
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
    }

    private static boolean containsUnsafeQueryParameter(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return false;
        }

        return Arrays.stream(rawQuery.split("&"))
                .map(parameter -> parameter.split("=", 2)[0])
                .map(key -> URLDecoder.decode(key, StandardCharsets.UTF_8))
                .anyMatch(key -> FORBIDDEN_JDBC_QUERY_PARAMETERS
                        .contains(key.toLowerCase(Locale.ROOT)));
    }

    private static boolean sameSecret(String expected, String actual) {
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String normalizeKey(String key) {
        return key.replaceAll("([a-z0-9])([A-Z])", "$1-$2")
                .replace(".", "")
                .replace("-", "")
                .replace("_", "")
                .toLowerCase(Locale.ROOT);
    }

    private static IllegalStateException unsafeDatabaseUrl() {
        return new IllegalStateException(
                "TEST_DB_URL must identify only the procurex_concurrency_test MySQL database; "
                        + "the database must use a loopback host on port 3306, and procurex_db is never permitted.");
    }
}

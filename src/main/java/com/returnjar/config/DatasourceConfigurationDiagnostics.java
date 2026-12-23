package com.returnjar.config;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

/**
 * Validates and logs non-secret datasource configuration before Flyway initializes.
 * Never logs the datasource password or the full JDBC URL.
 */
public class DatasourceConfigurationDiagnostics
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log =
            LoggerFactory.getLogger(DatasourceConfigurationDiagnostics.class);
    private static final String JDBC_PREFIX = "jdbc:postgresql://";

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        Environment environment = applicationContext.getEnvironment();

        String springUsername = environment.getProperty("SPRING_DATASOURCE_USERNAME", "").trim();
        String returnsUsername = environment.getProperty("RETURNS_DB_USERNAME", "").trim();
        String resolvedUsername = environment.getProperty("spring.datasource.username", "").trim();
        String url = environment.getProperty("spring.datasource.url", "").trim();
        String password = environment.getProperty("spring.datasource.password", "");

        String usernameSource = !springUsername.isBlank()
                ? "SPRING_DATASOURCE_USERNAME"
                : !returnsUsername.isBlank() ? "RETURNS_DB_USERNAME" : "none";

        if (url.isBlank()) {
            throw new IllegalStateException("Datasource URL is missing.");
        }
        if (!url.startsWith(JDBC_PREFIX)) {
            throw new IllegalStateException("Datasource URL must use the PostgreSQL JDBC format.");
        }
        if (resolvedUsername.isBlank()) {
            throw new IllegalStateException("Datasource username is missing. Set SPRING_DATASOURCE_USERNAME or RETURNS_DB_USERNAME.");
        }
        if (password.isBlank()) {
            throw new IllegalStateException("Datasource password is missing. Set SPRING_DATASOURCE_PASSWORD or RETURNS_DB_PASSWORD.");
        }

        String jdbcHost = "unresolved";
        String jdbcPort = "5432";
        String databaseName = "unresolved";
        try {
            URI jdbcUri = URI.create(url.substring("jdbc:".length()));
            if (jdbcUri.getHost() != null) {
                jdbcHost = jdbcUri.getHost();
            }
            if (jdbcUri.getPort() != -1) {
                jdbcPort = Integer.toString(jdbcUri.getPort());
            }
            String path = jdbcUri.getPath();
            if (path != null && path.length() > 1) {
                databaseName = path.substring(1);
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Datasource URL is not a valid PostgreSQL JDBC URL.", exception);
        }

        log.info(
                "Datasource startup diagnostics: resolvedUsername='{}', usernameSource='{}', "
                        + "SPRING_DATASOURCE_USERNAME present={}, RETURNS_DB_USERNAME present={}, "
                        + "jdbcHost='{}', jdbcPort='{}', databaseName='{}', passwordConfigured={}",
                resolvedUsername,
                usernameSource,
                !springUsername.isBlank(),
                !returnsUsername.isBlank(),
                jdbcHost,
                jdbcPort,
                databaseName,
                !password.isBlank());
    }
}

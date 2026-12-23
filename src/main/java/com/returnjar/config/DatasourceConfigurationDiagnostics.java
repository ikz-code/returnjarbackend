package com.returnjar.config;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

/**
 * Logs non-secret datasource configuration before Flyway initializes.
 * Never logs the datasource password.
 */
public class DatasourceConfigurationDiagnostics
        implements ApplicationContextInitializer<ConfigurableApplicationContext> {

    private static final Logger log =
            LoggerFactory.getLogger(DatasourceConfigurationDiagnostics.class);
    private static final Pattern JDBC_HOST =
            Pattern.compile("^jdbc:postgresql://([^/:?]+)");

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        Environment environment = applicationContext.getEnvironment();

        String springUsername = environment.getProperty("SPRING_DATASOURCE_USERNAME", "");
        String returnsUsername = environment.getProperty("RETURNS_DB_USERNAME", "");
        String resolvedUsername = environment.getProperty("spring.datasource.username", "");

        String url = environment.getProperty("spring.datasource.url", "");
        String password = environment.getProperty("spring.datasource.password", "");

        Matcher hostMatcher = JDBC_HOST.matcher(url);
        String jdbcHost = hostMatcher.find() ? hostMatcher.group(1) : "unresolved";

        log.info(
                "Datasource startup diagnostics: "
                        + "resolvedUsername='{}', "
                        + "SPRING_DATASOURCE_USERNAME present={}, "
                        + "RETURNS_DB_USERNAME present={}, "
                        + "jdbcHost='{}', "
                        + "passwordConfigured={}",
                resolvedUsername.isBlank() ? "UNRESOLVED" : resolvedUsername,
                !springUsername.isBlank(),
                !returnsUsername.isBlank(),
                jdbcHost,
                !password.isBlank());
    }
}

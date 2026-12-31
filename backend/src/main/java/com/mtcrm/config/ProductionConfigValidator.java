package com.mtcrm.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Fails startup in the prod profile instead of silently running with unsafe defaults. */
@Component
@Profile("prod")
public class ProductionConfigValidator {
    private final AppProperties properties;
    private final String datasourceUsername;
    private final String datasourcePassword;

    public ProductionConfigValidator(AppProperties properties,
                                     @Value("${spring.datasource.username:}") String datasourceUsername,
                                     @Value("${spring.datasource.password:}") String datasourcePassword) {
        this.properties = properties;
        this.datasourceUsername = datasourceUsername;
        this.datasourcePassword = datasourcePassword;
    }

    @PostConstruct
    void validate() {
        List<String> problems = new ArrayList<>();
        if (!properties.cookie().secure()) problems.add("COOKIE_SECURE must be true in production");
        if (!properties.mail().enabled())
            problems.add("MAIL_ENABLED must be true in production (signup requires email verification)");
        if (datasourceUsername == null || datasourceUsername.isBlank() || "postgres".equals(datasourceUsername))
            problems.add("SPRING_DATASOURCE_USERNAME must be set to a non-default production user");
        if (datasourcePassword == null || datasourcePassword.isBlank()
                || "postgres".equals(datasourcePassword) || "mtcrm_dev_password".equals(datasourcePassword))
            problems.add("SPRING_DATASOURCE_PASSWORD must be set to a non-default production secret");
        if (properties.cors() == null || properties.cors().allowedOrigins() == null
                || properties.cors().allowedOrigins().isEmpty()
                || properties.cors().allowedOrigins().stream().anyMatch(ProductionConfigValidator::isLocalOrigin))
            problems.add("APP_CORS_ALLOWED_ORIGINS must list exact production origins (no localhost)");
        if (properties.demo() != null && properties.demo().enabled())
            problems.add("Demo mode must be disabled in production");
        if (!problems.isEmpty())
            throw new IllegalStateException("Unsafe production configuration: " + String.join("; ", problems));
    }

    private static boolean isLocalOrigin(String origin) {
        if (origin == null) return true;
        String value = origin.toLowerCase(Locale.ROOT);
        return value.contains("localhost") || value.contains("127.0.0.1") || value.contains("*");
    }
}

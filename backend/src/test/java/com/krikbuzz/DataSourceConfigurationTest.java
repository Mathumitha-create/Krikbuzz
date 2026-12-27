package com.krikbuzz;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class DataSourceConfigurationTest {
  private static final String POSTGRES_URL =
      "jdbc:postgresql://render-internal-db:5432/match_database?sslmode=require&connectTimeout=10";

  private ApplicationContextRunner runner(String profile) {
    return new ApplicationContextRunner()
        .withPropertyValues("spring.profiles.active=" + profile)
        .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
            new SystemEnvironmentPropertySource("render-environment", Map.of(
                "DATABASE_URL", POSTGRES_URL,
                "DATABASE_USERNAME", "test-database-user",
                "DATABASE_PASSWORD", "test-only-placeholder"))))
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(PropertiesOnly.class);
  }

  @Test
  void productionUsesCompleteEnvironmentUrlAndPostgresDriver() {
    runner("prod").run(context -> {
      assertThat(context).hasNotFailed();
      var properties = context.getBean(DataSourceProperties.class);
      assertThat(properties.getUrl()).isEqualTo(POSTGRES_URL);
      assertThat(properties.getUsername()).isEqualTo("test-database-user");
      assertThat(properties.getPassword()).isEqualTo("test-only-placeholder");
      assertThat(properties.determineDriverClassName()).isEqualTo("org.postgresql.Driver");
      try (var datasource = (com.zaxxer.hikari.HikariDataSource)
          properties.initializeDataSourceBuilder().build()) {
        assertThat(datasource.getJdbcUrl()).isEqualTo(POSTGRES_URL);
        assertThat(datasource.getDriverClassName()).isEqualTo("org.postgresql.Driver");
      }
    });
  }

  @Test
  void localProfileExplicitlySelectsH2InsteadOfProductionSettings() {
    runner("local").run(context -> {
      assertThat(context).hasNotFailed();
      var properties = context.getBean(DataSourceProperties.class);
      assertThat(properties.getUrl()).startsWith("jdbc:h2:file:");
      assertThat(properties.determineDriverClassName()).isEqualTo("org.h2.Driver");
    });
  }

  @Test
  void springEnvironmentOverridesFileConfiguration() {
    runner("prod")
        .withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
            new SystemEnvironmentPropertySource("spring-environment-overrides", Map.of(
                "SPRING_DATASOURCE_URL", "jdbc:postgresql://override-db:5432/override_database"))))
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(DataSourceProperties.class).getUrl())
              .isEqualTo("jdbc:postgresql://override-db:5432/override_database");
        });
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(DataSourceProperties.class)
  static class PropertiesOnly {}
}

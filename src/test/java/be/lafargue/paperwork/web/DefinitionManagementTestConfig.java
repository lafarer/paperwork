package be.lafargue.paperwork.web;

import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import be.lafargue.paperwork.storage.UsageStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Shared {@code @WebMvcTest} wiring for the definitions-management pages (types/genres/tags/rules), real service over in-memory stores. */
@TestConfiguration
class DefinitionManagementTestConfig {

  @Bean
  DefinitionsStore definitionsStore() {
    return new InMemoryDefinitionsStore();
  }

  @Bean
  UsageStore usageStore() {
    return new InMemoryUsageStore();
  }

  @Bean
  Clock clock() {
    return Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
  }

  @Bean
  DefinitionManagementService definitionManagementService(DefinitionsStore definitionsStore, UsageStore usageStore, Clock clock) {
    return new DefinitionManagementService(definitionsStore, usageStore, clock);
  }
}

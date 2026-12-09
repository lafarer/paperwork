package be.lafargue.paperwork.web;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import be.lafargue.paperwork.storage.UsageStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/** Shared {@code @WebMvcTest} wiring for the definitions-management pages (types/categories/tags/rules), real service over in-memory stores. */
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
  AnalysisStore analysisStore() {
    return new InMemoryAnalysisStore();
  }

  @Bean
  Clock clock() {
    return Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
  }

  @Bean
  DefinitionManagementService definitionManagementService(DefinitionsStore definitionsStore, UsageStore usageStore, Clock clock) {
    return new DefinitionManagementService(definitionsStore, usageStore, clock);
  }

  @Bean
  ReviewService reviewService(
      AnalysisStore analysisStore, DefinitionsStore definitionsStore, UsageStore usageStore, Clock clock, PaperworkProperties properties) {
    return new ReviewService(analysisStore, definitionsStore, usageStore, clock, properties);
  }
}

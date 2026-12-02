package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TagController.class)
@Import(DefinitionManagementTestConfig.class)
class TagControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));
  }

  @Test
  void listsExistingTagsWithTheirGenreName() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Genre("habitation", "habitation", "#22c55e", true)),
            List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true))));

    mockMvc
        .perform(get("/tags"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")))
        .andExpect(content().string(containsString("habitation")));
  }

  @Test
  void createsANewTagUnderAnExistingGenre() throws Exception {
    mockMvc
        .perform(post("/tags").param("name", "Rue de la Paix").param("genreId", "habitation").param("searchValues", "rue de la paix, bruxelles"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")));

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.id()).isEqualTo("rue-de-la-paix");
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("rue de la paix", "bruxelles"))));
    assertThat(usageStore.find("rue-de-la-paix")).isPresent();
  }

  @Test
  void createRejectsAnUnknownGenreWithAnError() throws Exception {
    mockMvc
        .perform(post("/tags").param("name", "Rue de la Paix").param("genreId", "inconnu").param("searchValues", "rue de la paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Unknown genre")));

    assertThat(definitionsStore.current().tags()).isEmpty();
  }

  @Test
  void deletesAnUncitedTag() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Genre("habitation", "habitation", "#22c55e", true)),
            List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true))));

    mockMvc.perform(post("/tags/rue-de-la-paix/delete")).andExpect(status().isOk());

    assertThat(definitionsStore.current().tags()).isEmpty();
  }

  @Test
  void showsTheCitingRuleWhenATagIsCitedAsAPreciseTag() throws Exception {
    Tag tag = new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true);
    Rule rule =
        new Rule(
            "r1",
            "Rue de la Paix",
            "facture",
            new ContainsExpression(List.of(List.of("facture"))),
            "habitations/rue-de-la-paix",
            null,
            null,
            List.of("rue-de-la-paix"),
            List.of(),
            true);
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(rule),
            List.of(new Genre("habitation", "habitation", "#22c55e", true)),
            List.of(tag)));

    mockMvc
        .perform(get("/tags"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")))
        .andExpect(content().string(containsString("Deactivate instead")));
  }
}

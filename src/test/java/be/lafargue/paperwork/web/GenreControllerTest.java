package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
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

@WebMvcTest(GenreController.class)
@Import(DefinitionManagementTestConfig.class)
class GenreControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(Definitions.empty());
  }

  @Test
  void listsExistingGenres() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(get("/genres")).andExpect(status().isOk()).andExpect(content().string(containsString("habitation")));
  }

  @Test
  void createsANewGenre() throws Exception {
    mockMvc
        .perform(post("/genres").param("name", "habitation").param("color", "#22c55e"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/genres"));

    Genre created = definitionsStore.current().genres().get(0);
    assertThat(created.id()).isEqualTo("habitation");
    assertThat(usageStore.find("habitation")).isPresent();
  }

  @Test
  void createRedirectsToTheGivenReturnUrl() throws Exception {
    mockMvc
        .perform(post("/genres").param("name", "habitation").param("color", "#22c55e").param("returnUrl", "/somewhere"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/somewhere"));
  }

  @Test
  void createIgnoresAnUntrustedReturnUrlAndFallsBackToTheGenresList() throws Exception {
    mockMvc
        .perform(post("/genres").param("name", "habitation").param("color", "#22c55e").param("returnUrl", "//evil.example"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/genres"));
  }

  @Test
  void createWithAnEmptyNameAndColorRedisplaysTheFormWithTheErrorInsteadOfRedirecting() throws Exception {
    mockMvc
        .perform(post("/genres").param("name", "").param("color", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("required")));
  }

  @Test
  void editFormShowsTheGenresCurrentValues() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(get("/genres/habitation/edit")).andExpect(status().isOk()).andExpect(content().string(containsString("habitation")));
  }

  @Test
  void deletesAnUncitedGenre() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(post("/genres/habitation/delete")).andExpect(status().isOk());

    assertThat(definitionsStore.current().genres()).isEmpty();
  }

  @Test
  void showsTheCitingTagAndRuleWhenAGenreIsCited() throws Exception {
    Genre habitation = new Genre("habitation", "habitation", "#22c55e", true);
    Tag tag = new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true);
    Rule rule =
        new Rule(
            "facture-generique",
            "Facture générique",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("facture"))),
            "personnes/{habitation}",
            null,
            null,
            List.of("habitation"),
            true);
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true)), List.of(rule), List.of(habitation), List.of(tag)));

    mockMvc
        .perform(get("/genres"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")))
        .andExpect(content().string(containsString("Facture générique")))
        .andExpect(content().string(containsString("Deactivate instead")));
  }
}

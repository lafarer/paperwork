package be.lafargue.paperwork.core.naming;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class PathTemplateTest {

  @Test
  void replacesKnownTokens() {
    assertThat(PathTemplate.resolve("divers/{type}", Map.of("type", "facture"))).isEqualTo("divers/facture");
  }

  @Test
  void leavesUnknownTokensAsIs() {
    assertThat(PathTemplate.resolve("{date}_{type}", Map.of("type", "facture")))
        .isEqualTo("{date}_facture");
  }

  @Test
  void aTemplateWithoutAnyTokenIsReturnedUnchanged() {
    assertThat(PathTemplate.resolve("divers/eau", Map.of())).isEqualTo("divers/eau");
  }

  @Test
  void replacesSeveralOccurrencesOfTheSameToken() {
    assertThat(PathTemplate.resolve("{année}/{type}/{année}", Map.of("type", "facture", "année", "2026")))
        .isEqualTo("2026/facture/2026");
  }

  @Test
  void slugifiesTheRuleSFixedTextOnceItsSegmentIsFullyResolved() {
    assertThat(PathTemplate.resolve("Emploi/{employeur}", Map.of("employeur", "azerty"))).isEqualTo("emploi/azerty");
  }

  @Test
  void aLiteralUnderscoreInAPathIsJustTextToSlugifyNotAStructuralSeparator() {
    assertThat(PathTemplate.resolve("Emploi_{employeur}", Map.of("employeur", "azerty"))).isEqualTo("emploi-azerty");
  }

  @Test
  void leavesASegmentSFixedTextUnslugifiedWhileOneOfItsTokensIsStillUnknown() {
    assertThat(PathTemplate.resolve("Emploi_{employeur}", Map.of())).isEqualTo("Emploi_{employeur}");
  }

  @Test
  void resolveFileNameSlugifiesEachPartButKeepsTheUnderscoreThatSeparatesThem() {
    assertThat(PathTemplate.resolveFileName("Emploi_{employeur}", Map.of("employeur", "azerty"))).isEqualTo("emploi_azerty");
  }

  @Test
  void resolveFileNameKeepsMatchingAnAlreadySlugifiedFileNameTemplate() {
    assertThat(PathTemplate.resolveFileName("{date}_fiche-de-paie_acme", Map.of("date", "2026-03-01")))
        .isEqualTo("2026-03-01_fiche-de-paie_acme");
  }

  @Test
  void resolveFileNameSlugifiesAResolvedPartEvenWhileAnotherPartSTokenIsStillUnknown() {
    assertThat(PathTemplate.resolveFileName("Emploi_{employeur}", Map.of())).isEqualTo("emploi_{employeur}");
  }

  @Test
  void tokensInListsEachTokenNameInOrderWithoutBraces() {
    assertThat(PathTemplate.tokensIn("{type}/{annee}_{type}")).containsExactly("type", "annee", "type");
  }

  @Test
  void tokensInReturnsAnEmptyListWhenThereIsNoToken() {
    assertThat(PathTemplate.tokensIn("divers/eau")).isEmpty();
  }
}

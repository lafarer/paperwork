package be.lafargue.paperwork.core.naming;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import org.junit.jupiter.api.Test;

class FreeNameTest {

  @Test
  void returnsTheBaseNameWhenItIsFree() {
    assertThat(FreeName.find("2026-10-15", existing(Set.of()))).isEqualTo("2026-10-15");
  }

  @Test
  void addsASuffixWhenTheBaseNameIsTaken() {
    assertThat(FreeName.find("2026-10-15", existing(Set.of("2026-10-15")))).isEqualTo("2026-10-15_2");
  }

  @Test
  void keepsIncrementingTheSuffixUntilOneIsFree() {
    assertThat(FreeName.find("2026-10-15", existing(Set.of("2026-10-15", "2026-10-15_2", "2026-10-15_3"))))
        .isEqualTo("2026-10-15_4");
  }

  private static java.util.function.Predicate<String> existing(Set<String> taken) {
    return taken::contains;
  }
}

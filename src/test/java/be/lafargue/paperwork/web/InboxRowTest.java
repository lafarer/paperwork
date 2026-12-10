package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

import org.junit.jupiter.api.Test;

class InboxRowTest {

  @Test
  void formatsBytesBelowOneThousand() {
    InboxRow.FormattedSize size = InboxRow.formattedSize(481);

    assertThat(size.value()).isEqualTo(481);
    assertThat(size.decimals()).isZero();
    assertThat(size.unitMessageKey()).isEqualTo("inbox_unit_bytes");
  }

  @Test
  void formatsKilobytes() {
    InboxRow.FormattedSize size = InboxRow.formattedSize(481_167);

    assertThat(size.value()).isCloseTo(481.167, offset(0.001));
    assertThat(size.decimals()).isEqualTo(1);
    assertThat(size.unitMessageKey()).isEqualTo("inbox_unit_kilobytes");
  }

  @Test
  void formatsMegabytes() {
    InboxRow.FormattedSize size = InboxRow.formattedSize(12_345_678);

    assertThat(size.value()).isCloseTo(12.345678, offset(0.001));
    assertThat(size.unitMessageKey()).isEqualTo("inbox_unit_megabytes");
  }

  @Test
  void formatsGigabytes() {
    InboxRow.FormattedSize size = InboxRow.formattedSize(2_345_678_901L);

    assertThat(size.value()).isCloseTo(2.345678901, offset(0.001));
    assertThat(size.unitMessageKey()).isEqualTo("inbox_unit_gigabytes");
  }
}

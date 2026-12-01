package be.lafargue.paperwork.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class Sha256Test {

  @Test
  void computesTheKnownDigestOfFixedBytes() throws IOException {
    String hex = Sha256.hex(new ByteArrayInputStream("hello paperwork".getBytes(StandardCharsets.UTF_8)));

    assertThat(hex).isEqualTo("6ef21b88718c0e4754d037e2703975663aa2d25d46248b377152c14a6fca4c3b");
  }

  @Test
  void identicalContentGivesTheSameDigest() throws IOException {
    String first = Sha256.hex(new ByteArrayInputStream("same content".getBytes(StandardCharsets.UTF_8)));
    String second = Sha256.hex(new ByteArrayInputStream("same content".getBytes(StandardCharsets.UTF_8)));

    assertThat(first).isEqualTo(second);
  }
}

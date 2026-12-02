package pe.axiz.initializr.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import pe.axiz.codegen.output.GeneratedProject;

class PublicationIdentityTest {
  private static final UUID OPERATION = UUID.fromString("00000000-0000-0000-0000-000000000001");

  @Test
  void markerAuthenticatesLengthDelimitedIdentityAndCanonicalUtf8Content() {
    byte[] bytes = new byte[32];
    for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) i;
    var identity = new PublicationIdentity(Base64.getEncoder().encodeToString(bytes));
    var files = new LinkedHashMap<String, byte[]>();
    files.put("z.txt", "ñ".getBytes(StandardCharsets.UTF_8));
    files.put("a.txt", "alpha".getBytes(StandardCharsets.UTF_8));
    var project = new GeneratedProject("demo", files);
    // Vector calculado independientemente con hashlib/hmac de Python y longitudes uint32
    // big-endian.
    assertThat(identity.marker(project, OPERATION, "corporate-user", "org/payments"))
        .isEqualTo(
            "[axiz-init-v1:00000000-0000-0000-0000-000000000001:"
                + "cffeabe019b06aab3ff6cdc1e3fcad272e903ee89440b0d7b7f73ee91d5b7a15:"
                + "zAjxjnytM65dnGW5TxBIXMp3jzGHPTb8gdUCnCDsgvQ]");
    assertThat(identity.marker(project, OPERATION, "a", "bc"))
        .isNotEqualTo(identity.marker(project, OPERATION, "ab", "c"));
    var left = new GeneratedProject("demo", Map.of("ab", new byte[] {'c'}));
    var right = new GeneratedProject("demo", Map.of("a", new byte[] {'b', 'c'}));
    assertThat(identity.marker(left, OPERATION, "user", "org/repo"))
        .isNotEqualTo(identity.marker(right, OPERATION, "user", "org/repo"));
    // La higiene de memoria se comprueba sobre el almacenamiento real que se va a limpiar.
    byte[] retained = (byte[]) ReflectionTestUtils.getField(identity, "key");
    assertThat(retained).isNotNull().isNotEqualTo(new byte[32]);
    identity.close();
    assertThat(retained).containsOnly((byte) 0);
    identity.close();
  }
}

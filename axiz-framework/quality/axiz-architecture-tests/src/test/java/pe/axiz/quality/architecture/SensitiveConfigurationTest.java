package pe.axiz.quality.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.mock.env.MockEnvironment;

class SensitiveConfigurationTest {
  private static final String CANARY = "sensitive-reference-canary";

  @Test
  void boundRecordsDoNotExposeSecretsReferencesOrEndpointsInToString() throws Exception {
    var cases =
        List.of(
            new Fixture(
                "pe.axiz.spring.audit.AxizAuditProperties$Integrity",
                Map.of("mode", "HMAC", "hmac-secret", CANARY, "hmac-key-id", CANARY)),
            new Fixture(
                "pe.axiz.spring.httpclient.AxizHttpClientProperties$Auth",
                Map.of(
                    "client-secret-ref",
                    CANARY,
                    "api-key-ref",
                    CANARY,
                    "token-uri",
                    "https://" + CANARY + ".test")),
            new Fixture(
                "pe.axiz.spring.soap.AxizSoapProperties$Client",
                Map.of(
                    "endpoint",
                    "https://" + CANARY + ".test",
                    "username",
                    CANARY,
                    "password-ref",
                    CANARY,
                    "password-mode",
                    "TEXT")),
            new Fixture(
                "pe.axiz.spring.crypto.kms.AxizCryptoKmsProperties", Map.of("key-id", CANARY)),
            new Fixture(
                "pe.axiz.spring.crypto.AxizCryptoProperties$Fields",
                Map.of("current-key-id", CANARY, "key-ids[0]", CANARY, "secret-prefix", CANARY)),
            new Fixture(
                "pe.axiz.spring.dynamodb.AxizDynamoCursorProperties",
                Map.of("current-key-id", CANARY, "key-ids[0]", CANARY, "secret-prefix", CANARY)),
            new Fixture(
                "pe.axiz.spring.storage.s3.AxizStorageS3Properties",
                Map.of("bucket", CANARY, "kms-key-id", CANARY)),
            new Fixture(
                "pe.axiz.spring.r2dbc.AxizR2dbcProperties$Reader",
                Map.of("url", "r2dbc:postgresql://" + CANARY + "@localhost/test")),
            new Fixture(
                "pe.axiz.spring.tokenization.vault.redis.AxizTokenizationRedisProperties$Redis",
                Map.of("host", "localhost", "username", CANARY, "password-secret", CANARY)),
            new Fixture(
                "pe.axiz.spring.aws.AxizAwsClientProperties",
                Map.of("endpoint", "https://" + CANARY + ".test")));
    for (var fixture : cases) {
      var env = new MockEnvironment();
      fixture.values().forEach((name, value) -> env.withProperty("fixture." + name, value));
      Object value = Binder.get(env).bindOrCreate("fixture", Class.forName(fixture.type()));
      assertThat(value.toString()).as(fixture.type()).doesNotContain(CANARY);
    }
  }

  private record Fixture(String type, Map<String, String> values) {}
}

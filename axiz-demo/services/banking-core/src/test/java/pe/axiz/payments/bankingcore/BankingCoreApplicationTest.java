package pe.axiz.payments.bankingcore;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.localstack.LocalStackContainer;
import pe.axiz.spring.security.AxizJwtConverter;
import pe.axiz.spring.test.LocalStackTestConfiguration;
import pe.axiz.spring.test.RedisTestConfiguration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Arranca el servicio completo contra dependencias reales en contenedores (Testcontainers):
 * cableado, configuración, migraciones y salud. Requiere Docker.
 */
@SpringBootTest(
    properties = {
      "axiz.config.environment=test",
      "axiz.transport.allow-plain-http=true",
      "axiz.transport.allow-insecure-data-stores=true"
    })
@AutoConfigureMockMvc
@Import({
  RedisTestConfiguration.class,
  LocalStackTestConfiguration.class,
  BankingCoreApplicationTest.AuditQueue.class
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BankingCoreApplicationTest {
  @TestConfiguration(proxyBeanMethods = false)
  static class AuditQueue {
    @Bean(destroyMethod = "close")
    SqsClient demoAuditSqs(LocalStackContainer localstack) {
      return SqsClient.builder()
          .endpointOverride(localstack.getEndpoint())
          .region(Region.of(localstack.getRegion()))
          .credentialsProvider(
              StaticCredentialsProvider.create(
                  AwsBasicCredentials.create(localstack.getAccessKey(), localstack.getSecretKey())))
          .build();
    }

    @Bean
    DynamicPropertyRegistrar demoAuditDestination(SqsClient sqs) {
      String url = sqs.createQueue(request -> request.queueName("demo-audit")).queueUrl();
      return registry -> registry.add("axiz.audit.sqs.queue-url", () -> url);
    }
  }

  @Test
  void rejectsReferencesThatCannotBeRepresentedInXmlBeforeCallingTheCore(
      @Autowired MockMvc mvc, @Autowired AxizJwtConverter converter) throws Exception {
    var identity =
        authentication(
            converter.convert(
                Jwt.withTokenValue("synthetic-xml-boundary")
                    .header("alg", "RS256")
                    .issuer("https://issuer.example.test")
                    .subject("payment-process")
                    .claim("azp", "payment-process")
                    .claim("scope", "payments:process")
                    .claim("axiz_token_kind", "service")
                    .build()));
    var mapper = JsonMapper.builder().enable(JsonWriteFeature.ESCAPE_NON_ASCII).build();
    for (String path : new String[] {"/v1/debits", "/v1/credits"}) {
      for (int code : new int[] {0, 1, 11, 31, 0xD800, 0xFFFE}) {
        String body =
            mapper.writeValueAsString(
                Map.of(
                    "accountId",
                    "1910012345678",
                    "amount",
                    1.25,
                    "currency",
                    "PEN",
                    "reference",
                    String.valueOf((char) code)));
        mvc.perform(
                post(path)
                    .with(identity)
                    .header("Idempotency-Key", "xml-boundary-" + code)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isBadRequest());
      }
    }
  }

  @Test
  void startsAndReportsHealth(@Autowired MockMvc mvc) throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
  }
}

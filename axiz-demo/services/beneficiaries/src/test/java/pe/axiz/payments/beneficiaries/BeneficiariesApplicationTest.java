package pe.axiz.payments.beneficiaries;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import pe.axiz.spring.security.AxizJwtConverter;
import pe.axiz.spring.test.EphemeralSecrets;
import pe.axiz.spring.test.LocalStackTestConfiguration;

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
@Import({LocalStackTestConfiguration.class})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BeneficiariesApplicationTest {

  @DynamicPropertySource
  static void secrets(DynamicPropertyRegistry registry) {
    EphemeralSecrets.register(registry, "cursor-key-v1", "field-key-v1");
  }

  @Test
  void rejectsMalformedIdentifiersBeforeReachingDynamoDb(
      @Autowired MockMvc mvc, @Autowired AxizJwtConverter converter) throws Exception {
    var identity =
        authentication(
            converter.convert(
                Jwt.withTokenValue("synthetic-boundary-token")
                    .header("alg", "RS256")
                    .issuer("https://issuer.example.test")
                    .subject("C1001")
                    .claim("azp", "payments-web")
                    .claim("scope", "payments:channel")
                    .build()));
    for (HttpMethod method : new HttpMethod[] {HttpMethod.GET, HttpMethod.PUT, HttpMethod.DELETE}) {
      for (String id : new String[] {"A".repeat(65), "A".repeat(2100), "a.b", "other@email", "á"}) {
        mvc.perform(
                request(method, "/v1/customers/C1001/beneficiaries/" + id)
                    .with(identity)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"alias\":\"New alias\"}"))
            .andExpect(status().isBadRequest());
      }
    }
  }

  @Test
  void startsAndReportsHealth(@Autowired MockMvc mvc) throws Exception {
    mvc.perform(get("/actuator/health")).andExpect(status().isOk());
  }
}

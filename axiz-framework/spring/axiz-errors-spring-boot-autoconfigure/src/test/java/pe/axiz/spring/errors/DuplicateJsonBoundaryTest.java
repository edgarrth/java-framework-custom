package pe.axiz.spring.errors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.codec.autoconfigure.CodecsAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.webflux.autoconfigure.WebFluxAutoConfiguration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import pe.axiz.spring.foundation.AxizFoundationAutoConfiguration;
import tools.jackson.databind.json.JsonMapper;

class DuplicateJsonBoundaryTest {
  private static final String[] INVALID = {
    "{\"amount\":1,\"amount\":9999}", "{\"customer\":{\"secret-canary\":1,\"secret-canary\":9999}}"
  };

  @RestController
  static class Endpoint {
    final AtomicInteger calls = new AtomicInteger();

    @PostMapping("/payments")
    Map<String, Object> post(@RequestBody Map<String, Object> value) {
      calls.incrementAndGet();
      return value;
    }
  }

  @Test
  void mvcReturnsSafe400WithoutInvokingTheHandler() {
    new ApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizFoundationAutoConfiguration.class,
                JacksonAutoConfiguration.class,
                AxizErrorsAutoConfiguration.class))
        .run(
            context -> {
              var endpoint = new Endpoint();
              var mvc =
                  MockMvcBuilders.standaloneSetup(endpoint)
                      .setMessageConverters(
                          new JacksonJsonHttpMessageConverter(context.getBean(JsonMapper.class)))
                      .setControllerAdvice(
                          new ProblemControllerAdvice(context.getBean(ProblemResponder.class)))
                      .build();
              for (String json : INVALID) {
                var result =
                    mvc.perform(
                            post("/payments").contentType(MediaType.APPLICATION_JSON).content(json))
                        .andExpect(status().isBadRequest())
                        .andReturn()
                        .getResponse();
                assertThat(result.getContentType()).startsWith("application/problem+json");
                assertThat(result.getContentAsString()).doesNotContain("9999", "secret-canary");
              }
              assertThat(endpoint.calls.get()).isZero();
              mvc.perform(
                      post("/payments")
                          .contentType(MediaType.APPLICATION_JSON)
                          .content("{\"amount\":1}"))
                  .andExpect(status().isOk());
              assertThat(endpoint.calls.get()).isEqualTo(1);
            });
  }

  @Test
  void webfluxUsesTheSamePolicyAndSafeProblemMapping() {
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                AxizFoundationAutoConfiguration.class,
                JacksonAutoConfiguration.class,
                CodecsAutoConfiguration.class,
                WebFluxAutoConfiguration.class,
                AxizErrorsAutoConfiguration.class))
        .withBean(Endpoint.class)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var client = WebTestClient.bindToApplicationContext(context).build();
              for (String json : INVALID) {
                client
                    .post()
                    .uri("/payments")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(json)
                    .exchange()
                    .expectStatus()
                    .isBadRequest()
                    .expectHeader()
                    .contentTypeCompatibleWith("application/problem+json")
                    .expectBody(String.class)
                    .value(body -> assertThat(body).doesNotContain("9999", "secret-canary"));
              }
              assertThat(context.getBean(Endpoint.class).calls.get()).isZero();
              client
                  .post()
                  .uri("/payments")
                  .contentType(MediaType.APPLICATION_JSON)
                  .bodyValue("{\"amount\":1}")
                  .exchange()
                  .expectStatus()
                  .isOk();
              assertThat(context.getBean(Endpoint.class).calls.get()).isEqualTo(1);
            });
  }
}

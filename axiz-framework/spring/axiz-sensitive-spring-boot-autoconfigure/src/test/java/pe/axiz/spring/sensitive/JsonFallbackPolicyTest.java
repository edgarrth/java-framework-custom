package pe.axiz.spring.sensitive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.http.codec.autoconfigure.CodecsAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.ServerHttpMessageConvertersCustomizer;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.webflux.autoconfigure.HttpHandlerAutoConfiguration;
import org.springframework.boot.webflux.autoconfigure.WebFluxAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import pe.axiz.core.sensitive.MaskingPolicy;
import pe.axiz.spring.foundation.AxizJsonProperties;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class JsonFallbackPolicyTest {
  @Test
  void servletConverterRejectsDuplicatesEvenWithATolerantDonatedMapper() {
    var donated = JsonMapper.builder().build();
    new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizSensitiveAutoConfiguration.class))
        .withBean(JsonMapper.class, () -> donated)
        .run(
            context -> {
              var builder = HttpMessageConverters.forServer();
              context.getBean(ServerHttpMessageConvertersCustomizer.class).customize(builder);
              var converters = new ArrayList<HttpMessageConverter<?>>();
              builder.build().forEach(converters::add);
              var converter =
                  converters.stream()
                      .filter(JacksonJsonHttpMessageConverter.class::isInstance)
                      .map(JacksonJsonHttpMessageConverter.class::cast)
                      .findFirst()
                      .orElseThrow();
              var mvc =
                  MockMvcBuilders.standaloneSetup(new PaymentController())
                      .setMessageConverters(converter)
                      .build();
              for (String json :
                  new String[] {
                    "{\"amount\":1,\"amount\":1000}", "{\"payment\":{\"amount\":1,\"amount\":1000}}"
                  }) {
                var request = new MockHttpInputMessage(json.getBytes(StandardCharsets.UTF_8));
                request.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                assertThrows(
                    HttpMessageNotReadableException.class,
                    () -> converter.read(Map.class, request));
                mvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest());
              }
              assertThat(donated.readTree("{\"amount\":1,\"amount\":1000}").get("amount").asInt())
                  .isEqualTo(1000);
            });
  }

  @RestController
  static class PaymentController {
    @PostMapping("/payments")
    Map<String, Object> payment(@RequestBody Map<String, Object> value) {
      return value;
    }
  }

  @Test
  void realBootMvcConvertersRejectDuplicatesWithADonatedMapper() {
    new WebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                JacksonAutoConfiguration.class,
                HttpMessageConvertersAutoConfiguration.class,
                WebMvcAutoConfiguration.class,
                AxizSensitiveAutoConfiguration.class))
        .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
        .withBean(PaymentController.class, PaymentController::new)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var mvc =
                  MockMvcBuilders.webAppContextSetup(context.getSourceApplicationContext()).build();
              mvc.perform(
                      post("/payments")
                          .contentType(MediaType.APPLICATION_JSON)
                          .content("{\"amount\":1,\"amount\":1000}"))
                  .andExpect(status().isBadRequest());
              mvc.perform(
                      post("/payments")
                          .contentType(MediaType.APPLICATION_JSON)
                          .content("{\"amount\":1}"))
                  .andExpect(status().isOk());
            });
  }

  @Test
  void webFluxReadsWithTheSameDuplicatePolicyAndKeepsTheDonatedMapperUnchanged() {
    var donated = JsonMapper.builder().build();
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(
            AutoConfigurations.of(
                JacksonAutoConfiguration.class,
                CodecsAutoConfiguration.class,
                WebFluxAutoConfiguration.class,
                HttpHandlerAutoConfiguration.class,
                AxizSensitiveAutoConfiguration.class))
        .withUserConfiguration(ReactiveConfiguration.class)
        .withBean(JsonMapper.class, () -> donated)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var client = WebTestClient.bindToApplicationContext(context).build();
              client
                  .post()
                  .uri("/payments")
                  .contentType(MediaType.APPLICATION_JSON)
                  .bodyValue("{\"amount\":1,\"amount\":1000}")
                  .exchange()
                  .expectStatus()
                  .isBadRequest();
              client
                  .post()
                  .uri("/payments")
                  .contentType(MediaType.APPLICATION_JSON)
                  .bodyValue("{\"amount\":1}")
                  .exchange()
                  .expectStatus()
                  .isOk();
              assertThat(donated.readTree("{\"amount\":1,\"amount\":1000}").get("amount").asInt())
                  .isEqualTo(1000);
            });
  }

  @Configuration(proxyBeanMethods = false)
  static class ReactiveConfiguration {
    @Bean
    PaymentController paymentController() {
      return new PaymentController();
    }
  }

  @Test
  void responseFallbackReceivesTheContextPolicy() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizSensitiveAutoConfiguration.class))
        .withPropertyValues("axiz.json.max-nesting-depth=2")
        .run(
            context -> {
              assertThat(context).hasNotFailed().doesNotHaveBean(JsonMapper.class);
              var mapper =
                  AxizSensitiveAutoConfiguration.responseMapper(
                      context.getBeanProvider(JsonMapper.class),
                      context.getBean(MaskingPolicy.class),
                      context.getBean(AxizJsonProperties.class));
              assertThrows(
                  JacksonException.class, () -> mapper.readTree("{\"a\":{\"b\":{\"c\":1}}}"));
            });
  }
}

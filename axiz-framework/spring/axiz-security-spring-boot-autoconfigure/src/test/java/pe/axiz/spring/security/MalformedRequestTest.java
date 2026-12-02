package pe.axiz.spring.security;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.Filter;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import pe.axiz.core.errors.ErrorCatalog;
import pe.axiz.core.errors.ProblemFactory;

class MalformedRequestTest {
  @Test
  void firewallWritesBadRequestWithoutDispatchingToTheProtectedErrorEndpoint() {
    new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizSecurityAutoConfiguration.class))
        .withPropertyValues(
            "axiz.security.issuers[0].issuer=https://issuer.example",
            "axiz.security.issuers[0].audiences[0]=api")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(context).doesNotHaveBean(ProblemFactory.class);
              var chain = context.getBean("springSecurityFilterChain", Filter.class);
              for (String path :
                  new String[] {"/payments/a;b", "/payments/a%3Bb", "/payments/%0d%0a"}) {
                var request = new MockHttpServletRequest("GET", path);
                var response = new MockHttpServletResponse();
                var reached = new AtomicBoolean();
                chain.doFilter(request, response, (req, res) -> reached.set(true));
                assertThat(reached).isFalse();
                assertThat(response.getStatus()).isEqualTo(400);
                assertThat(response.getContentType()).startsWith("application/problem+json");
                assertThat(response.getContentAsString())
                    .contains("AXZ-CORE-0001")
                    .doesNotContain("semicolon", "rejected", "%0d%0a", "instance");
                assertThat(response.getHeader("WWW-Authenticate")).isNull();
                assertThat(response.getErrorMessage()).isNull();
                assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
                assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
              }
              var protectedResponse = new MockHttpServletResponse();
              chain.doFilter(
                  new MockHttpServletRequest("GET", "/error"),
                  protectedResponse,
                  (req, res) -> {
                    throw new AssertionError("/error remains protected");
                  });
              assertThat(protectedResponse.getStatus()).isEqualTo(401);
            });
  }

  @Test
  void consumerHandlerIsHonored() {
    RequestRejectedHandler custom = (request, response, failure) -> response.setStatus(422);
    new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizSecurityAutoConfiguration.class))
        .withPropertyValues(
            "axiz.security.issuers[0].issuer=https://issuer.example",
            "axiz.security.issuers[0].audiences[0]=api")
        .withBean(RequestRejectedHandler.class, () -> custom)
        .run(
            context -> {
              assertThat(context).hasSingleBean(RequestRejectedHandler.class);
              assertThat(context.getBean(RequestRejectedHandler.class)).isSameAs(custom);
              var response = new MockHttpServletResponse();
              context
                  .getBean("springSecurityFilterChain", Filter.class)
                  .doFilter(
                      new MockHttpServletRequest("GET", "/payments/a;b"),
                      response,
                      (request, reply) -> {
                        throw new AssertionError("rejected request reached application");
                      });
              assertThat(response.getStatus()).isEqualTo(422);
            });
  }

  @Test
  void rejectionMarksTheCurrentObservation() {
    var observed = new AtomicReference<Throwable>();
    var registry = ObservationRegistry.create();
    registry
        .observationConfig()
        .observationHandler(
            new ObservationHandler<Observation.Context>() {
              @Override
              public boolean supportsContext(Observation.Context context) {
                return true;
              }

              @Override
              public void onError(Observation.Context context) {
                observed.set(context.getError());
              }
            });
    new WebApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AxizSecurityAutoConfiguration.class))
        .withPropertyValues(
            "axiz.security.issuers[0].issuer=https://issuer.example",
            "axiz.security.issuers[0].audiences[0]=api")
        .withBean(ObservationRegistry.class, () -> registry)
        .run(
            context -> {
              var observation = Observation.start("rejection-fixture", registry);
              try (var scope = observation.openScope()) {
                context
                    .getBean(RequestRejectedHandler.class)
                    .handle(
                        new MockHttpServletRequest(),
                        new MockHttpServletResponse(),
                        new RequestRejectedException("internal detail"));
              } finally {
                observation.stop();
              }
              assertThat(observed.get()).isInstanceOf(RequestRejectedException.class);
            });
  }

  @Test
  void factoryUsesContextLocaleWithoutReflectingTheRejectedUri() throws Exception {
    var factory =
        new ProblemFactory(
            ErrorCatalog.defaults(),
            (key, locale, parameters) -> Optional.of(locale.toLanguageTag()),
            List.of(),
            ProblemFactory.Settings.defaults(),
            Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
    var handler = new MalformedRequestHandler(new SecurityProblems(factory));
    var response = new MockHttpServletResponse();
    try {
      LocaleContextHolder.setLocale(Locale.forLanguageTag("es"));
      handler.handle(
          new MockHttpServletRequest("GET", "/private/%0d%0a"),
          response,
          new RequestRejectedException("internal detail"));
      assertThat(response.getContentAsString())
          .contains("\"detail\":\"es\"")
          .doesNotContain("instance", "%0d%0a", "private", "internal detail");
    } finally {
      LocaleContextHolder.resetLocaleContext();
    }
    response.setCommitted(true);
    String body = response.getContentAsString();
    handler.handle(new MockHttpServletRequest(), response, new RequestRejectedException("again"));
    assertThat(response.getContentAsString()).isEqualTo(body);
  }
}

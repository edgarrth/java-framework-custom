package pe.axiz.payments.ux.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import pe.axiz.core.security.AsyncRateLimiter;
import pe.axiz.core.security.AxizPrincipal;
import pe.axiz.core.security.RateLimitKeys;
import pe.axiz.core.security.RateLimiter;

class DastRateLimitConfigurationTest {
  @Test
  void onlyAuthenticatedScannerKeyGetsTheQuotaAndFailurePolicyIsPreserved() {
    var seen = new ArrayList<Long>();
    AsyncRateLimiter delegate =
        (key, limit, window, failOpen) -> {
          seen.add(limit);
          assertThat(failOpen).isFalse();
          assertThat(window).isEqualTo(Duration.ofMinutes(1));
          return CompletableFuture.completedFuture(
              new RateLimiter.Decision(true, limit - 1, Duration.ZERO));
        };
    var environment =
        new MockEnvironment()
            .withProperty("axiz.config.environment", "local")
            .withProperty("axiz.security.rate-limit.rules[0].name", "payment-submission")
            .withProperty("axiz.security.rate-limit.rules[0].key", "client")
            .withProperty("axiz.security.issuers[0].issuer", "http://localhost/issuer");
    var processor = DastRateLimitConfiguration.dastScannerQuota(environment);
    var decorated =
        (AsyncRateLimiter) processor.postProcessAfterInitialization(delegate, "limiter");
    for (String client : List.of("dast-payments-ux", "payments-web", "dast-payments-ux-extra"))
      decorated.tryAcquire(
          RateLimitKeys.forClient(
              AxizPrincipal.builder().issuer("http://localhost/issuer").clientId(client).build(),
              "payment-submission"),
          100,
          Duration.ofMinutes(1),
          false);
    decorated.tryAcquire(
        "rl:other:issuer-hash:dast-payments-ux", 100, Duration.ofMinutes(1), false);
    assertThat(seen).containsExactly(100_000L, 100L, 100L, 100L);
    environment.setProperty("axiz.security.rate-limit.rules[0].key", "subject");
    assertThrows(
        IllegalStateException.class,
        () -> DastRateLimitConfiguration.dastScannerQuota(environment));
    var other = new Object();
    assertThat(processor.postProcessAfterInitialization(other, "other")).isSameAs(other);
    assertThrows(
        IllegalStateException.class,
        () ->
            DastRateLimitConfiguration.dastScannerQuota(
                new MockEnvironment().withProperty("axiz.config.environment", "prod")));
  }
}

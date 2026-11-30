package pe.axiz.payments.ux.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import pe.axiz.core.security.AsyncRateLimiter;
import pe.axiz.core.security.AxizPrincipal;
import pe.axiz.core.security.RateLimitKeys;

/** Presupuesto de ataques exclusivo del cliente del escáner en la demo local. */
@Configuration(proxyBeanMethods = false)
@Profile("local & dast")
public class DastRateLimitConfiguration {
  private DastRateLimitConfiguration() {}

  @Bean
  static BeanPostProcessor dastScannerQuota(Environment environment) {
    if (!"local".equals(environment.getProperty("axiz.config.environment")))
      throw new IllegalStateException("The DAST quota is only permitted in the local demo");
    if (!"payment-submission"
            .equals(environment.getProperty("axiz.security.rate-limit.rules[0].name"))
        || !"client".equals(environment.getProperty("axiz.security.rate-limit.rules[0].key")))
      throw new IllegalStateException("The scanner quota requires the client-based payment rule");
    String scannerKey =
        RateLimitKeys.forClient(
            AxizPrincipal.builder()
                .issuer(environment.getRequiredProperty("axiz.security.issuers[0].issuer"))
                .clientId("dast-payments-ux")
                .build(),
            "payment-submission");
    return new BeanPostProcessor() {
      @Override
      public Object postProcessAfterInitialization(Object bean, String name) {
        if (bean instanceof AsyncRateLimiter limiter)
          return (AsyncRateLimiter)
              (key, limit, window, failOpen) ->
                  limiter.tryAcquire(
                      key, key.equals(scannerKey) ? 100_000 : limit, window, failOpen);
        return bean;
      }
    };
  }
}

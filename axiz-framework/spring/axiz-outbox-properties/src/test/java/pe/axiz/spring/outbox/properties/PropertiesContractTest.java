package pe.axiz.spring.outbox.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PropertiesContractTest {
  @Test
  void rejectsAuditBudgetsOutsideTheAdapterContractDuringBinding() {
    for (var invalid : List.of("0s", "-1ns", "60001ms")) {
      assertThatThrownBy(
              () ->
                  new Binder(
                          new MapConfigurationPropertySource(
                              Map.of("axiz.outbox.audit-statement-timeout", invalid)))
                      .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxStoreProperties.class)))
          .hasRootCauseInstanceOf(IllegalArgumentException.class)
          .hasRootCauseMessage(
              "axiz.outbox.audit-statement-timeout debe ser positivo y no mayor a 1m");
    }
    assertThat(
            new Binder(
                    new MapConfigurationPropertySource(
                        Map.of("axiz.outbox.audit-statement-timeout", "1m")))
                .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxStoreProperties.class))
                .auditStatementTimeout())
        .isEqualTo(Duration.ofMinutes(1));
  }

  @Test
  void bindsStoreOverridesWithoutChangingTheOtherDefaults() {
    var defaults =
        new Binder().bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxStoreProperties.class));
    assertThat(defaults.table()).isEqualTo("axiz_outbox");
    assertThat(defaults.auditChainTable()).isEqualTo("axiz_audit_chain");
    assertThat(defaults.auditStatementTimeout()).isEqualTo(Duration.ofSeconds(2));
    var configured =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of(
                        "axiz.outbox.table",
                        "tenant_outbox",
                        "axiz.outbox.audit-statement-timeout",
                        "250ms")))
            .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxStoreProperties.class));
    assertThat(configured.table()).isEqualTo("tenant_outbox");
    assertThat(configured.auditStatementTimeout()).isEqualTo(Duration.ofMillis(250));
    assertThat(configured.auditChainTable()).isEqualTo(defaults.auditChainTable());
  }

  @Test
  void bindsNestedDefaultsAndRejectsInvalidLeaseBudgets() {
    var defaults =
        new Binder().bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxProperties.class));
    assertThat(defaults.relay().leaseDuration()).isEqualTo(Duration.ofMinutes(3));
    assertThat(defaults.relay().publishBudget()).isNull();
    assertThat(defaults.relay().shutdownGrace()).isEqualTo(Duration.ofSeconds(15));
    for (var overrides :
        List.of(
            Map.of("axiz.outbox.relay.lease-duration", "0s"),
            Map.of("axiz.outbox.relay.claim-allowance", "-1s"),
            Map.of("axiz.outbox.relay.publish-budget", "0s"),
            Map.of("axiz.outbox.relay.shutdown-grace", "301s"))) {
      assertThatThrownBy(
              () ->
                  new Binder(new MapConfigurationPropertySource(overrides))
                      .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxProperties.class)))
          .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
    var explicit =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of("axiz.outbox.relay.shutdown-grace", "0s")))
            .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxProperties.class));
    assertThat(explicit.relay().shutdownGrace()).isZero();
  }

  @Test
  void namedBuilderMatchesBindingAndEnforcesRequiredValues() {
    var bound =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of("axiz.outbox.relay.publish-budget", "20s")))
            .bindOrCreate("axiz.outbox", Bindable.of(AxizOutboxProperties.class))
            .relay();
    var built =
        AxizOutboxProperties.Relay.builder()
            .enabled(true)
            .pollInterval(Duration.ofSeconds(1))
            .batchSize(100)
            .maxAttempts(10)
            .initialDelay(Duration.ofSeconds(1))
            .maxDelay(Duration.ofMinutes(10))
            .retention(Duration.ofDays(7))
            .purgeInterval(Duration.ofHours(1))
            .leaseDuration(Duration.ofMinutes(3))
            .claimAllowance(Duration.ofSeconds(2))
            .publishBudget(Duration.ofSeconds(20))
            .shutdownGrace(Duration.ofSeconds(15))
            .build();
    assertThat(built).isEqualTo(bound);
    assertThatThrownBy(() -> AxizOutboxProperties.Relay.builder().build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("pollInterval");
  }
}

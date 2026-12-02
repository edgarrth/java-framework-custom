package pe.axiz.spring.inbox.properties;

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
  void bindsTheCommonStoreTableWithoutAProvider() {
    assertThat(
            new Binder()
                .bindOrCreate("axiz.inbox", Bindable.of(AxizInboxStoreProperties.class))
                .table())
        .isEqualTo("axiz_inbox");
    assertThat(
            new Binder(
                    new MapConfigurationPropertySource(Map.of("axiz.inbox.table", "tenant_inbox")))
                .bindOrCreate("axiz.inbox", Bindable.of(AxizInboxStoreProperties.class))
                .table())
        .isEqualTo("tenant_inbox");
  }

  @Test
  void bindsDefaultsAndRejectsUnsafeLeaseAndTransactionPolicies() {
    var defaults = new Binder().bindOrCreate("axiz.inbox", Bindable.of(AxizInboxProperties.class));
    assertThat(defaults.lease()).isEqualTo(Duration.ofMinutes(5));
    assertThat(defaults.retention()).isEqualTo(Duration.ofDays(14));
    assertThat(defaults.transactional()).isEqualTo("auto");
    for (var overrides :
        List.of(
            Map.of("axiz.inbox.lease", "0s"),
            Map.of("axiz.inbox.retention", "5m"),
            Map.of("axiz.inbox.purge-interval", "-1s"),
            Map.of("axiz.inbox.transactional", "maybe"))) {
      assertThatThrownBy(
              () ->
                  new Binder(new MapConfigurationPropertySource(overrides))
                      .bindOrCreate("axiz.inbox", Bindable.of(AxizInboxProperties.class)))
          .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
    var explicit =
        new Binder(new MapConfigurationPropertySource(Map.of("axiz.inbox.transactional", "false")))
            .bindOrCreate("axiz.inbox", Bindable.of(AxizInboxProperties.class));
    assertThat(explicit.transactional()).isEqualTo("false");
  }
}

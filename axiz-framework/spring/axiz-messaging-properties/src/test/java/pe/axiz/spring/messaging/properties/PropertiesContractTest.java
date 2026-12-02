package pe.axiz.spring.messaging.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PropertiesContractTest {
  @Test
  void sharesAwsCallBudgetWithoutRequiringEitherSdk() {
    var defaults =
        new Binder()
            .bindOrCreate(
                "axiz.messaging.aws", Bindable.of(AxizMessagingAwsClientProperties.class));
    assertThat(defaults.apiCallTimeout()).isEqualTo(Duration.ofSeconds(10));
    var configured =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of("axiz.messaging.aws.api-call-timeout", "250ms")))
            .bindOrCreate(
                "axiz.messaging.aws", Bindable.of(AxizMessagingAwsClientProperties.class));
    assertThat(configured.apiCallTimeout()).isEqualTo(Duration.ofMillis(250));
    for (var invalid : java.util.List.of("0s", "-1s")) {
      assertThatThrownBy(
              () ->
                  new Binder(
                          new MapConfigurationPropertySource(
                              Map.of("axiz.messaging.aws.api-call-timeout", invalid)))
                      .bindOrCreate(
                          "axiz.messaging.aws",
                          Bindable.of(AxizMessagingAwsClientProperties.class)))
          .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  void bindsNestedRoutesAndResolvesLogicalAndPhysicalDestinations() {
    var properties =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of(
                        "axiz.messaging.destinations.orders",
                        "kafka:orders",
                        "axiz.messaging.routes.by-type.created",
                        "orders",
                        "axiz.messaging.consumer.subscriptions",
                        "created,cancelled")))
            .bindOrCreate("axiz.messaging", Bindable.of(AxizMessagingProperties.class));
    assertThat(properties.resolve("orders")).isEqualTo("kafka:orders");
    assertThat(properties.resolve("kafka:other")).isEqualTo("kafka:other");
    assertThat(properties.routes().byType()).containsEntry("created", "orders");
    assertThat(properties.consumer().subscriptions()).containsExactly("created", "cancelled");
    assertThat(properties.consumer().transactional()).isTrue();
    assertThatThrownBy(() -> properties.destinations().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> properties.routes().byType().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    assertThatThrownBy(() -> properties.consumer().subscriptions().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    var mutable = new LinkedHashMap<>(Map.of("orders", "kafka:orders"));
    var snapshot =
        new AxizMessagingProperties(
            true, null, "", mutable, properties.consumer(), properties.routes());
    mutable.clear();
    assertThat(snapshot.resolve("orders")).isEqualTo("kafka:orders");
  }

  @Test
  void namedBuilderMatchesBindingAndCopiesSubscriptions() {
    var bound =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of("axiz.messaging.consumer.name", "orders")))
            .bindOrCreate("axiz.messaging", Bindable.of(AxizMessagingProperties.class))
            .consumer();
    var subscriptions = new java.util.ArrayList<String>();
    var builder =
        AxizMessagingProperties.Consumer.builder()
            .name("orders")
            .maxAttempts(5)
            .initialDelay(Duration.ofSeconds(1))
            .maxDelay(Duration.ofMinutes(5))
            .ignoreUnknownTypes(false)
            .subscriptions(subscriptions)
            .deferInterval(Duration.ofSeconds(10))
            .deferMaxWait(Duration.ofMinutes(10))
            .transactional(true)
            .handlerTimeout(Duration.ofSeconds(30));
    subscriptions.add("untrusted");
    assertThat(builder.build()).isEqualTo(bound);
    assertThatThrownBy(() -> AxizMessagingProperties.Consumer.builder().build())
        .isInstanceOf(NullPointerException.class)
        .hasMessage("initialDelay");
  }
}

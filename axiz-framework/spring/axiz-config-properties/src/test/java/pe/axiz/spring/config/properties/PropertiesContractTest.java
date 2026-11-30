package pe.axiz.spring.config.properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PropertiesContractTest {
  @Test
  void preservesMissingAndExplicitlyEmptyIdentity() {
    var absent =
        new Binder()
            .bindOrCreate("spring.application", Bindable.of(ApplicationIdentityProperties.class));
    assertThat(absent.nameOrApplication()).isEqualTo("application");
    assertThatThrownBy(absent::requiredName).isInstanceOf(IllegalStateException.class);
    var empty =
        new Binder(new MapConfigurationPropertySource(Map.of("spring.application.name", "")))
            .bindOrCreate("spring.application", Bindable.of(ApplicationIdentityProperties.class));
    assertThat(empty.requiredName()).isEmpty();
    assertThat(empty.nameOrApplication()).isEmpty();
  }

  @Test
  void bindsRequiredKeysAndProtectsTheSnapshot() {
    var keys = new ArrayList<>(List.of("spring.application.name"));
    var properties = new AxizConfigProperties(true, null, keys);
    keys.clear();
    assertThat(properties.required()).containsExactly("spring.application.name");
    assertThatThrownBy(() -> properties.required().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    var bound =
        new Binder(new MapConfigurationPropertySource(Map.of("axiz.config.required", "one,two")))
            .bindOrCreate("axiz.config", Bindable.of(AxizConfigProperties.class));
    assertThat(bound.required()).containsExactly("one", "two");
    assertThat(bound.environment()).isNull();
  }
}

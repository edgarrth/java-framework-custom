package pe.axiz.spring.tenancy.properties;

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
  void defaultsDoNotTrustAnUnverifiedTenantHeaderAndPathsAreImmutable() {
    var properties =
        new Binder().bindOrCreate("axiz.tenancy", Bindable.of(AxizTenancyProperties.class));
    assertThat(properties.enabled()).isFalse();
    assertThat(properties.trustHeader()).isFalse();
    assertThat(properties.required()).isTrue();
    var paths = new ArrayList<>(List.of("/health"));
    var snapshot = new AxizTenancyProperties(true, "X-Tenant-Id", false, true, paths);
    paths.add("/**");
    assertThat(snapshot.excludedPaths()).containsExactly("/health");
    assertThatThrownBy(() -> snapshot.excludedPaths().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    var explicit =
        new Binder(
                new MapConfigurationPropertySource(
                    Map.of("axiz.tenancy.excluded-paths", "/status,/health")))
            .bindOrCreate("axiz.tenancy", Bindable.of(AxizTenancyProperties.class));
    assertThat(explicit.excludedPaths()).containsExactly("/status", "/health");
  }
}

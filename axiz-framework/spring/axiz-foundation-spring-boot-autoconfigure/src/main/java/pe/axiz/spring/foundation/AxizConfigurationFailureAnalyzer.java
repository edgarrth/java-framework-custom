package pe.axiz.spring.foundation;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;

/**
 * El informe de arranque muestra la propiedad, nunca su valor rechazado ni su origen con secretos.
 */
public final class AxizConfigurationFailureAnalyzer extends AbstractFailureAnalyzer<BindException>
    implements Ordered {
  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }

  @Override
  protected @Nullable FailureAnalysis analyze(Throwable rootFailure, BindException cause) {
    if (!cause.getName().toString().startsWith("axiz.")) return null;
    String property = cause.getName().toString();
    for (Throwable nested = cause; nested != null; nested = nested.getCause()) {
      if (nested instanceof BindException binding) property = binding.getName().toString();
    }
    var safe = new ConfigurationBindingPrivacy.InvalidConfiguration(property);
    return new FailureAnalysis(
        safe.getMessage(),
        "Corrija la propiedad indicada según la metadata y reinicie el servicio. No registre valores de configuración.",
        safe);
  }
}

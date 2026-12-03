package pe.axiz.spring.foundation;

import com.sun.management.HotSpotDiagnosticMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import org.apache.commons.logging.Log;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import pe.axiz.core.commons.Environments;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;
import pe.axiz.spring.config.support.DeploymentEnvironmentPolicy;

/** Verifica la JVM antes de importar configuración y secretos o crear beans. */
public final class JvmHardeningVerifier implements EnvironmentPostProcessor, Ordered {
  private static final Map<String, String> REQUIRED =
      Map.of(
          "DisableAttachMechanism",
          "true",
          "HeapDumpOnOutOfMemoryError",
          "false",
          "CreateCoredumpOnCrash",
          "false",
          "HeapDumpBeforeFullGC",
          "false",
          "HeapDumpAfterFullGC",
          "false",
          "ManagementServer",
          "false");

  private final Log logger;

  public JvmHardeningVerifier(DeferredLogFactory logs) {
    this.logger = logs.getLog(getClass());
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE + 6;
  }

  @Override
  public void postProcessEnvironment(
      ConfigurableEnvironment environment, SpringApplication application) {
    String selected =
        ConfigurationBindingPrivacy.binder(environment)
            .bind("axiz.config.environment", String.class)
            .orElse(null);
    DeploymentEnvironmentPolicy.verify(System.getenv("AXIZ_CONFIG_ENVIRONMENT"), selected);
    if (Environments.allowsInMemoryState(selected)) {
      logger.warn("Verificación JVM omitida por selector explícito local/test/ci");
      return;
    }
    verifyManagementConfiguration(System.getProperties().stringPropertyNames());
    if (HardeningVariant.isNativeImage()) {
      if (HotSpot.available())
        throw new IllegalStateException("La variante nativa no puede ejecutarse sobre HotSpot");
      logger.info(
          "Verificación de flags HotSpot no aplicable: variante nativa fijada durante el build");
      return;
    }
    verify(HotSpot::read);
  }

  // El agente activado con -D no necesariamente cambia el flag ManagementServer.
  static void verifyManagementConfiguration(Set<String> propertyNames) {
    if (propertyNames.stream()
        .anyMatch(
            name ->
                name.startsWith("com.sun.management.jmxremote")
                    || name.equals("com.sun.management.config.file")))
      throw new IllegalStateException(
          "La configuración del agente JMX no está permitida fuera de local/test/ci");
  }

  static void verify(OptionReader reader) {
    var failures = new ArrayList<String>();
    REQUIRED.forEach(
        (flag, expected) -> {
          VmOption option;
          try {
            option = reader.read(flag);
          } catch (RuntimeException | LinkageError failure) {
            // Solo se publica el nombre del flag. El error de un proveedor puede contener
            // argumentos del proceso, rutas o propiedades sensibles.
            throw new IllegalStateException("No se pudo verificar el flag JVM " + flag);
          }
          if (option == null)
            throw new IllegalStateException("No se pudo verificar el flag JVM " + flag);
          if (!expected.equals(option.value()))
            failures.add(flag + " (origen: " + option.origin() + ")");
        });
    if (!failures.isEmpty())
      throw new IllegalStateException("Flags JVM inseguros: " + String.join(", ", failures));
  }

  @FunctionalInterface
  interface OptionReader {
    @Nullable VmOption read(String name);
  }

  record VmOption(String value, String origin) {}

  /** Aísla la API de HotSpot de la resolución del post-processor en un runtime nativo. */
  private static final class HotSpot {
    static boolean available() {
      try {
        return ManagementFactory.getPlatformManagementInterfaces()
            .contains(HotSpotDiagnosticMXBean.class);
      } catch (LinkageError | UnsupportedOperationException unavailable) {
        return false;
      }
    }

    static @Nullable VmOption read(String name) {
      var bean = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
      if (bean == null) return null;
      var option = bean.getVMOption(name);
      return new VmOption(option.getValue(), option.getOrigin().name());
    }
  }
}

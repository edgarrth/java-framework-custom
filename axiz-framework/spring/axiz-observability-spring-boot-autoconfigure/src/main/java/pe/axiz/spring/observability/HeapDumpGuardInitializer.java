package pe.axiz.spring.observability;

import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.actuate.management.HeapDumpWebEndpoint;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.util.ClassUtils;

/**
 * Verifica fuentes tardías y definiciones del endpoint antes de crear beans o abrir el servidor.
 */
public final class HeapDumpGuardInitializer
    implements ApplicationContextInitializer<ConfigurableApplicationContext> {
  @Override
  public void initialize(ConfigurableApplicationContext context) {
    context.addBeanFactoryPostProcessor(
        factory -> {
          if (HeapDumpAccessVerifier.validate(context.getEnvironment())
              && ClassUtils.isPresent(
                  "org.springframework.boot.actuate.management.HeapDumpWebEndpoint",
                  context.getClassLoader())) {
            EndpointCheck.verify(factory);
          }
        });
  }

  // La dependencia de Actuator sigue siendo opcional y se resuelve solo cuando está presente.
  private static final class EndpointCheck {
    static void verify(ConfigurableListableBeanFactory factory) {
      if (factory.getBeanNamesForType(HeapDumpWebEndpoint.class, true, false).length != 0)
        throw new IllegalStateException(
            "HeapDumpWebEndpoint no está permitido fuera de local/test/ci");
    }
  }
}

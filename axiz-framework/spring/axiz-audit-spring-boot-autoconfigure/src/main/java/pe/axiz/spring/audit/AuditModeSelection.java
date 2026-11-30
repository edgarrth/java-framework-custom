package pe.axiz.spring.audit;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import pe.axiz.core.commons.Environments;

/**
 * Política de arranque para los publicadores propios del framework; los publicadores personalizados
 * definen su propia política de entrega.
 */
final class AuditModeSelection {
  private AuditModeSelection() {}

  static boolean development(@Nullable String environment) {
    return Environments.allowsInMemoryState(environment);
  }

  static boolean managed(ConfigurableListableBeanFactory beans) {
    return owned(beans, "axizAuditPublisher", "pe.axiz.spring.audit.AxizAuditAutoConfiguration")
        || (owned(
                beans,
                "axizAsyncAuditEventPublisher",
                "pe.axiz.spring.audit.AxizNativeAuditAutoConfiguration")
            && owned(
                beans,
                "axizReactiveAuditPublisher",
                "pe.axiz.spring.audit.AxizNativeAuditAutoConfiguration"));
  }

  static boolean strictManaged(ConfigurableListableBeanFactory beans) {
    return owned(
            beans,
            "axizStrictAuditPublisher",
            "pe.axiz.spring.audit.AxizStrictAuditAutoConfiguration")
        || owned(
            beans,
            "axizAsyncStrictAuditPublisher",
            "pe.axiz.spring.audit.AxizStrictAuditAutoConfiguration$NativeConfiguration");
  }

  private static boolean owned(ConfigurableListableBeanFactory beans, String name, String owner) {
    if (!beans.containsBeanDefinition(name)) return false;
    String factory = beans.getMergedBeanDefinition(name).getFactoryBeanName();
    if (factory == null) return false;
    Class<?> type = beans.getType(factory);
    return type != null && type.getName().equals(owner);
  }

  static void requireExplicit(@Nullable String environment, @Nullable String mode) {
    if (development(environment) || (mode != null && !mode.isBlank())) return;
    throw new IllegalStateException(
        "Declare axiz.audit.mode (ASYNC, DURABLE or SYNC) outside local/test/ci: "
            + "ASYNC uses an in-memory queue and cannot survive a process crash");
  }
}

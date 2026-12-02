package pe.axiz.quality.architecture;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Usa los espacios de nombres reales de los módulos Maven, incluidas las integraciones empaquetadas
 * de forma independiente.
 */
final class FrameworkModules {
  private record Module(String namespace, boolean neutral) {}

  private static final List<Module> MODULES = read();

  private FrameworkModules() {}

  static String module(String packageName) {
    return MODULES.stream()
        .filter(
            m -> packageName.equals(m.namespace()) || packageName.startsWith(m.namespace() + "."))
        .map(Module::namespace)
        .findFirst()
        .orElseGet(() -> fallback(packageName));
  }

  static boolean neutral(String packageName) {
    String name = module(packageName);
    return MODULES.stream().anyMatch(m -> m.namespace().equals(name) && m.neutral());
  }

  static boolean allowedSpringDependency(String source, String target) {
    String own = module(source);
    String other = module(target);
    // Soporte de binding sin autoactivación: no conoce ninguna capacidad Spring ni foundation.
    if (own.equals("pe.axiz.spring.config.support")) return own.equals(other);
    if (other.equals("pe.axiz.spring.config.support")) return true;
    // Contrato neutral sin lectores ni activación: el entorno pertenece a config.
    if (Set.of(
            "pe.axiz.spring.config.properties",
            "pe.axiz.spring.tenancy.properties",
            "pe.axiz.spring.inbox.properties",
            "pe.axiz.spring.messaging.properties",
            "pe.axiz.spring.outbox.properties")
        .contains(other)) return true;
    if (own.equals(other) || other.equals("pe.axiz.spring.foundation")) return true;
    String capability =
        own.startsWith("pe.axiz.spring.tokenization.vault")
            ? "tokenization.vault"
            : own.substring("pe.axiz.spring.".length()).split("\\.")[0];
    // Una integración puede depender de su base; se prohíben la dependencia inversa y las
    // dependencias entre hermanas.
    if (!own.equals("pe.axiz.spring." + capability) && other.equals("pe.axiz.spring." + capability))
      return true;
    if (other.equals("pe.axiz.spring.aws"))
      return own.equals("pe.axiz.spring.dynamodb")
          || own.equals("pe.axiz.spring.tokenization.vault.dynamodb")
          || !neutral(own)
              && own.matches("pe\\.axiz\\.spring\\.[^.]+\\.(aws|dynamodb|s3|sqs|sns|kms|msk)");
    if (other.equals("pe.axiz.spring.kafka"))
      return Set.of("pe.axiz.spring.audit.kafka", "pe.axiz.spring.messaging.kafka").contains(own);
    if (other.equals("pe.axiz.spring.messaging.kafka"))
      return own.equals("pe.axiz.spring.messaging.msk");
    if (other.equals("pe.axiz.spring.httpclient")) return own.equals("pe.axiz.spring.tokenization");
    if (other.equals("pe.axiz.spring.sensitive")) return own.equals("pe.axiz.spring.httpclient");
    // El soporte JDBC de Spring (conexiones ligadas a la transacción, inicialización del esquema,
    // dialectos) atiende a las tecnologías relacionales y a la integración JDBC de cada capacidad.
    if (other.equals("pe.axiz.spring.jdbc"))
      return Set.of("pe.axiz.spring.jpa", "pe.axiz.spring.r2dbc").contains(own)
          || own.matches("pe\\.axiz\\.spring\\.[^.]+\\.jdbc");
    // El soporte R2DBC comparte las reservas acotadas con las integraciones de esa tecnología.
    if (other.equals("pe.axiz.spring.r2dbc"))
      return own.matches("pe\\.axiz\\.spring\\.[^.]+\\.r2dbc");
    // Mensajería es dueña de los puertos de finalización del inbox que usan sus handlers
    // transaccionales; los almacenes inbox los implementan.
    if (other.equals("pe.axiz.spring.messaging"))
      return own.equals("pe.axiz.spring.inbox") || own.startsWith("pe.axiz.spring.inbox.");
    return false;
  }

  static boolean auditResourceBridge(String sourceClass, String targetClass) {
    // Solo los dos conectores de persistencia ensamblan los contratos de recursos de auditoría.
    // No se autoriza acceso al resto de la implementación ni a otra capacidad.
    return sourceClass.equals("pe.axiz.spring.outbox.jdbc.AxizOutboxJdbcAuditConfiguration")
            && Set.of(
                    "pe.axiz.spring.audit.IndependentAuditResources",
                    "pe.axiz.spring.audit.AxizAuditProperties")
                .contains(targetClass)
        || sourceClass.equals("pe.axiz.spring.outbox.r2dbc.AxizOutboxR2dbcAuditConfiguration")
            && Set.of(
                    "pe.axiz.spring.audit.ReactiveIndependentAuditResources",
                    "pe.axiz.spring.audit.AxizAuditProperties")
                .contains(targetClass);
  }

  private static String fallback(String packageName) {
    if (!packageName.startsWith("pe.axiz.")) return packageName;
    String[] parts = packageName.substring("pe.axiz.".length()).split("\\.");
    if (parts.length < 2) return packageName;
    return "pe.axiz."
        + parts[0]
        + "."
        + parts[1]
        + (parts[0].equals("adapter") && parts.length > 2 ? "." + parts[2] : "");
  }

  private static List<Module> read() {
    try {
      Path root =
          Path.of(
              FrameworkModules.class.getProtectionDomain().getCodeSource().getLocation().toURI());
      while (root != null
          && !Files.isRegularFile(root.resolve("platform/axiz-parent-core/pom.xml")))
        root = root.getParent();
      if (root == null) throw new IllegalStateException("Cannot locate framework module inventory");
      var factory = DocumentBuilderFactory.newInstance();
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
      var modules = new java.util.ArrayList<Module>();
      try (var files = Files.walk(root)) {
        for (Path pom :
            files
                .filter(p -> p.getFileName().toString().equals("pom.xml"))
                .filter(p -> !p.toString().contains("/target/") && !p.toString().contains("/src/"))
                .toList()) {
          var project = factory.newDocumentBuilder().parse(pom.toFile());
          var names = project.getElementsByTagName("axiz.module.name");
          if (names.getLength() != 1) continue;
          var policy = project.getElementsByTagName("axiz.provider.boundaries.skip");
          modules.add(
              new Module(
                  names.item(0).getTextContent().strip(),
                  policy.getLength() == 1
                      && policy.item(0).getTextContent().strip().equals("false")));
        }
      }
      if (modules.stream().map(Module::namespace).distinct().count() != modules.size())
        throw new IllegalStateException("Framework module namespaces must be unique");
      return modules.stream()
          .sorted(Comparator.comparingInt((Module m) -> m.namespace().length()).reversed())
          .toList();
    } catch (Exception failure) {
      throw new IllegalStateException("Cannot read framework module boundaries", failure);
    }
  }
}

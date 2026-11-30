package pe.axiz.quality.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertyResolver;
import pe.axiz.spring.foundation.JvmHardeningVerifier;

/**
 * Controla invocaciones y referencias de método, con cualquier clave y sobrecarga. No inspecciona
 * reflexión ni código de terceros: aplica al bytecode principal importado del framework. Cubre
 * Binder y PropertyResolver; no cubre System.getProperty/getenv ni PropertySource.getProperty. Esas
 * APIs de proceso, SPI y puentes cerrados se revisan en el inventario de configuración.
 */
class ConfigurationAccessTest {
  @Test
  void productionCodeObeysThePolicy() {
    TYPED_CONFIGURATION.check(
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("pe.axiz"));
  }

  // Lista cerrada: cada entrada conserva la fase previa a la creación de beans.
  private static final Map<String, String> EARLY_READERS =
      Map.ofEntries(
          Map.entry(
              "pe.axiz.spring.foundation.JvmHardeningVerifier",
              "Flags efectivos antes de Config Data"),
          Map.entry(
              "pe.axiz.spring.foundation.WorkerHealthEnvironmentPostProcessor",
              "Defaults de readiness antes de beans"),
          Map.entry(
              "pe.axiz.spring.observability.HeapDumpAccessVerifier",
              "Acceso efectivo tras Config Data y comprobación BFPP después de @PropertySource"),
          Map.entry(
              "pe.axiz.spring.config.AxizConfigEnvironmentPostProcessor",
              "Selecciona importaciones antes de Config Data"),
          Map.entry(
              "pe.axiz.spring.config.AxizConfigValidationEnvironmentPostProcessor",
              "Comprueba la selección de entorno tras Config Data"),
          Map.entry(
              "pe.axiz.spring.config.aws.AxizConfigAwsEnvironmentPostProcessor",
              "Selecciona Parameter Store antes de Config Data"),
          Map.entry(
              "pe.axiz.spring.config.aws.AxizConfigAwsValidationEnvironmentPostProcessor",
              "Comprueba los selectores tras Config Data"),
          Map.entry(
              "pe.axiz.spring.config.aws.AxizParameterStoreResolver$Cloud",
              "Resolución de Config Data antes del primer acceso remoto"),
          Map.entry(
              "pe.axiz.spring.aws.AwsCredentialEnvironmentPostProcessor",
              "Rechaza identidades en conflicto después de Config Data"),
          Map.entry(
              "pe.axiz.spring.secrets.file.SecretsConfigTreeEnvironmentPostProcessor",
              "Importación de secretos antes de Config Data"),
          Map.entry(
              "pe.axiz.spring.logging.AxizLoggingEnvironmentPostProcessor",
              "Selección de logging antes de inicializarlo"),
          Map.entry(
              "pe.axiz.spring.jpa.AxizJpaEnvironmentPostProcessor",
              "Defaults y prohibiciones antes de crear Hibernate"),
          Map.entry(
              "pe.axiz.spring.jpa.aws.AxizJpaAwsEnvironmentPostProcessor",
              "Selección de driver e identidad antes de DataSource"),
          Map.entry(
              "pe.axiz.spring.r2dbc.AxizR2dbcEnvironmentPostProcessor",
              "Derivación temprana de configuración Flyway"),
          Map.entry(
              "pe.axiz.spring.r2dbc.aws.AxizR2dbcAwsEnvironmentPostProcessor",
              "Selecciona modo IAM antes del binding de conexiones"),
          Map.entry(
              "pe.axiz.spring.messaging.ConditionalOnListProperty$OnListPropertyCondition",
              "Condición que evalúa una lista antes de registrar beans"),
          Map.entry(
              "pe.axiz.spring.messaging.sqs.AxizNativeMessagingSqsAutoConfiguration$SqsDestination",
              "Condición de selección de proveedor por destinos"),
          Map.entry(
              "pe.axiz.spring.messaging.sns.AxizNativeMessagingSnsAutoConfiguration$SnsDestination",
              "Condición de selección de proveedor por destinos"),
          Map.entry(
              "pe.axiz.spring.metrics.AxizOtlpExemplarsAutoConfiguration$ExemplarsEnabled",
              "Condición previa a beans que conserva el enum de Boot"));

  // Excepciones puntuales: no autorizan el resto de métodos ni amplían los lectores tempranos.
  private static final Map<String, String> NAMED_EXCEPTIONS =
      Map.of(
          "pe.axiz.spring.audit.AxizAuditAutoConfiguration#axizAuditConfigurationValidation",
          "BFPP: decide publicadores antes de crear propiedades o secretos",
          "pe.axiz.spring.config.RequiredPropertiesVerifier#afterPropertiesSet",
          "Claves arbitrarias declaradas por el consumidor; no representables por un record fijo",
          "pe.axiz.spring.config.RequiredPropertiesVerifier#lambda$afterPropertiesSet$0",
          "Predicado de comprobación de las claves arbitrarias del consumidor");

  static final ArchRule TYPED_CONFIGURATION =
      classes()
          .that()
          .resideInAPackage("pe.axiz..")
          .should(
              new ArchCondition<>(
                  "leer configuración mediante contratos tipados salvo lectores tempranos enumerados") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                  for (var access : type.getAccessesFromSelf()) {
                    String target = access.getTargetOwner().getName();
                    String name = access.getName();
                    boolean environment =
                        access.getTargetOwner().isAssignableTo(PropertyResolver.class)
                            && Set.of("getProperty", "getRequiredProperty").contains(name);
                    boolean binder =
                        target.equals(Binder.class.getName())
                            && Set.of("bind", "bindOrCreate").contains(name);
                    if (!(environment || binder)) continue;
                    String source = access.getOriginOwner().getName();
                    if (EARLY_READERS.containsKey(source)) continue;
                    String member = source + "#" + access.getOrigin().getName();
                    if (NAMED_EXCEPTIONS.containsKey(member)) continue;
                    events.add(SimpleConditionEvent.violated(access, access.getDescription()));
                  }
                }
              });

  @Test
  void detectsCallsOverloadsAndMethodReferencesIncludingInheritedResolverApi() {
    var result =
        TYPED_CONFIGURATION.evaluate(new ClassFileImporter().importClasses(Unapproved.class));
    assertTrue(result.hasViolation());
    String violations = result.getFailureReport().toString();
    assertTrue(violations.contains("getProperty"));
    assertTrue(violations.contains("getRequiredProperty"));
    assertTrue(violations.contains("bindOrCreate"));
    assertTrue(violations.contains("reference"), violations);
  }

  @Test
  void acceptsExplicitEarlyReaderAndTypedValueConsumption() {
    assertFalse(
        TYPED_CONFIGURATION
            .evaluate(
                new ClassFileImporter().importClasses(JvmHardeningVerifier.class, Approved.class))
            .hasViolation());
  }

  static class Unapproved {
    String read(Environment env) {
      return env.getRequiredProperty("x");
    }

    Boolean overload(PropertyResolver env) {
      return env.getProperty("x", Boolean.class, false);
    }

    Function<String, String> reference(Environment env) {
      return env::getProperty;
    }

    String bind(Binder binder) {
      return binder.bindOrCreate("x", String.class);
    }
  }

  record Approved(String value) {
    String read() {
      return value();
    }
  }
}

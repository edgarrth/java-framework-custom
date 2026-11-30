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
import java.util.Set;
import org.junit.jupiter.api.Test;
import pe.axiz.spring.architecturefixture.JsonPolicyViolations;
import pe.axiz.spring.foundation.StrictJson;

/**
 * Inventario Jackson 3: constructores de mapper, reader y factory; builders y shared; rebuild/copy;
 * factories reader* y acceso directo al flag de duplicados. Las copias locales tienen dueños
 * exactos. Incluye referencias de método y constructor. No promete detectar reflexión ni factories
 * de terceros.
 */
class JsonPolicyArchitectureTest {
  @Test
  void productionCodeObeysThePolicy() {
    CENTRAL_JSON.check(
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("pe.axiz"));
  }

  private static final String STRICT = "pe.axiz.spring.foundation.StrictJson";
  private static final String CLIENT = "pe.axiz.spring.httpclient.CardDataClientMapper";
  private static final Set<String> COPIES =
      Set.of(
          CLIENT,
          "pe.axiz.spring.messaging.JacksonPayloadCodec",
          "pe.axiz.spring.sensitive.AxizSensitiveAutoConfiguration");

  static final ArchRule CENTRAL_JSON =
      classes()
          .that()
          .resideInAnyPackage("pe.axiz.spring..", "pe.axiz.extension..", "pe.axiz.structure..")
          .should(
              new ArchCondition<>("centralizar la construcción y política de lectura JSON") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                  for (var access : type.getAccessesFromSelf()) {
                    String source = access.getOriginOwner().getName();
                    String target = access.getTargetOwner().getName();
                    String method = access.getName();
                    if (source.equals(STRICT)) continue;
                    boolean mapper =
                        access
                            .getTargetOwner()
                            .isAssignableTo("tools.jackson.databind.ObjectMapper");
                    boolean reader =
                        access
                            .getTargetOwner()
                            .isAssignableTo("tools.jackson.databind.ObjectReader");
                    boolean factory =
                        access
                            .getTargetOwner()
                            .isAssignableTo("tools.jackson.core.TokenStreamFactory");
                    boolean builder =
                        access
                            .getTargetOwner()
                            .isAssignableTo("tools.jackson.databind.cfg.MapperBuilder");
                    boolean buildFactory =
                        access.getTargetOwner().isAssignableTo("tools.jackson.core.TSFBuilder");
                    boolean localCopy = COPIES.contains(source);
                    boolean violation =
                        (mapper || reader || factory || builder || buildFactory)
                                && method.equals("<init>")
                            || (mapper || factory)
                                && (method.startsWith("builder") || method.equals("shared"))
                            || (mapper || factory)
                                && Set.of("rebuild", "copy", "snapshot").contains(method)
                                && !localCopy
                            || mapper && method.startsWith("reader")
                            || reader && (method.startsWith("with") || method.startsWith("forType"))
                            || (builder || buildFactory) && method.equals("build") && !localCopy
                            || target.equals("tools.jackson.core.StreamReadFeature")
                                && method.equals("STRICT_DUPLICATE_DETECTION")
                            || target.equals(STRICT)
                                && method.equals("tolerateDuplicates")
                                && !source.equals(CLIENT);
                    if (violation)
                      events.add(SimpleConditionEvent.violated(access, access.getDescription()));
                  }
                }
              });

  @Test
  void rejectsEveryInventoriedConstructionAndAnUnapprovedRelaxation() {
    var result =
        CENTRAL_JSON.evaluate(
            new ClassFileImporter()
                .importClasses(
                    JsonPolicyViolations.class, JsonPolicyViolations.ReaderConstruction.class));
    assertTrue(result.hasViolation());
    String details = result.getFailureReport().toString();
    for (String operation :
        Set.of(
            "<init>",
            "builder",
            "builderWithJackson2Defaults",
            "shared",
            "rebuild",
            "reader",
            "tolerateDuplicates",
            "STRICT_DUPLICATE_DETECTION"))
      assertTrue(details.contains(operation), operation + " no detectado: " + details);
    assertTrue(details.contains("reference"), details);
    for (String source :
        Set.of(
            "objectMapper",
            "objectMapperFactory",
            "mapperBuilder",
            "directBuilder",
            "directFactory",
            "directFactoryBuilder",
            "copiedFactoryBuilder",
            "erasedFactoryBuilder",
            "factoryCopy",
            "factorySnapshot",
            "typedReader")) {
      assertTrue(details.contains("." + source + "("), source + " no detectado: " + details);
    }
  }

  @Test
  void permitsTheSinglePolicyOwner() {
    assertFalse(
        CENTRAL_JSON
            .evaluate(new ClassFileImporter().importClasses(StrictJson.class))
            .hasViolation());
  }
}

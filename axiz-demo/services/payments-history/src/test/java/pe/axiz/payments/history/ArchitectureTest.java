package pe.axiz.payments.history;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import pe.axiz.core.idempotency.Idempotent;
import pe.axiz.extension.cqrs.IdempotentCommand;
import pe.axiz.quality.archunit.Archetype;
import pe.axiz.quality.archunit.AxizArchitecture;
import pe.axiz.quality.archunit.CardDataScope;
import pe.axiz.quality.archunit.Extension;
import pe.axiz.quality.archunit.Stack;
import pe.axiz.quality.archunit.Structure;
import pe.axiz.quality.archunit.TokenizationScope;
import pe.axiz.spring.test.BlockHoundExtension;

/** Reglas del estilo cqrs más las reglas generales de axiz; incumplir una hace fallar el build. */
@ExtendWith(BlockHoundExtension.class)
class ArchitectureTest {

  @Test
  void followsTheArchitecture() {
    architecture().verify();
  }

  @Test
  void doesNotDeclareIdempotencyWithoutItsProvider() {
    var classes =
        new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("pe.axiz.payments.history");
    noClasses().should().beAnnotatedWith(Idempotent.class).check(classes);
    noMethods().should().beAnnotatedWith(Idempotent.class).check(classes);
    noClasses().should().beAssignableTo(IdempotentCommand.class).check(classes);
  }

  static AxizArchitecture architecture() {
    return AxizArchitecture.of("pe.axiz.payments.history")
        .archetype(Archetype.BUSINESS)
        .stack(Stack.REACTIVE)
        .structure(Structure.HEXAGONAL)
        .extensions(Extension.CQRS)
        .cardData(CardDataScope.NONE)
        .tokenization(TokenizationScope.NONE);
  }
}

package pe.axiz.payments.orders;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import pe.axiz.core.idempotency.Idempotent;
import pe.axiz.extension.cqrs.IdempotentCommand;
import pe.axiz.quality.archunit.Archetype;
import pe.axiz.quality.archunit.AxizArchitecture;
import pe.axiz.quality.archunit.CardDataScope;
import pe.axiz.quality.archunit.Extension;
import pe.axiz.quality.archunit.Stack;
import pe.axiz.quality.archunit.Structure;
import pe.axiz.quality.archunit.TokenizationScope;

/** Reglas del estilo cqrs más las reglas generales de axiz; incumplir una hace fallar el build. */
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
            .importPackages("pe.axiz.payments.orders");
    noClasses().should().beAnnotatedWith(Idempotent.class).check(classes);
    noMethods().should().beAnnotatedWith(Idempotent.class).check(classes);
    noClasses().should().beAssignableTo(IdempotentCommand.class).check(classes);
  }

  static AxizArchitecture architecture() {
    return AxizArchitecture.of("pe.axiz.payments.orders")
        .archetype(Archetype.BUSINESS)
        .stack(Stack.SERVLET)
        .structure(Structure.HEXAGONAL)
        .extensions(Extension.CQRS)
        .cardData(CardDataScope.NONE)
        .tokenization(TokenizationScope.NONE);
  }
}

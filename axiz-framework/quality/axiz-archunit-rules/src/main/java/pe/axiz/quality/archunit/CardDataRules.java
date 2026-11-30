package pe.axiz.quality.archunit;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import pe.axiz.core.sensitive.SensitiveKeys;

/**
 * Campos de tarjeta tipados y sitios de revelado controlados. Los String sin tipo siguen
 * requiriendo detección en tiempo de ejecución.
 */
public final class CardDataRules {
  private static final SensitiveKeys KEYS = SensitiveKeys.defaults();

  private CardDataRules() {}

  public static List<ArchRule> rules(String base, CardDataScope scope) {
    var rules = new ArrayList<ArchRule>();
    if (scope == CardDataScope.NONE)
      rules.add(
          noClasses()
              .that()
              .resideInAPackage(base + "..")
              .should()
              .dependOnClassesThat()
              .resideInAPackage("pe.axiz.core.carddata.."));
    rules.add(
        fields()
            .that()
            .areDeclaredInClassesThat()
            .resideInAPackage(base + "..")
            .should(
                new ArchCondition<>(
                    "use semantic card types and never model unsupported authentication data") {
                  @Override
                  public void check(JavaField field, ConditionEvents events) {
                    if (!CardRepresentations.allowed(
                        field.getType(), KEYS.cardData(field.getName())))
                      events.add(
                          SimpleConditionEvent.violated(
                              field,
                              field.getFullName() + " must use a supported semantic card type"));
                  }
                }));
    rules.add(
        noClasses()
            .that()
            .resideInAPackage(base + "..")
            .and()
            .resideOutsideOfPackages(base + ".adapter.out..", base + ".client..")
            .should()
            .callMethodWhere(
                DescribedPredicate.describe(
                    "card secret reveal",
                    call ->
                        (call.getTargetOwner().getName().equals("pe.axiz.core.carddata.Pan")
                                && call.getName().equals("reveal"))
                            || (Set.of(
                                        "pe.axiz.core.carddata.CardVerificationCode",
                                        "pe.axiz.core.carddata.Pin")
                                    .contains(call.getTargetOwner().getName())
                                && call.getName().equals("use")))));
    rules.add(
        noClasses()
            .that()
            .resideInAPackage(base + "..")
            .and()
            .resideOutsideOfPackages(base + ".adapter.out..", base + ".application..")
            .should()
            .callMethodWhere(
                DescribedPredicate.describe(
                    "token reveal",
                    call ->
                        call.getName().equals("detokenize")
                            && (call.getTargetOwner()
                                    .isAssignableTo("pe.axiz.core.tokenization.Tokenizer")
                                || call.getTargetOwner()
                                    .isAssignableTo("pe.axiz.core.tokenization.AsyncTokenizer")
                                || call.getTargetOwner()
                                    .getName()
                                    .equals("pe.axiz.spring.tokenization.ReactiveTokenizer")))));
    rules.add(
        classes().that().resideInAPackage(base + "..").should(new StoredDataPolicy(base, scope)));
    return List.copyOf(rules);
  }
}

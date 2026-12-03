package pe.axiz.extension.cqrs.spring;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.aot.generate.ClassNameGenerator;
import org.springframework.aot.generate.DefaultGenerationContext;
import org.springframework.aot.generate.InMemoryGeneratedFiles;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import org.springframework.context.aot.ApplicationContextAotGenerator;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.javapoet.ClassName;
import pe.axiz.extension.cqrs.CommandHandler;
import pe.axiz.extension.cqrs.IdempotentCommand;
import pe.axiz.extension.cqrs.Query;
import pe.axiz.extension.cqrs.ReactiveQueryHandler;
import reactor.core.publisher.Mono;

class CqrsRequestAotProcessorTest {
  record Receipt(String number) {}

  record Pay(String idempotencyKey) implements IdempotentCommand<List<Receipt>> {}

  record Find(String id) implements Query<String> {}

  static class PayHandler implements CommandHandler<Pay, List<Receipt>> {
    @Override
    public List<Receipt> handle(Pay command) {
      return List.of();
    }
  }

  static class FindHandler implements ReactiveQueryHandler<Find, String> {
    @Override
    public Mono<String> handle(Find query) {
      return Mono.just(query.id());
    }
  }

  @Test
  void registersRequestAccessorsAndTheTypeOfAnIdempotentResult() {
    var generation =
        new DefaultGenerationContext(
            new ClassNameGenerator(ClassName.get(getClass())), new InMemoryGeneratedFiles());
    try (var context = new GenericApplicationContext()) {
      context.registerBean(PayHandler.class);
      context.registerBean(FindHandler.class);
      new ApplicationContextAotGenerator().processAheadOfTime(context, generation);
    }
    var hints = generation.getRuntimeHints();
    var reflection = RuntimeHintsPredicates.reflection();
    assertTrue(reflection.onMethodInvocation(Pay.class, "idempotencyKey").test(hints));
    assertTrue(reflection.onMethodInvocation(Find.class, "id").test(hints));
    assertTrue(reflection.onMethodInvocation(Receipt.class, "number").test(hints));
  }
}

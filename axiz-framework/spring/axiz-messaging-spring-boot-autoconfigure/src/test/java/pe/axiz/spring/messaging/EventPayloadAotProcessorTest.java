package pe.axiz.spring.messaging;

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
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.messaging.HandlesEvent;
import pe.axiz.core.messaging.TypedEventHandler;

class EventPayloadAotProcessorTest {

  record Payment(String id) {}

  @HandlesEvent("pe.axiz.test.batch.v1")
  static class Payments extends TypedEventHandler<List<Payment>> {
    @Override
    protected void on(List<Payment> payload, EventEnvelope envelope) {}
  }

  @Test
  void applicationAotRegistersTheRecordInsideACollection() throws Exception {
    var generation =
        new DefaultGenerationContext(
            new ClassNameGenerator(ClassName.get(getClass())), new InMemoryGeneratedFiles());
    try (var context = new GenericApplicationContext()) {
      context.registerBean(Payments.class);
      new ApplicationContextAotGenerator().processAheadOfTime(context, generation);
    }

    var hints = generation.getRuntimeHints();
    var reflection = RuntimeHintsPredicates.reflection();
    assertTrue(
        reflection
            .onConstructorInvocation(Payment.class.getDeclaredConstructor(String.class))
            .test(hints));
    assertTrue(reflection.onMethodInvocation(Payment.class, "id").test(hints));
  }
}

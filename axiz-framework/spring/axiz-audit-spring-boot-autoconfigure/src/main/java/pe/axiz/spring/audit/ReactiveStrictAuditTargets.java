package pe.axiz.spring.audit;

import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import pe.axiz.core.audit.AuditEvent;
import reactor.core.publisher.Mono;

/**
 * Confirmación nativa independiente; la transacción se crea aquí y nunca se toma prestada mediante
 * una etapa.
 */
final class ReactiveStrictAuditTargets {
  private ReactiveStrictAuditTargets() {}

  static Function<AuditEvent, CompletionStage<Void>> durable(
      BeanFactory beans, AxizAuditProperties properties, AuditIntegritySupport integrity) {
    var independent = beans.getBean(ReactiveIndependentAuditResources.class);
    var writer = independent.writer();
    var state = independent.state();
    var transactions = independent.transactions();
    var definition =
        new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    definition.setTimeout(
        (int) ((properties.strict().timeout().toNanos() + 999_999_999L) / 1_000_000_000L));
    var transaction = TransactionalOperator.create(transactions, definition);
    var calculator = integrity.calculator();
    String chain = integrity.chain("strict-durable");
    return event ->
        transaction
            .transactional(
                Mono.defer(
                    () ->
                        state
                            .advance(chain, head -> calculator.next(event, head, null))
                            .map(event::withIntegrity)
                            .flatMap(
                                signed ->
                                    writer.write(
                                        properties.durable().destination(),
                                        TransactionalAuditPublisher.envelope(signed),
                                        "audit"))))
            .timeout(properties.strict().timeout())
            .toFuture();
  }
}

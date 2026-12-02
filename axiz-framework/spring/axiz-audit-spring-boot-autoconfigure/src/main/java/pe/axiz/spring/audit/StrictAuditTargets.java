package pe.axiz.spring.audit;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import pe.axiz.core.audit.AuditEvent;

/**
 * Los destinos bloqueantes los invoca exclusivamente el worker acotado de confirmación estricta.
 */
final class StrictAuditTargets {
  private StrictAuditTargets() {}

  static Function<AuditEvent, CompletionStage<Void>> durable(
      BeanFactory beans, AxizAuditProperties properties, AuditIntegritySupport integrity) {
    var independent = beans.getBean(IndependentAuditResources.class);
    var writer = independent.writer();
    var state = independent.state();
    var sealer = integrity.sealer("strict-durable", state);
    var transaction = new TransactionTemplate(independent.transactions());
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    transaction.setTimeout(
        (int) ((properties.strict().timeout().toNanos() + 999_999_999L) / 1_000_000_000L));
    return event -> {
      transaction.executeWithoutResult(
          status ->
              writer.write(
                  properties.durable().destination(),
                  TransactionalAuditPublisher.envelope(sealer.seal(event)),
                  "audit"));
      return CompletableFuture.completedFuture(null);
    };
  }
}

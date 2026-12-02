package pe.axiz.spring.audit;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Objects;
import org.springframework.transaction.ReactiveTransactionManager;
import pe.axiz.kit.reactor.audit.ReactiveAuditChainState;
import pe.axiz.kit.reactor.outbox.ReactiveOutboxWriter;

/** Recursos coherentes de las rutas independientes; no sustituyen el outbox de negocio. */
public record ReactiveIndependentAuditResources(
    ReactiveOutboxWriter writer,
    ReactiveAuditChainState state,
    ReactiveTransactionManager transactions,
    AutoCloseable owner)
    implements AutoCloseable {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "La cadena y el gestor comparten la identidad del recurso para conservar la atomicidad.")
  public ReactiveIndependentAuditResources {
    Objects.requireNonNull(writer);
    Objects.requireNonNull(state);
    Objects.requireNonNull(transactions);
    Objects.requireNonNull(owner);
    if (state.transactionResource() == null
        || state.transactionResource() != writer.transactionResource())
      throw new IllegalArgumentException(
          "Independent audit head and outbox must share their resource");
  }

  @Override
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP",
      justification =
          "El bundle expone el mismo writer vinculado a la transacción; es un recurso compartido.")
  public ReactiveOutboxWriter writer() {
    return writer;
  }

  @Override
  public void close() throws Exception {
    owner.close();
  }
}

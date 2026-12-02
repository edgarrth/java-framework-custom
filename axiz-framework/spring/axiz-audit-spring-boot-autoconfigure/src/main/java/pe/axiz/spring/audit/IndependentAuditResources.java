package pe.axiz.spring.audit;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Objects;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.ResourceTransactionManager;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.core.outbox.OutboxWriter;

/** Recursos coherentes de las rutas independientes; no sustituyen el outbox de negocio. */
public record IndependentAuditResources(
    OutboxWriter writer,
    AuditChainState state,
    PlatformTransactionManager transactions,
    AutoCloseable owner)
    implements AutoCloseable {
  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "La cadena y el gestor comparten la identidad del recurso para conservar la atomicidad.")
  public IndependentAuditResources {
    Objects.requireNonNull(writer);
    Objects.requireNonNull(state);
    Objects.requireNonNull(transactions);
    Objects.requireNonNull(owner);
    if (!(transactions instanceof ResourceTransactionManager manager)
        || manager.getResourceFactory() != writer.transactionResource())
      throw new IllegalArgumentException(
          "Independent audit transaction manager must own the writer resource");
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
  public OutboxWriter writer() {
    return writer;
  }

  @Override
  public void close() throws Exception {
    owner.close();
  }
}

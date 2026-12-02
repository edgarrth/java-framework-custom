package pe.axiz.spring.messaging;

import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.ResourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.axiz.core.messaging.EventHandler;

/**
 * Envuelve cada bean {@link EventHandler} bloqueante en una transacción cuando existe un gestor de
 * transacciones; los handlers reactivos los envuelve {@link ReactiveEventHandlerPostProcessor}.
 */
public final class TransactionalEventHandlerPostProcessor implements BeanPostProcessor {

  private final ObjectProvider<PlatformTransactionManager> transactions;
  private final @Nullable ObjectProvider<InboxCompletion> completions;
  private final Supplier<String> mode;

  public TransactionalEventHandlerPostProcessor(
      ObjectProvider<PlatformTransactionManager> transactions) {
    this(transactions, null, "false");
  }

  public TransactionalEventHandlerPostProcessor(
      ObjectProvider<PlatformTransactionManager> transactions,
      @Nullable ObjectProvider<InboxCompletion> completions,
      String mode) {
    this(transactions, completions, () -> mode);
    if (!Set.of("auto", "true", "false").contains(mode))
      throw new IllegalArgumentException("invalid axiz.inbox.transactional mode");
  }

  /** Resuelve la configuración tipada después de registrar los post-processors de binding. */
  public TransactionalEventHandlerPostProcessor(
      ObjectProvider<PlatformTransactionManager> transactions,
      @Nullable ObjectProvider<InboxCompletion> completions,
      Supplier<String> mode) {
    this.transactions = transactions;
    this.completions = completions;
    this.mode = mode;
  }

  @Override
  @SuppressWarnings({"unchecked", "rawtypes"})
  public Object postProcessAfterInitialization(Object bean, String beanName) {
    if (bean instanceof EventHandler handler
        && !(bean instanceof TransactionalEventHandler)
        && !(bean instanceof ReactiveTypedEventHandler)
        && !(bean instanceof ReactiveTransactionalEventHandler)) {
      String mode = this.mode.get();
      PlatformTransactionManager tx = transactions.getIfAvailable();
      var completion = completions == null ? null : completions.getIfAvailable();
      boolean atomic =
          !mode.equals("false")
              && completion != null
              && tx instanceof ResourceTransactionManager resource
              && resource.getResourceFactory() == completion.transactionResource();
      if (mode.equals("true") && !atomic)
        throw new IllegalStateException(
            "axiz.inbox.transactional=true requires the same JDBC inbox and handler transaction"
                + " resource");
      if (tx != null) {
        return new TransactionalEventHandler<>(
            handler, new TransactionTemplate(tx), atomic ? completion : null);
      }
    }
    return bean;
  }
}

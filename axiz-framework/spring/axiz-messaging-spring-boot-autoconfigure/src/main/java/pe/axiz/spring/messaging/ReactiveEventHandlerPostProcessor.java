package pe.axiz.spring.messaging;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.r2dbc.connection.R2dbcTransactionManager;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.reactive.TransactionalOperator;
import pe.axiz.spring.foundation.ReactiveDispatchBoundary;
import pe.axiz.spring.inbox.properties.AxizInboxProperties;
import pe.axiz.spring.messaging.properties.AxizMessagingProperties;

/**
 * Envuelve cada bean {@link ReactiveTypedEventHandler} en {@link
 * ReactiveTransactionalEventHandler}: una transacción reactiva cuando existe un gestor de
 * transacciones reactivo (R2DBC), y el contexto de la solicitud y el timeout del handler en todos
 * los casos.
 */
public final class ReactiveEventHandlerPostProcessor implements BeanPostProcessor {

  private final ObjectProvider<ReactiveTransactionManager> transactions;
  private final Supplier<Settings> settings;
  private final @Nullable ObjectProvider<ReactiveInboxCompletion> completions;
  private final @Nullable ObjectProvider<ReactiveDispatchBoundary> boundaries;

  public ReactiveEventHandlerPostProcessor(
      ObjectProvider<ReactiveTransactionManager> transactions,
      boolean transactional,
      Duration timeout) {
    this(transactions, transactional, timeout, null, "false");
  }

  public ReactiveEventHandlerPostProcessor(
      ObjectProvider<ReactiveTransactionManager> transactions,
      boolean transactional,
      Duration timeout,
      @Nullable ObjectProvider<ReactiveInboxCompletion> completions,
      String mode) {
    this(transactions, transactional, timeout, completions, mode, null);
  }

  public ReactiveEventHandlerPostProcessor(
      ObjectProvider<ReactiveTransactionManager> transactions,
      boolean transactional,
      Duration timeout,
      @Nullable ObjectProvider<ReactiveInboxCompletion> completions,
      String mode,
      @Nullable ObjectProvider<ReactiveDispatchBoundary> boundaries) {
    this.boundaries = boundaries;
    this.completions = completions;
    if (!Set.of("auto", "true", "false").contains(mode))
      throw new IllegalArgumentException("invalid axiz.inbox.transactional mode");
    this.transactions = transactions;
    this.settings = () -> new Settings(transactional, timeout, mode);
  }

  /**
   * Binding diferido: ningún bean de propiedades se crea durante el registro del post-processor.
   */
  public ReactiveEventHandlerPostProcessor(
      ObjectProvider<ReactiveTransactionManager> transactions,
      ObjectProvider<AxizMessagingProperties> messaging,
      ObjectProvider<AxizInboxProperties> inbox,
      @Nullable ObjectProvider<ReactiveInboxCompletion> completions,
      @Nullable ObjectProvider<ReactiveDispatchBoundary> boundaries) {
    this.transactions = transactions;
    this.completions = completions;
    this.boundaries = boundaries;
    this.settings =
        () -> {
          var consumer = messaging.getObject().consumer();
          return new Settings(
              consumer.transactional(),
              consumer.handlerTimeout(),
              inbox.getObject().transactional());
        };
  }

  private record Settings(boolean transactional, Duration timeout, String mode) {}

  @Override
  @SuppressWarnings({"unchecked", "rawtypes"})
  public Object postProcessAfterInitialization(Object bean, String beanName) {
    if (bean instanceof ReactiveTypedEventHandler handler) {
      Settings selected = settings.get();
      boolean transactional = selected.transactional();
      Duration timeout = selected.timeout();
      String mode = selected.mode();
      ReactiveTransactionManager tx = transactional ? transactions.getIfAvailable() : null;
      var completion = completions == null ? null : completions.getIfAvailable();
      boolean atomic =
          !mode.equals("false")
              && completion != null
              && tx instanceof R2dbcTransactionManager resource
              && resource.getConnectionFactory() == completion.transactionResource();
      if (mode.equals("true") && !atomic)
        throw new IllegalStateException(
            "axiz.inbox.transactional=true requires the same R2DBC inbox and handler transaction"
                + " resource");
      return new ReactiveTransactionalEventHandler<>(
          handler,
          tx == null ? null : TransactionalOperator.create(tx),
          timeout,
          atomic ? completion : null,
          boundaries == null ? List.of() : boundaries.orderedStream().toList());
    }
    return bean;
  }
}

package pe.axiz.spring.audit;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.transaction.PlatformTransactionManager;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.core.audit.AuditPublisher;
import pe.axiz.core.outbox.OutboxWriter;

/**
 * Cablea {@link TransactionalAuditPublisher}; solo se carga cuando la auditoría durable está
 * habilitada.
 */
final class DurableAudit {

  private DurableAudit() {}

  static AuditPublisher wrap(
      BeanFactory beans,
      AxizAuditProperties.Durable durable,
      AuditPublisher fallback,
      AuditIntegritySupport integrity) {
    OutboxWriter writer;
    try {
      writer = beans.getBean(OutboxWriter.class);
    } catch (NoSuchBeanDefinitionException e) {
      throw new IllegalStateException(
          "axiz.audit.mode=DURABLE needs the outbox capability (axiz add outbox)", e);
    }
    var builder =
        TransactionalAuditPublisher.builder()
            .outbox(writer)
            .destination(durable.destination())
            .fallback(fallback)
            .outside(durable.outsideTransaction())
            .transactions(beans.getBean(PlatformTransactionManager.class))
            .timeout(durable.failureTimeout())
            .concurrency(durable.failureConcurrency())
            .durable(integrity.sealer("durable", beans.getBean(AuditChainState.class)))
            .degradation(integrity.memory("degradation"));
    var independent = beans.getBean(IndependentAuditResources.class);
    builder.failures(independent, integrity.sealer("durable-failure", independent.state()));
    return builder.build();
  }
}

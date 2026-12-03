package pe.axiz.payments.process.config;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pe.axiz.core.saga.ContextCodec;
import pe.axiz.core.saga.SagaDefinition;
import pe.axiz.core.saga.SagaRecovery;
import pe.axiz.payments.process.application.port.out.Accounts;
import pe.axiz.payments.process.application.port.out.PaymentOrders;
import pe.axiz.payments.process.application.port.out.Transfers;
import pe.axiz.payments.process.application.saga.PaymentContext;
import pe.axiz.payments.process.application.saga.PaymentSaga;
import pe.axiz.spring.saga.JacksonContextCodec;
import tools.jackson.databind.json.JsonMapper;

/** Conecta la saga de pago con sus adaptadores y la hace reanudable. */
@Configuration(proxyBeanMethods = false)
class PaymentSagaConfiguration {

  @Bean
  @RegisterReflectionForBinding(PaymentContext.class)
  ContextCodec<PaymentContext> paymentContextCodec(JsonMapper mapper) {
    return new JacksonContextCodec<>(mapper, PaymentContext.class);
  }

  /** La definición de la saga, registrada para recuperar procesos interrumpidos. */
  @Bean
  SagaDefinition<PaymentContext> paymentSaga(
      PaymentOrders orders,
      Accounts accounts,
      Transfers transfers,
      SagaRecovery recovery,
      ContextCodec<PaymentContext> paymentContextCodec) {
    SagaDefinition<PaymentContext> saga = PaymentSaga.definition(orders, accounts, transfers);
    recovery.register(saga, paymentContextCodec);
    return saga;
  }
}

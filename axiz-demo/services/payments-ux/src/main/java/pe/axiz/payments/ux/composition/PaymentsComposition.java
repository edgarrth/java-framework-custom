package pe.axiz.payments.ux.composition;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.axiz.core.errors.BusinessException;
import pe.axiz.core.errors.NotFoundException;
import pe.axiz.core.featureflags.FeatureFlags;
import pe.axiz.core.money.Money;
import pe.axiz.core.money.MoneyErrors;
import pe.axiz.payments.ux.client.beneficiaries.model.Beneficiary;
import pe.axiz.payments.ux.client.paymentorders.PaymentOrdersClient;
import pe.axiz.payments.ux.client.paymentorders.model.PaymentOrder;
import pe.axiz.payments.ux.client.paymentorders.model.PaymentOrderRequest;
import pe.axiz.payments.ux.composition.generated.model.PaymentRequest;
import pe.axiz.payments.ux.composition.generated.model.PaymentView;
import pe.axiz.structure.bff.spring.ReactiveComposer;
import reactor.core.publisher.Mono;

/**
 * Operaciones de pago de los canales. Pagar lee el beneficiario fresco (debe seguir existiendo y
 * coincidir con la moneda), verifica el flag de la moneda y registra la orden en payment-orders con
 * el Idempotency-Key del invocador, de modo que una solicitud reintentada del canal nunca crea dos
 * órdenes. Leer un pago compone la orden (obligatoria) con el alias del beneficiario (opcional: la
 * pantalla sigue funcionando si beneficiaries está lento o caído).
 */
@Component
public class PaymentsComposition {

  /** Flag que habilita los pagos en dólares estadounidenses (PEN siempre está habilitado). */
  static final String USD_FLAG = "payments-usd";

  private final PaymentOrdersClient business;
  private final BeneficiaryDirectory directory;
  private final FeatureFlags flags;
  private final Duration timeout;

  public PaymentsComposition(
      PaymentOrdersClient business,
      BeneficiaryDirectory directory,
      FeatureFlags flags,
      @Value("${axiz.bff.timeout:3s}") Duration timeout) {
    this.business = business;
    this.directory = directory;
    this.flags = flags;
    this.timeout = timeout;
  }

  /** Paga a un beneficiario frecuente del cliente autenticado. */
  public Mono<PaymentView> createPayment(String idempotencyKey, PaymentRequest body) {
    return Customer.current()
        .flatMap(
            customer -> {
              BigDecimal amount = body.getAmount();
              if (amount == null) {
                return Mono.error(
                    new BusinessException(MoneyErrors.INVALID_AMOUNT, "amount required"));
              }
              Money checked;
              try {
                checked = Money.of(amount, Objects.requireNonNull(body.getCurrency(), "currency"));
              } catch (BusinessException e) {
                return Mono.error(e);
              }
              if (!currencyEnabled(customer, body.getCurrency())) {
                return Mono.error(
                    new BusinessException(
                        ChannelErrors.CURRENCY_NOT_AVAILABLE,
                        "currency flag off",
                        Map.of("currency", body.getCurrency())));
              }
              return directory
                  .get(customer.id(), body.getBeneficiaryId())
                  .flatMap(b -> register(customer, idempotencyKey, body, b, checked));
            });
  }

  /** Un pago del cliente autenticado con el alias de su beneficiario (cuando está disponible). */
  public Mono<PaymentView> getPayment(String paymentId) {
    return Customer.current()
        .flatMap(
            customer ->
                business
                    .getPaymentOrder(paymentId)
                    .onErrorMap(e -> DownstreamErrors.translate(e, "payment", paymentId))
                    // el pago de otro cliente se informa como no encontrado, nunca como prohibido
                    .filter(order -> customer.id().equals(order.customerId()))
                    .switchIfEmpty(Mono.error(() -> new NotFoundException("payment", paymentId)))
                    .flatMap(order -> withAlias(customer, order)));
  }

  private Mono<PaymentView> register(
      Customer customer,
      String idempotencyKey,
      PaymentRequest body,
      Beneficiary beneficiary,
      Money amount) {
    if (!amount.currencyCode().equals(beneficiary.currency())) {
      return Mono.error(
          new BusinessException(
              ChannelErrors.CURRENCY_MISMATCH,
              "currency mismatch",
              Map.of(
                  "currency",
                  body.getCurrency(),
                  "expected",
                  Objects.requireNonNullElse(beneficiary.currency(), "?"))));
    }
    PaymentOrderRequest request =
        new PaymentOrderRequest(
            customer.id(),
            body.getDebtorAccount(),
            Objects.requireNonNull(beneficiary.cci(), "beneficiary cci"),
            amount.amount(),
            amount.currencyCode(),
            body.getDescription());
    return business
        .createPaymentOrder(idempotencyKey, request)
        .onErrorMap(e -> DownstreamErrors.translate(e, "payment", idempotencyKey))
        .map(order -> ChannelViews.payment(order, beneficiary.alias()));
  }

  private Mono<PaymentView> withAlias(Customer customer, PaymentOrder order) {
    return ReactiveComposer.within(timeout)
        .required("order", Mono.just(order))
        .optional("alias", aliasOf(customer, order), () -> null)
        .run()
        .map(
            c ->
                ChannelViews.payment(
                    Objects.requireNonNull(c.get("order", PaymentOrder.class)),
                    c.get("alias", String.class)));
  }

  /**
   * El alias del beneficiario al que pagó la orden: las órdenes solo llevan la cuenta enmascarada,
   * por lo que la coincidencia se hace por moneda y últimos 4 dígitos, y solo cuando no es ambigua.
   */
  private Mono<String> aliasOf(Customer customer, PaymentOrder order) {
    String creditorCci = order.creditorCci();
    if (creditorCci == null) {
      return Mono.empty();
    }
    String last = ChannelViews.lastFour(creditorCci);
    return directory
        .page(customer.id(), null, 100)
        .flatMap(
            page -> {
              List<Beneficiary> matches =
                  Objects.requireNonNullElse(page.items(), List.<Beneficiary>of()).stream()
                      .filter(
                          b -> {
                            String cci = b.cci();
                            return cci != null
                                && ChannelViews.lastFour(cci).equals(last)
                                && Objects.equals(b.currency(), order.currency());
                          })
                      .toList();
              return matches.size() == 1
                  ? Mono.justOrEmpty(matches.getFirst().alias())
                  : Mono.<String>empty();
            });
  }

  private boolean currencyEnabled(Customer customer, String currency) {
    return "PEN".equals(currency)
        || ("USD".equals(currency.toUpperCase(Locale.ROOT))
            && flags.isEnabled(USD_FLAG, customer.flags()));
  }
}

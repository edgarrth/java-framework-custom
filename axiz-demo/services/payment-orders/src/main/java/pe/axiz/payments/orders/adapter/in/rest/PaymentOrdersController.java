package pe.axiz.payments.orders.adapter.in.rest;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.axiz.core.api.PageRequest;
import pe.axiz.extension.cqrs.CommandBus;
import pe.axiz.extension.cqrs.QueryBus;
import pe.axiz.payments.orders.adapter.in.rest.generated.model.PaymentOrder;
import pe.axiz.payments.orders.adapter.in.rest.generated.model.PaymentOrderPage;
import pe.axiz.payments.orders.adapter.in.rest.generated.model.PaymentOrderRequest;
import pe.axiz.payments.orders.adapter.in.rest.generated.model.StatusChange;
import pe.axiz.payments.orders.application.command.ChangePaymentOrderStatusCommand;
import pe.axiz.payments.orders.application.command.CreatePaymentOrderCommand;
import pe.axiz.payments.orders.application.query.GetPaymentOrderQuery;
import pe.axiz.payments.orders.application.query.ListPaymentOrdersQuery;
import pe.axiz.payments.orders.domain.PaymentStatus;
import pe.axiz.spring.web.Paging;

/**
 * Adaptador REST de las operaciones {@code payment-orders} (src/main/openapi/openapi.yaml): entran
 * modelos de la API, se envían comandos y consultas a los buses y el dominio sale mediante {@link
 * PaymentOrderApiMapper}.
 */
@RestController
public class PaymentOrdersController {

  private final CommandBus commandBus;
  private final QueryBus queryBus;

  public PaymentOrdersController(CommandBus commandBus, QueryBus queryBus) {
    this.commandBus = commandBus;
    this.queryBus = queryBus;
  }

  /** Registra una orden de pago (POST /v1/payment-orders). */
  @PreAuthorize("hasAuthority('SCOPE_payments:channel')")
  @PostMapping("/v1/payment-orders")
  public ResponseEntity<PaymentOrder> createPaymentOrder(
      @RequestHeader(name = "Idempotency-Key") @NotBlank @Size(max = 64) String idempotencyKey,
      @Valid @RequestBody PaymentOrderRequest body) {
    var order =
        commandBus.send(
            new CreatePaymentOrderCommand(
                body.getCustomerId(),
                body.getDebtorAccount(),
                body.getCreditorCci(),
                body.getAmount(),
                body.getCurrency(),
                body.getDescription(),
                idempotencyKey));
    return ResponseEntity.created(URI.create("/v1/payment-orders/" + order.id()))
        .body(PaymentOrderApiMapper.toApi(order));
  }

  /** Órdenes de pago de un cliente (GET /v1/payment-orders). */
  @PreAuthorize(
      "hasAnyAuthority('SCOPE_payments:channel', 'SCOPE_payments:read', 'SCOPE_payments:process')")
  @GetMapping("/v1/payment-orders")
  public ResponseEntity<PaymentOrderPage> listPaymentOrders(
      @RequestParam(name = "customerId", required = true) String customerId,
      @Paging PageRequest page) {
    return ResponseEntity.ok(
        PaymentOrderApiMapper.toApi(queryBus.ask(new ListPaymentOrdersQuery(customerId, page))));
  }

  /** Obtiene una orden de pago (GET /v1/payment-orders/{orderId}). */
  @PreAuthorize(
      "hasAnyAuthority('SCOPE_payments:channel', 'SCOPE_payments:read', 'SCOPE_payments:process')")
  @GetMapping("/v1/payment-orders/{orderId}")
  public ResponseEntity<PaymentOrder> getPaymentOrder(
      @PathVariable("orderId") @Pattern(regexp = "[A-Za-z0-9_-]+") @Size(min = 1, max = 64) String orderId) {
    return ResponseEntity.ok(
        PaymentOrderApiMapper.toApi(queryBus.ask(new GetPaymentOrderQuery(orderId))));
  }

  /** Mueve la orden a su siguiente estado (POST /v1/payment-orders/{orderId}/status). */
  @PreAuthorize("hasAuthority('SCOPE_payments:process')")
  @PostMapping("/v1/payment-orders/{orderId}/status")
  public ResponseEntity<PaymentOrder> changePaymentOrderStatus(
      @PathVariable("orderId") @Pattern(regexp = "[A-Za-z0-9_-]+") @Size(min = 1, max = 64) String orderId,
      @Valid @RequestBody StatusChange body) {
    var order =
        commandBus.send(
            new ChangePaymentOrderStatusCommand(
                orderId, PaymentStatus.valueOf(body.getStatus().getValue()), body.getReason()));
    return ResponseEntity.ok(PaymentOrderApiMapper.toApi(order));
  }
}

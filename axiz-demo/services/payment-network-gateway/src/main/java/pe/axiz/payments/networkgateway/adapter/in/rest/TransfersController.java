package pe.axiz.payments.networkgateway.adapter.in.rest;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import pe.axiz.core.idempotency.Idempotent;
import pe.axiz.payments.networkgateway.adapter.in.rest.generated.model.Transfer;
import pe.axiz.payments.networkgateway.adapter.in.rest.generated.model.TransferRequest;
import pe.axiz.payments.networkgateway.application.usecase.SendTransferUseCase;

/**
 * Adaptador REST de las operaciones {@code transfers} del contrato (src/main/openapi). Solo el
 * proceso de pagos envía transferencias ({@code payments:process}).
 */
@RestController
@PreAuthorize("hasAuthority('SCOPE_payments:process')")
public class TransfersController {

  private final SendTransferUseCase sendTransferUseCase;

  public TransfersController(SendTransferUseCase sendTransferUseCase) {
    this.sendTransferUseCase = sendTransferUseCase;
  }

  /** Envía una transferencia interbancaria a la red de pagos (POST /v1/transfers). */
  @Idempotent
  @PostMapping("/v1/transfers")
  public ResponseEntity<Transfer> sendTransfer(
      @RequestHeader("Idempotency-Key") String idempotencyKey,
      @Valid @RequestBody TransferRequest body) {
    var transfer =
        sendTransferUseCase.execute(
            new SendTransferUseCase.Input(RestMapper.order(body), idempotencyKey));
    return ResponseEntity.status(201).body(RestMapper.toApi(transfer));
  }
}

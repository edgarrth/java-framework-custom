package pe.axiz.payments.orders.adapter.out.persistence;

import jakarta.persistence.Converter;
import org.springframework.beans.factory.annotation.Autowired;
import pe.axiz.core.crypto.FieldEncryptor;
import pe.axiz.kit.jpa.EncryptedConverter;

/** Vincula el texto cifrado de la cuenta con su columna de pago específica. */
@Converter
public final class CreditorAccountConverter extends EncryptedConverter {
  public CreditorAccountConverter() {}

  @Autowired
  public CreditorAccountConverter(FieldEncryptor encryptor) {
    super(encryptor);
  }

  @Override
  protected String context() {
    return "payment_order.creditor_cci";
  }
}

package pe.axiz.payments.beneficiaries.controller;

import pe.axiz.core.api.Page;
import pe.axiz.payments.beneficiaries.model.Beneficiary;
import pe.axiz.payments.beneficiaries.model.NewBeneficiary;
import pe.axiz.payments.beneficiaries.model.generated.api.BeneficiaryPage;
import pe.axiz.payments.beneficiaries.model.generated.api.BeneficiaryRequest;

/** Convierte entre los modelos del contrato y el modelo del servicio. */
final class BeneficiaryApiMapper {

  private BeneficiaryApiMapper() {}

  static NewBeneficiary toNew(BeneficiaryRequest body) {
    return new NewBeneficiary(
        body.getAlias(), body.getHolderName(), body.getCci(), body.getCurrency());
  }

  static pe.axiz.payments.beneficiaries.model.generated.api.Beneficiary toApi(Beneficiary b) {
    return new pe.axiz.payments.beneficiaries.model.generated.api.Beneficiary()
        .id(b.getBeneficiaryId())
        .customerId(b.getCustomerId())
        .alias(b.getAlias())
        .holderName(b.getHolderName())
        .cci(b.getCci())
        .currency(b.getCurrency());
  }

  static BeneficiaryPage toApi(Page<Beneficiary> page) {
    return new BeneficiaryPage()
        .items(page.content().stream().map(BeneficiaryApiMapper::toApi).toList())
        .nextCursor(page.nextCursor());
  }
}

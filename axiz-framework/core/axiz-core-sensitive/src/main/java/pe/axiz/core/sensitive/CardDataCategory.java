package pe.axiz.core.sensitive;

import java.util.Set;

/** Taxonomía común al enmascarado y a las reglas de representación y retención. */
public enum CardDataCategory {
  NONE(Set.of()),
  PAN(
      Set.of(
          "pan",
          "cardnumber",
          "primaryaccountnumber",
          "numerotarjeta",
          "numerodetarjeta",
          "nrotarjeta")),
  VERIFICATION_CODE(
      Set.of(
          "cvv",
          "cvv2",
          "cvc",
          "cvc2",
          "cid",
          "securitycode",
          "cardverificationvalue",
          "csc",
          "cvn",
          "cav2",
          "icvv",
          "codigoseguridad",
          "codigodeseguridad")),
  PIN(Set.of("pin")),
  UNSUPPORTED(Set.of("pinblock", "pvv", "track1", "track2", "track3", "trackdata"));

  // Set.of conserva una copia inmutable; el enum nunca retiene el arreglo varargs.
  @SuppressWarnings("ImmutableEnumChecker")
  private final Set<String> aliases;

  CardDataCategory(Set<String> aliases) {
    this.aliases = Set.copyOf(aliases);
  }

  public Set<String> aliases() {
    return Set.copyOf(aliases);
  }

  public boolean authenticationData() {
    return this == VERIFICATION_CODE || this == PIN || this == UNSUPPORTED;
  }
}

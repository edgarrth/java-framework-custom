package pe.axiz.spring.foundation;

/** Variante fijada exclusivamente por el builder nativo; nunca por configuración del proceso. */
public final class HardeningVariant {
  private static final boolean NATIVE_IMAGE = initialValue();

  private HardeningVariant() {}

  private static boolean initialValue() {
    return false;
  }

  /** En JVM y preparación AOT siempre devuelve false. */
  public static boolean isNativeImage() {
    return NATIVE_IMAGE;
  }
}

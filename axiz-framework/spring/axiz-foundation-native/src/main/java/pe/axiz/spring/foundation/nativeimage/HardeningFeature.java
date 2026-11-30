package pe.axiz.spring.foundation.nativeimage;

import org.graalvm.nativeimage.hosted.Feature;

/** Fija la variante exclusivamente durante la compilación del binario nativo. */
public final class HardeningFeature implements Feature {
  @Override
  public void beforeAnalysis(BeforeAnalysisAccess access) {
    Class<?> variant = access.findClassByName("pe.axiz.spring.foundation.HardeningVariant");
    if (variant == null)
      throw new IllegalStateException("La imagen nativa requiere Axiz foundation");
    try {
      var field = variant.getDeclaredField("NATIVE_IMAGE");
      access.registerFieldValueTransformer(field, (receiver, original) -> true);
    } catch (NoSuchFieldException failure) {
      throw new IllegalStateException(
          "Contrato nativo incompatible: falta HardeningVariant.NATIVE_IMAGE", failure);
    }
  }
}

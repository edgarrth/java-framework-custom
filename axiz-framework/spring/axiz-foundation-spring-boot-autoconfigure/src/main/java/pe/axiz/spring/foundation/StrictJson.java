package pe.axiz.spring.foundation;

import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonFactoryBuilder;
import tools.jackson.databind.cfg.MapperBuilder;
import tools.jackson.databind.json.JsonMapper;

/** Política de lectura para mappers propios; nunca modifica instancias compartidas. */
public final class StrictJson {
  private StrictJson() {}

  /** Restricciones a partir de la política tipada resuelta por el consumidor. */
  public static StreamReadConstraints constraints(AxizJsonProperties policy) {
    return StreamReadConstraints.builder()
        .maxNumberLength(policy.maxNumberLength())
        .maxStringLength(policy.maxStringLength())
        .maxNestingDepth(policy.maxNestingDepth())
        .build();
  }

  /** Aplica límites y rechazo de duplicados al factory construido por Axiz o Boot. */
  public static JsonFactoryBuilder harden(JsonFactoryBuilder builder, AxizJsonProperties policy) {
    return builder
        .streamReadConstraints(constraints(policy))
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION);
  }

  /** Rechaza duplicados sin reemplazar los límites del factory aportado por el consumidor. */
  public static <B extends MapperBuilder<?, ?>> B rejectDuplicates(B builder) {
    builder.enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION);
    return builder;
  }

  /** Excepción de interoperabilidad exclusiva de un cliente HTTP nombrado. */
  public static <B extends MapperBuilder<?, ?>> B tolerateDuplicates(B builder) {
    builder.disable(StreamReadFeature.STRICT_DUPLICATE_DETECTION);
    return builder;
  }

  /** Mapper de reserva cuando el consumidor no suministra uno. */
  public static JsonMapper mapper(AxizJsonProperties policy) {
    return JsonMapper.builder(harden(JsonFactory.builder(), policy).build())
        .findAndAddModules()
        .build();
  }
}

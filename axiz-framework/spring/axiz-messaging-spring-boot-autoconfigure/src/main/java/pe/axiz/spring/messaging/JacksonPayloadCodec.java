package pe.axiz.spring.messaging;

import java.util.Objects;
import pe.axiz.core.messaging.PayloadCodec;
import pe.axiz.core.messaging.PayloadException;
import pe.axiz.spring.foundation.StrictJson;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Payloads JSON con el mapper de Jackson de la aplicación (los mismos módulos que la API HTTP). */
public final class JacksonPayloadCodec implements PayloadCodec {

  private final JsonMapper mapper;

  public JacksonPayloadCodec(JsonMapper mapper) {
    this.mapper =
        StrictJson.rejectDuplicates(Objects.requireNonNull(mapper).rebuild())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            // Los objetos de esquema anidados usan valores Map/List; el punto flotante binario
            // perdería montos.
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();
  }

  @Override
  public String contentType() {
    return "application/json";
  }

  @Override
  public byte[] encode(Object payload) {
    try {
      return mapper.writeValueAsBytes(payload);
    } catch (JacksonException e) {
      throw new PayloadException("Cannot encode " + payload.getClass().getName(), e);
    }
  }

  @Override
  public <T> T decode(byte[] data, Class<T> type) {
    try {
      return mapper.readValue(data, type);
    } catch (JacksonException e) {
      throw new PayloadException("Cannot decode " + type.getName(), e);
    }
  }
}

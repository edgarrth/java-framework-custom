package pe.axiz.spring.httpclient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import pe.axiz.core.carddata.Pan;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.StrictJson;
import pe.axiz.spring.sensitive.CardDataJacksonModule;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class CardDataClientMapperTest {
  @Test
  void selectionIsPerClientAndNeverMutatesTheBaseMapper() {
    JsonMapper base = JsonMapper.builder().addModule(CardDataJacksonModule.masking()).build();
    JsonMapper processor = CardDataClientMapper.forClient(base, true);
    JsonMapper ordinary = CardDataClientMapper.forClient(base, false);
    Pan pan = Pan.parse("4111111111111111");
    assertEquals("\"4111111111111111\"", processor.writeValueAsString(pan));
    assertEquals("\"411111******1111\"", ordinary.writeValueAsString(pan));
    assertEquals("\"411111******1111\"", base.writeValueAsString(pan));
  }

  @Test
  void duplicateKeyExceptionIsLocalToOneClientCopy() {
    JsonMapper base = StrictJson.mapper(new AxizJsonProperties(100, 1048576, 64));
    String ambiguous = "{\"id\":\"first\",\"id\":\"last\"}";
    assertThrows(JacksonException.class, () -> base.readValue(ambiguous, Quote.class));
    assertThrows(
        JacksonException.class,
        () -> CardDataClientMapper.forClient(base, false).readValue(ambiguous, Quote.class));
    assertEquals(
        "last",
        CardDataClientMapper.forClient(base, false, true).readValue(ambiguous, Quote.class).id());
    assertThrows(JacksonException.class, () -> base.readValue(ambiguous, Quote.class));
  }

  record Quote(String id) {}

  @Test
  void tolerantDonationStillRequiresAnExplicitLocalException() {
    JsonMapper donated = JsonMapper.builder().build();
    String ambiguous = "{\"id\":\"first\",\"id\":\"last\"}";
    JsonMapper selected = CardDataClientMapper.forClient(donated, false, true);
    JsonMapper ordinary = CardDataClientMapper.forClient(donated, false, false);
    assertEquals("last", selected.readValue(ambiguous, Quote.class).id());
    assertThrows(JacksonException.class, () -> ordinary.readValue(ambiguous, Quote.class));
    assertEquals("last", donated.readValue(ambiguous, Quote.class).id());
  }

  @Test
  void clientsReadProviderResponsesTolerantlyEvenWhenTheServiceIsStrict() {
    JsonMapper strict =
        JsonMapper.builder()
            .enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    JsonMapper client = CardDataClientMapper.forClient(strict, false);
    assertEquals("q-1", client.readValue("{\"id\":\"q-1\",\"added\":true}", Quote.class).id());
    org.junit.jupiter.api.Assertions.assertThrows(
        tools.jackson.databind.exc.UnrecognizedPropertyException.class,
        () -> strict.readValue("{\"id\":\"q-1\",\"added\":true}", Quote.class));
  }
}

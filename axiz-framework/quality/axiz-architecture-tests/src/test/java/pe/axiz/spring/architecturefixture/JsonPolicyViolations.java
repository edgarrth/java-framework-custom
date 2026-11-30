package pe.axiz.spring.architecturefixture;

import java.util.function.Supplier;
import pe.axiz.spring.foundation.StrictJson;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.TSFBuilder;
import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.json.JsonFactoryBuilder;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/** Fixture negativo: estas construcciones no pertenecen al código principal. */
public class JsonPolicyViolations {
  JsonMapper direct() {
    return new JsonMapper();
  }

  JsonMapper donated(JsonFactory factory) {
    return new JsonMapper(factory);
  }

  JsonMapper built() {
    return JsonMapper.builder().build();
  }

  JsonMapper legacy() {
    return JsonMapper.builderWithJackson2Defaults().build();
  }

  JsonMapper singleton() {
    return JsonMapper.shared();
  }

  JsonMapper copy(JsonMapper mapper) {
    return mapper.rebuild().build();
  }

  JsonFactory factory() {
    return JsonFactory.builder().build();
  }

  ObjectReader reader(JsonMapper mapper) {
    return mapper.reader();
  }

  JsonMapper relaxed(JsonMapper mapper) {
    return StrictJson.tolerateDuplicates(mapper.rebuild()).build();
  }

  JsonMapper bypass(JsonMapper mapper) {
    return mapper.rebuild().disable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();
  }

  Supplier<JsonMapper> constructorReference() {
    return JsonMapper::new;
  }

  Supplier<JsonMapper> staticReference() {
    return JsonMapper::shared;
  }

  ObjectMapper objectMapper() {
    return new ObjectMapper();
  }

  ObjectMapper objectMapperFactory(JsonFactory factory) {
    return new ObjectMapper(factory);
  }

  JsonMapper mapperBuilder(JsonMapper.Builder builder) {
    return new JsonMapper(builder);
  }

  JsonMapper.Builder directBuilder(JsonFactory factory) {
    return new JsonMapper.Builder(factory);
  }

  JsonFactory directFactory() {
    return new JsonFactory();
  }

  JsonFactoryBuilder directFactoryBuilder() {
    return new JsonFactoryBuilder();
  }

  JsonFactoryBuilder copiedFactoryBuilder(JsonFactory factory) {
    return new JsonFactoryBuilder(factory);
  }

  Object erasedFactoryBuilder(TSFBuilder<?, ?> builder) {
    return builder.build();
  }

  Object factoryCopy(JsonFactory factory) {
    return factory.copy();
  }

  Object factorySnapshot(JsonFactory factory) {
    return factory.snapshot();
  }

  ObjectReader typedReader(ObjectReader reader) {
    return reader.forType(String.class);
  }

  public static final class ReaderConstruction extends ObjectReader {
    public ReaderConstruction(ObjectMapper mapper) {
      super(mapper, mapper.deserializationConfig());
    }
  }
}

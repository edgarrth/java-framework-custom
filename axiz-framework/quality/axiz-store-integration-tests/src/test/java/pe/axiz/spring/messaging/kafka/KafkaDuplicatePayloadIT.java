package pe.axiz.spring.messaging.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.DockerClientFactory;
import pe.axiz.core.messaging.CloudEventHeaders;
import pe.axiz.core.messaging.ConsumerRetryPolicy;
import pe.axiz.core.messaging.Deduplicator;
import pe.axiz.core.messaging.EventDispatcher;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.messaging.EventHandler;
import pe.axiz.quality.containers.TestContainerImages;
import pe.axiz.spring.config.properties.ApplicationIdentityProperties;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.AxizTransportProperties;
import pe.axiz.spring.foundation.StrictJson;
import pe.axiz.spring.messaging.JacksonPayloadCodec;
import pe.axiz.spring.messaging.ObservedDispatcher;
import pe.axiz.spring.messaging.properties.AxizMessagingProperties;

@Timeout(120)
class KafkaDuplicatePayloadIT {
  record Value(int amount) {}

  @Test
  void duplicateJsonIsNotAcknowledgedUntilTheBrokerConfirmsDeadLetterPublication()
      throws Exception {
    boolean docker = DockerClientFactory.instance().isDockerAvailable();
    if (Boolean.getBoolean("axiz.it.requireDocker")) assertTrue(docker, "Docker required");
    Assumptions.assumeTrue(docker);
    try (var broker =
        TestContainerImages.kafka().withEnv("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")) {
      broker.start();
      String servers = broker.getBootstrapServers();
      var config =
          Map.<String, Object>of(
              "bootstrap.servers",
              servers,
              "group.id",
              "inspect",
              "auto.offset.reset",
              "earliest",
              "enable.auto.commit",
              false);
      try (var admin = Admin.create(Map.of("bootstrap.servers", servers));
          var producer =
              new KafkaProducer<String, byte[]>(
                  Map.of("bootstrap.servers", servers),
                  new StringSerializer(),
                  new ByteArraySerializer());
          var dlq =
              new KafkaConsumer<String, byte[]>(
                  config, new StringDeserializer(), new ByteArrayDeserializer())) {
        admin
            .createTopics(List.of(new NewTopic("duplicates", 1, (short) 1)))
            .all()
            .get(10, TimeUnit.SECONDS);
        var env =
            new MockEnvironment()
                .withProperty("axiz.config.environment", "test")
                .withProperty("axiz.transport.allow-insecure-data-stores", "true")
                .withProperty("spring.kafka.producer.properties.max.block.ms", "1000")
                .withProperty("spring.kafka.producer.properties.request.timeout.ms", "500")
                .withProperty("spring.kafka.producer.properties.delivery.timeout.ms", "1500")
                .withProperty("spring.kafka.producer.properties.linger.ms", "0");
        var attempts = new AtomicInteger();
        var handled = new AtomicInteger();
        var handler =
            new EventHandler<Value>() {
              public String eventType() {
                return "duplicate.v1";
              }

              public Class<Value> payloadType() {
                return Value.class;
              }

              public void handle(Value value, EventEnvelope event) {
                handled.incrementAndGet();
              }
            };
        var dispatcher =
            new ObservedDispatcher(
                new EventDispatcher(
                    "duplicates",
                    List.of(handler),
                    new JacksonPayloadCodec(
                        StrictJson.mapper(new AxizJsonProperties(100, 1048576, 64))),
                    Deduplicator.none(),
                    ConsumerRetryPolicy.defaults(),
                    false),
                ObservationRegistry.NOOP,
                Clock.systemUTC()) {
              @Override
              public EventDispatcher.Outcome dispatch(
                  String source, EventEnvelope event, int attempt) {
                attempts.incrementAndGet();
                return super.dispatch(source, event, attempt);
              }
            };
        var consumers =
            new AxizMessagingKafkaAutoConfiguration.ConsumerConfiguration()
                .axizKafkaConsumers(
                    new AxizMessagingKafkaProperties(
                        servers,
                        "configured",
                        List.of("duplicates"),
                        "duplicates-group",
                        1,
                        ".dlq",
                        Duration.ofSeconds(2),
                        2,
                        256),
                    Binder.get(env).bindOrCreate("axiz.messaging", AxizMessagingProperties.class),
                    new AxizMessagingKafkaAutoConfiguration()
                        .axizMessagingKafkaSettings(
                            Binder.get(env).bindOrCreate("spring.kafka", KafkaProperties.class),
                            Binder.get(env)
                                .bindOrCreate(
                                    "spring.application", ApplicationIdentityProperties.class),
                            Binder.get(env).bindOrCreate("axiz.config", AxizConfigProperties.class),
                            Binder.get(env)
                                .bindOrCreate("axiz.transport", AxizTransportProperties.class)),
                    dispatcher,
                    new DefaultListableBeanFactory()
                        .getBeanProvider(KafkaClientAuthentication.class),
                    null);
        try {
          consumers.start();
          byte[] payload = "{\"amount\":1,\"amount\":2}".getBytes(StandardCharsets.UTF_8);
          var event =
              EventEnvelope.builder()
                  .id("duplicate")
                  .source("urn:test")
                  .type("duplicate.v1")
                  .time(Instant.EPOCH)
                  .dataContentType("application/json")
                  .data(payload)
                  .extensions(Map.of())
                  .build();
          var record = new ProducerRecord<String, byte[]>("duplicates", "key", payload);
          CloudEventHeaders.toHeaders(event)
              .forEach(
                  (key, value) ->
                      record.headers().add(key, value.getBytes(StandardCharsets.UTF_8)));
          producer.send(record).get(10, TimeUnit.SECONDS);
          Awaitility.await().atMost(Duration.ofSeconds(25)).until(() -> attempts.get() >= 2);
          var offset =
              admin
                  .listConsumerGroupOffsets("duplicates-group")
                  .partitionsToOffsetAndMetadata()
                  .get(10, TimeUnit.SECONDS)
                  .get(new TopicPartition("duplicates", 0));
          assertTrue(
              offset == null || offset.offset() == 0,
              "No acknowledgement while DLQ is unavailable");
          admin
              .createTopics(List.of(new NewTopic("duplicates.dlq", 1, (short) 1)))
              .all()
              .get(10, TimeUnit.SECONDS);
          dlq.assign(List.of(new TopicPartition("duplicates.dlq", 0)));
          dlq.seekToBeginning(dlq.assignment());
          Awaitility.await()
              .atMost(Duration.ofSeconds(30))
              .until(() -> !dlq.poll(Duration.ofMillis(200)).isEmpty());
          Awaitility.await()
              .atMost(Duration.ofSeconds(10))
              .until(
                  () -> {
                    var committed =
                        admin
                            .listConsumerGroupOffsets("duplicates-group")
                            .partitionsToOffsetAndMetadata()
                            .get(3, TimeUnit.SECONDS)
                            .get(new TopicPartition("duplicates", 0));
                    return committed != null && committed.offset() == 1;
                  });
          assertEquals(0, handled.get());
        } finally {
          consumers.stop();
        }
      }
    }
  }
}

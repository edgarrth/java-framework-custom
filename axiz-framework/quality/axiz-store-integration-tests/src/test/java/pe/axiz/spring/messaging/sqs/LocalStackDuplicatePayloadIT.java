package pe.axiz.spring.messaging.sqs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.testcontainers.DockerClientFactory;
import pe.axiz.core.messaging.CloudEventJson;
import pe.axiz.core.messaging.ConsumerRetryPolicy;
import pe.axiz.core.messaging.Deduplicator;
import pe.axiz.core.messaging.EventDispatcher;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.messaging.EventHandler;
import pe.axiz.core.resilience.Backoff;
import pe.axiz.quality.containers.TestContainerImages;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.StrictJson;
import pe.axiz.spring.messaging.JacksonPayloadCodec;
import pe.axiz.spring.messaging.ObservedDispatcher;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;

@Timeout(90)
class LocalStackDuplicatePayloadIT {
  record Value(int amount) {}

  @Test
  void duplicateJsonIsPermanentAndTheSourceIsRetainedUntilDlqConfirms() {
    boolean docker = DockerClientFactory.instance().isDockerAvailable();
    if (Boolean.getBoolean("axiz.it.requireDocker")) assertTrue(docker, "Docker required");
    Assumptions.assumeTrue(docker);
    try (var local = TestContainerImages.localstack().withServices("sqs")) {
      local.start();
      try (var sqs =
          SqsClient.builder()
              .endpointOverride(local.getEndpoint())
              .region(Region.of(local.getRegion()))
              .httpClient(UrlConnectionHttpClient.create())
              .credentialsProvider(
                  StaticCredentialsProvider.create(
                      AwsBasicCredentials.create(local.getAccessKey(), local.getSecretKey())))
              .build()) {
        String queue = sqs.createQueue(b -> b.queueName("duplicate-json")).queueUrl();
        String dlq = sqs.createQueue(b -> b.queueName("duplicate-json-dlq")).queueUrl();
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
                Clock.systemUTC());
        var consumer =
            new SqsEventConsumer(
                sqs,
                dispatcher,
                new AxizMessagingSqsProperties(
                    List.of(queue),
                    Map.of(queue, dlq),
                    Duration.ofSeconds(1),
                    1,
                    Duration.ofSeconds(5)),
                Backoff.exponential(Duration.ofSeconds(1), Duration.ofSeconds(2)));
        String body =
            CloudEventJson.write(
                EventEnvelope.builder()
                    .id("duplicate")
                    .source("urn:test")
                    .type("duplicate.v1")
                    .time(Instant.EPOCH)
                    .dataContentType("application/json")
                    .data("{\"amount\":1,\"amount\":2}".getBytes(StandardCharsets.UTF_8))
                    .extensions(Map.of())
                    .build());
        sqs.sendMessage(b -> b.queueUrl(queue).messageBody(body));
        Message received = receive(sqs, queue);
        consumer.process(queue, received);
        assertEquals(body, receive(sqs, dlq).body());
        assertTrue(sqs.receiveMessage(b -> b.queueUrl(queue)).messages().isEmpty());
        assertEquals(0, handled.get());
        sqs.deleteQueue(b -> b.queueUrl(dlq));
        sqs.sendMessage(b -> b.queueUrl(queue).messageBody(body));
        Message retried = receive(sqs, queue);
        assertThrows(RuntimeException.class, () -> consumer.process(queue, retried));
        sqs.changeMessageVisibility(
            b -> b.queueUrl(queue).receiptHandle(retried.receiptHandle()).visibilityTimeout(0));
        assertEquals(body, receive(sqs, queue).body());
        assertEquals(0, handled.get());
      }
    }
  }

  private static Message receive(SqsClient sqs, String queue) {
    return sqs.receiveMessage(b -> b.queueUrl(queue).waitTimeSeconds(5).maxNumberOfMessages(1))
        .messages()
        .getFirst();
  }
}

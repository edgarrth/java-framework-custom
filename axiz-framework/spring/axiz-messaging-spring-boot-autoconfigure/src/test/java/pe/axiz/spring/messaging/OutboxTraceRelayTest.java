package pe.axiz.spring.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationHandler.FirstMatchingCompositeObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.handler.DefaultTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingReceiverTracingObservationHandler;
import io.micrometer.tracing.handler.PropagatingSenderTracingObservationHandler;
import io.micrometer.tracing.test.simple.SimpleSpan;
import io.micrometer.tracing.test.simple.SimpleTracer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pe.axiz.core.messaging.EventEnvelope;
import pe.axiz.core.messaging.EventPublisher;
import pe.axiz.core.messaging.PublishResult;
import pe.axiz.spring.messaging.properties.AxizMessagingProperties;

/**
 * El relay publica un evento del outbox fuera de la solicitud que lo escribió: la publicación
 * continúa la traza de la escritura (almacenada con el evento), no la traza del bucle del relay.
 */
class OutboxTraceRelayTest {

  static final String WRITE_TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";
  static final String WRITE_SPAN = "00f067aa0ba902b7";

  private static AxizMessagingProperties properties() {
    return new AxizMessagingProperties(
        true,
        null,
        "",
        Map.of("orders", "kafka:orders"),
        AxizMessagingProperties.Consumer.builder()
            .name(null)
            .maxAttempts(5)
            .initialDelay(Duration.ofSeconds(1))
            .maxDelay(Duration.ofMinutes(5))
            .ignoreUnknownTypes(false)
            .subscriptions(List.of())
            .deferInterval(Duration.ofSeconds(10))
            .deferMaxWait(Duration.ofMinutes(10))
            .transactional(true)
            .handlerTimeout(Duration.ofSeconds(30))
            .build(),
        new AxizMessagingProperties.Routes("domain-events", Map.of()));
  }

  private static EventEnvelope fromOutbox() {
    return EventEnvelope.builder()
        .id("e-1")
        .source("urn:axiz:orders")
        .type("pe.axiz.orders.order-placed.v1")
        .time(Instant.EPOCH)
        .subject("o-1")
        .dataContentType("application/json")
        .data("{}".getBytes(StandardCharsets.UTF_8))
        .extensions(
            Map.of(
                EventEnvelope.OUTBOX_TRACEPARENT,
                "00-" + WRITE_TRACE + "-" + WRITE_SPAN + "-01",
                EventEnvelope.CORRELATION_ID,
                "corr-1"))
        .build();
  }

  @Test
  void thePublicationContinuesTheTraceOfTheWrite() {
    SimpleTracer tracer = new SimpleTracer();
    W3cTestPropagator propagator = new W3cTestPropagator(tracer);
    ObservationRegistry registry = ObservationRegistry.create();
    registry
        .observationConfig()
        .observationHandler(
            new FirstMatchingCompositeObservationHandler(
                new PropagatingSenderTracingObservationHandler<>(tracer, propagator),
                new PropagatingReceiverTracingObservationHandler<>(tracer, propagator),
                new DefaultTracingObservationHandler(tracer)));
    List<EventEnvelope> sent = new ArrayList<>();
    List<String> destinations = new ArrayList<>();
    EventPublisher broker =
        new EventPublisher() {
          @Override
          public PublishResult publish(String destination, EventEnvelope event) {
            destinations.add(destination);
            sent.add(event);
            return new PublishResult(event.id(), destination, null);
          }
        };
    ObservedEventPublisher publisher = new ObservedEventPublisher(broker, registry, properties());

    // el bucle del relay tiene su propia observación (una por lote), vigente mientras publica
    Observation.createNotStarted("axiz.outbox.relay", registry)
        .observe(() -> publisher.publish("orders", fromOutbox()));

    EventEnvelope published = sent.getFirst();
    assertEquals("kafka:orders", destinations.getFirst());
    assertFalse(published.extension(EventEnvelope.OUTBOX_TRACEPARENT).isPresent());
    assertEquals("corr-1", published.correlationId().orElseThrow());

    SimpleSpan dispatch =
        tracer.getSpans().stream()
            .filter(s -> "outbox dispatch orders".equals(s.getName()))
            .findFirst()
            .orElseThrow();
    SimpleSpan publish =
        tracer.getSpans().stream()
            .filter(s -> "publish orders".equals(s.getName()))
            .findFirst()
            .orElseThrow();
    // el dispatch continúa la escritura; la publicación es su hija; el consumidor recibe la
    // publicación
    assertEquals(WRITE_TRACE, dispatch.context().traceId());
    assertEquals(WRITE_SPAN, dispatch.context().parentId());
    assertEquals(WRITE_TRACE, publish.context().traceId());
    assertEquals(dispatch.context().spanId(), publish.context().parentId());
    assertEquals(
        "00-" + WRITE_TRACE + "-" + publish.context().spanId() + "-01",
        published.extension(EventEnvelope.TRACEPARENT).orElseThrow());
  }

  @Test
  void eventsWithoutAStoredTraceArePublishedAsBefore() {
    List<EventEnvelope> sent = new ArrayList<>();
    EventPublisher broker =
        new EventPublisher() {
          @Override
          public PublishResult publish(String destination, EventEnvelope event) {
            sent.add(event);
            return new PublishResult(event.id(), destination, null);
          }
        };
    EventEnvelope plain = fromOutbox().withoutExtensions(EventEnvelope.OUTBOX_TRACEPARENT);
    new ObservedEventPublisher(broker, ObservationRegistry.NOOP, properties())
        .publish("orders", plain);
    assertTrue(
        sent.getFirst().extensions().keySet().stream().noneMatch(k -> k.startsWith("outbox")));
  }
}

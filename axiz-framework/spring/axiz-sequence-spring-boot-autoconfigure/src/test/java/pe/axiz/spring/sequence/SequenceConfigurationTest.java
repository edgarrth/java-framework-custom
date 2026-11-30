package pe.axiz.spring.sequence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;
import pe.axiz.core.sequence.AsyncSequenceStore;
import pe.axiz.core.sequence.ResetPolicy;
import pe.axiz.core.sequence.SequenceStore;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import reactor.test.StepVerifier;

class SequenceConfigurationTest {
  private static final AutoConfigurations CONFIG =
      AutoConfigurations.of(AxizSequenceAutoConfiguration.class);
  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"), ZoneOffset.UTC);
  private static final String[] PROPERTIES = {
    "axiz.sequence.sequences.orders.prefix=OP-",
    "axiz.sequence.sequences.orders.width=3",
    "axiz.sequence.sequences.orders.reset=YEARLY",
    "axiz.sequence.sequences.orders.zone=UTC",
    "axiz.sequence.sequences.orders.block-size=2"
  };

  @Test
  void poolPolicyValidatesBothBoundsAndTheMinimumTimeout() {
    assertEquals(
        new IndependentPoolPolicy(2, Duration.ofSeconds(5)),
        Binder.get(new MockEnvironment())
            .bindOrCreate("axiz.sequence", AxizSequenceProperties.class)
            .pool());
    for (int maximum : new int[] {0, -1, 33}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new IndependentPoolPolicy(maximum, Duration.ofMillis(250)));
    }
    assertThrows(
        IllegalArgumentException.class, () -> new IndependentPoolPolicy(1, Duration.ofMillis(249)));
    for (int maximum : new int[] {1, 32}) {
      var expected = new IndependentPoolPolicy(maximum, Duration.ofMillis(250));
      var env =
          new MockEnvironment()
              .withProperty("axiz.sequence.pool.max-size", Integer.toString(maximum))
              .withProperty("axiz.sequence.pool.acquire-timeout", "250ms");
      assertEquals(
          expected,
          Binder.get(env).bindOrCreate("axiz.sequence", AxizSequenceProperties.class).pool());
    }
  }

  @Test
  void propertiesOwnAnImmutableSnapshot() {
    var spec = new AxizSequenceProperties.Spec("OP-", 3, ResetPolicy.NEVER, "-", ZoneOffset.UTC, 2);
    var source = new LinkedHashMap<>(Map.of("orders", spec));
    var properties =
        new AxizSequenceProperties(
            true, new IndependentPoolPolicy(2, Duration.ofSeconds(5)), "jdbc", source);
    source.clear();
    assertEquals(Map.of("orders", spec), properties.sequences());
    assertThrows(UnsupportedOperationException.class, () -> properties.sequences().clear());
  }

  @Test
  void imperativeWiringPreservesFormattingClockAndBlockReservations() {
    var counter = new AtomicLong();
    SequenceStore store =
        (name, period, increment) -> {
          assertEquals("orders", name);
          assertEquals("2026", period);
          assertEquals(2, increment);
          return counter.addAndGet(increment);
        };
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues(PROPERTIES)
        .withBean(SequenceStore.class, () -> store)
        .withBean(Clock.class, () -> CLOCK)
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(Sequences.class)
                  .doesNotHaveBean(ReactiveSequences.class);
              var sequences = context.getBean(Sequences.class);
              assertEquals("OP-2026-001", sequences.next("orders"));
              assertEquals("OP-2026-002", sequences.next("orders"));
              assertEquals(2L, counter.get());
              assertEquals("OP-2026-003", sequences.next("orders"));
              assertEquals(4L, counter.get());
              assertThrows(IllegalArgumentException.class, () -> sequences.next("unknown"));
            });
  }

  @Test
  void nativeWiringIsDeferredAndNeverRequiresTheBlockingStore() {
    var counter = new AtomicLong();
    AsyncSequenceStore store =
        (name, period, increment) -> {
          assertEquals("orders", name);
          assertEquals("2026", period);
          assertEquals(2, increment);
          return CompletableFuture.completedFuture(counter.addAndGet(increment));
        };
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues(PROPERTIES)
        .withBean(AsyncSequenceStore.class, () -> store)
        .withBean(Clock.class, () -> CLOCK)
        .run(
            context -> {
              assertThat(context)
                  .hasNotFailed()
                  .hasSingleBean(ReactiveSequences.class)
                  .doesNotHaveBean(Sequences.class);
              var sequences = context.getBean(ReactiveSequences.class);
              var next = sequences.next("orders");
              assertEquals(0L, counter.get());
              StepVerifier.create(next).expectNext("OP-2026-001").verifyComplete();
              StepVerifier.create(next).expectNext("OP-2026-002").verifyComplete();
              StepVerifier.create(next).expectNext("OP-2026-003").verifyComplete();
              StepVerifier.create(sequences.next("unknown"))
                  .expectError(IllegalArgumentException.class)
                  .verify();
            });
  }

  @Test
  void disabledConfigurationDoesNotRequireAnyStore() {
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.sequence.enabled=false")
        .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(Sequences.class));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.sequence.enabled=false")
        .run(
            context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReactiveSequences.class));
  }

  @Test
  void missingNativeProviderFailsInsteadOfFallingBackToBlockingIo() {
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withBean(SequenceStore.class, () -> (name, period, increment) -> 1L)
        .run(
            context ->
                assertThat(context.getStartupFailure())
                    .hasStackTraceContaining("Native asynchronous sequence store unavailable"));
  }

  @Test
  void defaultClockAndPropertyDefaultsWorkInBothStacks() {
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.sequence.sequences.orders.prefix=OP-")
        .withBean(SequenceStore.class, () -> (name, period, increment) -> 1L)
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              var properties = context.getBean(AxizSequenceProperties.class);
              assertEquals("jdbc", properties.store());
              assertEquals(1, properties.sequences().get("orders").blockSize());
              assertEquals("OP-00000001", context.getBean(Sequences.class).next("orders"));
            });
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withPropertyValues("axiz.sequence.sequences.orders.prefix=OP-")
        .withBean(
            AsyncSequenceStore.class,
            () -> (name, period, increment) -> CompletableFuture.completedFuture(1L))
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              StepVerifier.create(context.getBean(ReactiveSequences.class).next("orders"))
                  .expectNext("OP-00000001")
                  .verifyComplete();
            });
  }

  @Test
  void explicitFacadesBackOffWithoutAllocatingProviders() {
    var properties =
        new AxizSequenceProperties(
            true, new IndependentPoolPolicy(2, Duration.ofSeconds(5)), "jdbc", Map.of());
    var sync = new Sequences(properties, (name, period, increment) -> 1L, CLOCK);
    var async =
        new ReactiveSequences(
            properties, (name, period, increment) -> CompletableFuture.completedFuture(1L), CLOCK);
    new ApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withBean(Sequences.class, () -> sync)
        .run(context -> assertThat(context.getBean(Sequences.class)).isSameAs(sync));
    new ReactiveWebApplicationContextRunner()
        .withConfiguration(CONFIG)
        .withBean(ReactiveSequences.class, () -> async)
        .run(context -> assertThat(context.getBean(ReactiveSequences.class)).isSameAs(async));
  }
}

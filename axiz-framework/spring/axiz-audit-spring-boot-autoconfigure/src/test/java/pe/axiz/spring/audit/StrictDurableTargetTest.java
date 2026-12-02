package pe.axiz.spring.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.transaction.support.ResourceTransactionManager;
import pe.axiz.core.audit.AuditChainState;
import pe.axiz.core.audit.AuditEvent;
import pe.axiz.core.audit.AuditSealer;
import pe.axiz.core.outbox.OutboxWriter;
import pe.axiz.kit.reactor.audit.ReactiveAuditChainState;
import pe.axiz.kit.reactor.outbox.ReactiveOutboxWriter;
import pe.axiz.spring.foundation.IndependentPoolPolicy;
import reactor.core.publisher.Mono;

class StrictDurableTargetTest {
  private static AxizAuditProperties properties() {
    return new AxizAuditProperties(
        true,
        new IndependentPoolPolicy(2, Duration.ofSeconds(5)),
        new AxizAuditProperties.Async(1, Duration.ZERO, Duration.ofSeconds(1)),
        new AxizAuditProperties.Http(false, List.of(), List.of(), List.of()),
        new AxizAuditProperties.Durable(
            "audit", AuditOutsideTransaction.FAIL, Duration.ofSeconds(1), 1),
        new AxizAuditProperties.Integrity(AuditSealer.Mode.HASH, null, null),
        new AxizAuditProperties.Strict(
            true,
            AxizAuditProperties.StrictMode.DURABLE,
            Duration.ofMillis(1500),
            1,
            Duration.ofMinutes(1)),
        AxizAuditProperties.Mode.DURABLE);
  }

  @Test
  void businessResourcesCannotReplaceMissingIndependentBundles() {
    var fixture = new DurableAuditTest();
    var beans = new DefaultListableBeanFactory();
    beans.registerSingleton("writer", new OutboxWriter(fixture.store(), Clock.systemUTC()));
    beans.registerSingleton("state", AuditTestTransactions.state());
    beans.registerSingleton("transactions", new AuditTestTransactions.Jdbc());
    var reactive = mock(ReactiveOutboxWriter.class);
    when(reactive.transactionResource()).thenReturn(AuditTestTransactions.RESOURCE);
    beans.registerSingleton("reactiveWriter", reactive);
    beans.registerSingleton("reactiveState", AuditTestTransactions.reactiveState());
    beans.registerSingleton("reactiveTransactions", new AuditTestTransactions.Reactive());
    var p = properties();
    try (var integrity =
        new AuditIntegritySupport(p.integrity(), "test", "application", beans, Clock.systemUTC())) {
      assertThrows(
          NoSuchBeanDefinitionException.class,
          () -> StrictAuditTargets.durable(beans, p, integrity));
      assertThrows(
          NoSuchBeanDefinitionException.class,
          () -> ReactiveStrictAuditTargets.durable(beans, p, integrity));
      assertThrows(
          NoSuchBeanDefinitionException.class,
          () -> DurableAudit.wrap(beans, p.durable(), event -> {}, integrity));
      assertThrows(
          IllegalStateException.class,
          () -> ReactiveDurableAudit.wrap(beans, p.durable(), event -> Mono.empty(), integrity));
      assertEquals(0, fixture.outbox.size());
    }
  }

  @Test
  void explicitBundlesSupplyEveryResourceAndCloseOnlyTheirOwner() throws Exception {
    var jdbc = new DurableAuditTest();
    var reactive = mock(ReactiveOutboxWriter.class);
    when(reactive.transactionResource()).thenReturn(AuditTestTransactions.RESOURCE);
    when(reactive.write(any(), any(), any())).thenReturn(Mono.empty());
    var owned = new AtomicInteger();
    try (var independent =
            new IndependentAuditResources(
                new OutboxWriter(jdbc.store(), Clock.systemUTC()),
                AuditTestTransactions.state(),
                new AuditTestTransactions.Jdbc(),
                owned::incrementAndGet);
        var nativeResources =
            new ReactiveIndependentAuditResources(
                reactive,
                AuditTestTransactions.reactiveState(),
                new AuditTestTransactions.Reactive(),
                owned::incrementAndGet)) {
      var beans = new DefaultListableBeanFactory();
      beans.registerSingleton("independent", independent);
      beans.registerSingleton("nativeResources", nativeResources);
      var p = properties();
      try (var integrity =
          new AuditIntegritySupport(
              p.integrity(), "test", "application", beans, Clock.systemUTC())) {
        StrictAuditTargets.durable(beans, p, integrity)
            .apply(DurableAuditTest.event(AuditEvent.Outcome.SUCCESS))
            .toCompletableFuture()
            .get(2, TimeUnit.SECONDS);
        ReactiveStrictAuditTargets.durable(beans, p, integrity)
            .apply(DurableAuditTest.event(AuditEvent.Outcome.SUCCESS))
            .toCompletableFuture()
            .get(2, TimeUnit.SECONDS);
        assertEquals(1, jdbc.outbox.size());
        verify(reactive).write(eq("audit"), any(), eq("audit"));
      }
      var mismatch = mock(AuditChainState.class);
      assertThrows(
          IllegalArgumentException.class,
          () ->
              new IndependentAuditResources(
                  independent.writer(), mismatch, independent.transactions(), () -> {}));
      when(mismatch.transactionResource()).thenReturn(new Object());
      assertThrows(
          IllegalArgumentException.class,
          () ->
              new IndependentAuditResources(
                  independent.writer(), mismatch, independent.transactions(), () -> {}));
      var badTx = mock(ResourceTransactionManager.class);
      assertThrows(
          IllegalArgumentException.class,
          () ->
              new IndependentAuditResources(
                  independent.writer(), independent.state(), badTx, () -> {}));
      var wrongReactive = mock(ReactiveAuditChainState.class);
      assertThrows(
          IllegalArgumentException.class,
          () ->
              new ReactiveIndependentAuditResources(
                  reactive, wrongReactive, nativeResources.transactions(), () -> {}));
      when(wrongReactive.transactionResource()).thenReturn(new Object());
      assertThrows(
          IllegalArgumentException.class,
          () ->
              new ReactiveIndependentAuditResources(
                  reactive, wrongReactive, nativeResources.transactions(), () -> {}));
    }
    assertEquals(2, owned.get());
  }
}

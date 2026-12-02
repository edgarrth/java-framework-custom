package pe.axiz.spring.cache;

import java.time.Clock;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Role;
import pe.axiz.core.cache.AsyncByteCache;
import pe.axiz.core.cache.AsyncTwoLevelCache;
import pe.axiz.core.cache.AxizCacheable;
import pe.axiz.core.cache.ByteCache;
import pe.axiz.core.cache.InMemoryByteCache;
import pe.axiz.core.cache.LocalByteCache;
import pe.axiz.core.cache.TwoLevelCache;
import pe.axiz.spring.config.properties.ApplicationIdentityProperties;
import pe.axiz.spring.foundation.AxizJsonProperties;
import pe.axiz.spring.foundation.ConditionalOnImperativeApplication;
import pe.axiz.spring.foundation.StrictJson;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link AxizCacheable} y cachés con nombre sobre L1 (Caffeine) más L2 (ElastiCache) cuando está
 * configurado.
 */
@AutoConfiguration(
    afterName = {
      "pe.axiz.spring.foundation.AxizFoundationAutoConfiguration",
      "org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration",
      "pe.axiz.spring.cache.AxizCacheCaffeineAutoConfiguration"
    })
@ConditionalOnBooleanProperty(name = "axiz.cache.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizCacheProperties.class,
  AxizJsonProperties.class,
  ApplicationIdentityProperties.class
})
public class AxizCacheAutoConfiguration {

  @Bean(name = "axizL1Cache")
  @ConditionalOnMissingBean(name = "axizL1Cache")
  LocalByteCache axizDefaultL1Cache(AxizCacheProperties p, ObjectProvider<Clock> clock) {
    return new InMemoryByteCache(p.l1().maxEntries(), clock.getIfAvailable(Clock::systemUTC));
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnImperativeApplication
  AxizCaches axizCaches(
      AxizCacheProperties p,
      ApplicationIdentityProperties app,
      @Qualifier("axizL1Cache") ObjectProvider<ByteCache> local,
      @Qualifier("axizL2Cache") ObjectProvider<ByteCache> l2,
      ObjectProvider<JsonMapper> mapper,
      AxizJsonProperties jsonPolicy,
      ObjectProvider<Clock> clock) {
    ByteCache l1 =
        local.getIfAvailable(
            () ->
                new InMemoryByteCache(p.l1().maxEntries(), clock.getIfAvailable(Clock::systemUTC)));
    ByteCache remote = p.l2().enabled() ? l2.getIfAvailable() : null;
    ByteCache store = remote != null ? new TwoLevelCache(l1, remote, p.l1().maxTtl()) : l1;
    String configuredPrefix = p.prefix();
    String prefix = configuredPrefix != null ? configuredPrefix : app.nameOrApplication();
    JsonMapper json = mapper.getIfAvailable();
    return new AxizCaches(
        prefix,
        store,
        new JacksonValueCodec(json != null ? json : StrictJson.mapper(jsonPolicy)),
        p);
  }

  @Bean
  @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
  static Advisor axizCacheableAdvisor(
      ObjectProvider<AxizCaches> caches,
      ObjectProvider<JsonMapper> mapper,
      AxizJsonProperties jsonPolicy,
      ObjectProvider<CacheCallerResolver> callers,
      ObjectProvider<AsyncCacheSettings> asyncCaches) {
    DefaultPointcutAdvisor advisor =
        new DefaultPointcutAdvisor(
            new AnnotationMatchingPointcut(null, AxizCacheable.class, true),
            new AxizCacheableInterceptor(
                caches::getObject,
                () -> mapper.getIfAvailable(() -> StrictJson.mapper(jsonPolicy)),
                () -> callers.getIfAvailable(CacheScopes::defaultCallers),
                asyncCaches::getObject));
    advisor.setOrder(AxizCacheableInterceptor.ORDER);
    return advisor;
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(name = "reactor.core.publisher.Mono")
  static class ReactiveConfiguration {
    @Bean
    @Lazy
    @ConditionalOnMissingBean(AsyncCacheSettings.class)
    ReactiveCaches axizReactiveCaches(
        AxizCacheProperties p,
        ApplicationIdentityProperties app,
        @Qualifier("axizL1Cache") ObjectProvider<LocalByteCache> local,
        @Qualifier("axizAsyncL2Cache") ObjectProvider<AsyncByteCache> remote,
        ObjectProvider<Clock> clock) {
      LocalByteCache l1 =
          local.getIfAvailable(
              () ->
                  new InMemoryByteCache(
                      p.l1().maxEntries(), clock.getIfAvailable(Clock::systemUTC)));
      AsyncByteCache l2 = p.l2().enabled() ? remote.getIfAvailable() : null;
      String configuredPrefix = p.prefix();
      String application = app.name();
      String prefix =
          configuredPrefix != null
              ? configuredPrefix
              : application == null ? "application" : application;
      return new ReactiveCaches(prefix, new AsyncTwoLevelCache(l1, l2, p.l1().maxTtl()), p);
    }
  }
}

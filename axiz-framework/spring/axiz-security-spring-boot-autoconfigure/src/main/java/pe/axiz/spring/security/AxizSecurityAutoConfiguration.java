package pe.axiz.spring.security;

import io.micrometer.observation.ObservationRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.expression.method.MethodSecurityExpressionHandler;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationManagerResolver;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.ReactiveAuthorizationManager;
import org.springframework.security.authorization.method.PreAuthorizeAuthorizationManager;
import org.springframework.security.authorization.method.PreAuthorizeReactiveAuthorizationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.method.configuration.EnableReactiveMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerReactiveAuthenticationManagerResolver;
import org.springframework.security.oauth2.server.resource.authentication.JwtReactiveAuthenticationManager;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.web.firewall.CompositeRequestRejectedHandler;
import org.springframework.security.web.firewall.ObservationMarkingRequestRejectedHandler;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.security.web.header.writers.CrossOriginResourcePolicyHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authorization.AuthorizationContext;
import org.springframework.security.web.server.header.CrossOriginResourcePolicyServerHttpHeadersWriter;
import org.springframework.security.web.server.header.ReferrerPolicyServerHttpHeadersWriter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.pattern.PathPattern;
import pe.axiz.core.commons.Environments;
import pe.axiz.core.errors.ProblemFactory;
import pe.axiz.core.security.AsyncRateLimiter;
import pe.axiz.core.security.ClaimsMapper;
import pe.axiz.core.security.InMemoryAsyncRateLimiter;
import pe.axiz.core.security.InMemoryRateLimiter;
import pe.axiz.core.security.IssuerPolicy;
import pe.axiz.core.security.RateLimiter;
import pe.axiz.core.security.TrustedIssuer;
import pe.axiz.spring.config.properties.AxizConfigProperties;
import pe.axiz.spring.foundation.ConditionalOnImperativeApplication;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

/**
 * Resource server OAuth2 para servicios servlet y reactivos: lista de emisores permitidos con JWKS
 * por emisor, comprobaciones de audiencia y algoritmo, claims asociados a {@code AxizPrincipal},
 * seguridad de métodos, cabeceras de seguridad, actuator protegido, respuestas de problema para
 * 401/403/429 y límites de tasa opcionales por invocante. Los servicios pueden declarar su propia
 * {@code SecurityFilterChain} para tomar el control.
 */
@AutoConfiguration(
    afterName = "pe.axiz.spring.errors.AxizErrorsAutoConfiguration",
    beforeName = {
      "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
      "org.springframework.boot.security.autoconfigure.web.reactive.ReactiveWebSecurityAutoConfiguration",
      "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
      "org.springframework.boot.security.autoconfigure.ReactiveUserDetailsServiceAutoConfiguration",
      "org.springframework.boot.security.oauth2.server.resource.autoconfigure.OAuth2ResourceServerAutoConfiguration",
      "org.springframework.boot.security.oauth2.server.resource.autoconfigure.reactive.React"
          + "iveOAuth2ResourceServerAutoConfiguration",
      "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
      "org.springframework.boot.security.autoconfigure.actuate.web.reactive.ReactiveManageme"
          + "ntWebSecurityAutoConfiguration"
    })
@ConditionalOnWebApplication
@ConditionalOnBooleanProperty(name = "axiz.security.enabled", matchIfMissing = true)
@EnableConfigurationProperties({
  AxizSecurityProperties.class,
  AxizConfigProperties.class,
  ManagementWebProperties.class
})
@Import(AuthenticatedAccessConfiguration.class)
public class AxizSecurityAutoConfiguration {

  static final String CSP = "default-src 'none'; frame-ancestors 'none'";

  /**
   * Token de un emisor fuera de la lista permitida: se rechaza antes de cualquier búsqueda de
   * claves (401).
   */
  static final AuthenticationManager UNTRUSTED_ISSUER =
      authentication -> {
        throw new InvalidBearerTokenException("Invalid issuer");
      };

  @Bean
  @ConditionalOnMissingBean
  IssuerPolicy axizIssuerPolicy(AxizSecurityProperties p) {
    return issuerPolicy(p.issuers());
  }

  /** Lista de emisores permitidos; un resource server sin ella rechazaría todos los tokens. */
  static IssuerPolicy issuerPolicy(List<AxizSecurityProperties.Issuer> issuers) {
    if (issuers.isEmpty()) {
      throw new IllegalStateException(
          "axiz.security.issuers is empty: list the trusted token issuers of this service, or"
              + " remove axiz-security-spring-boot-starter if it exposes no API (event processors),"
              + " or set axiz.security.enabled=false");
    }
    List<TrustedIssuer> trusted = new ArrayList<>();
    for (AxizSecurityProperties.Issuer i : issuers) {
      String jwks = i.jwkSetUri();
      trusted.add(
          new TrustedIssuer(
              i.issuer(), jwks == null || jwks.isBlank() ? null : URI.create(jwks), i.audiences()));
    }
    return new IssuerPolicy(trusted);
  }

  @Bean
  @ConditionalOnMissingBean
  ClaimsMapper axizClaimsMapper(AxizSecurityProperties p) {
    return new ClaimsMapper(p.claims().toMapping(), p.claims().subjectAsClient());
  }

  @Bean(initMethod = "warmUp", destroyMethod = "close")
  @ConditionalOnMissingBean
  TrustedIssuerDecoders axizTrustedIssuerDecoders(
      IssuerPolicy policy, AxizSecurityProperties p, AxizConfigProperties environment) {
    boolean local = Environments.allowsInMemoryState(environment.environment());
    return new TrustedIssuerDecoders(
        policy,
        p.algorithms(),
        p.clockSkew(),
        p.jwks(),
        local || p.allowHttpJwksInCluster(),
        p.issuers().stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    AxizSecurityProperties.Issuer::issuer,
                    AxizSecurityProperties.Issuer::profile)));
  }

  @Bean
  @ConditionalOnMissingBean
  AxizJwtConverter axizJwtConverter(ClaimsMapper mapper) {
    return new AxizJwtConverter(mapper);
  }

  @Bean
  @ConditionalOnMissingBean
  SecurityProblems axizSecurityProblems(ObjectProvider<ProblemFactory> factory) {
    return new SecurityProblems(factory.getIfAvailable());
  }

  /**
   * Límites de tasa explícitos de un solo proceso, protegidos con independencia de los perfiles de
   * Spring.
   */
  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBooleanProperty(name = "axiz.security.rate-limit.enabled")
  @ConditionalOnImperativeApplication
  @ConditionalOnProperty(name = "axiz.security.rate-limit.store", havingValue = "memory")
  RateLimiter axizRateLimiter(ObjectProvider<Clock> clock, AxizConfigProperties env) {
    requireMemoryRateLimits(env);
    return new InMemoryRateLimiter(clock.getIfAvailable(Clock::systemUTC));
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBooleanProperty(name = "axiz.security.rate-limit.enabled")
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  @ConditionalOnProperty(name = "axiz.security.rate-limit.store", havingValue = "memory")
  AsyncRateLimiter axizAsyncRateLimiter(ObjectProvider<Clock> clock, AxizConfigProperties env) {
    requireMemoryRateLimits(env);
    return new InMemoryAsyncRateLimiter(clock.getIfAvailable(Clock::systemUTC));
  }

  private static void requireMemoryRateLimits(AxizConfigProperties env) {
    Environments.requireSingleProcess(
        env.environment(),
        "axiz.security.rate-limit.store=memory",
        "redis",
        "limits would apply per replica and reset on every deploy");
  }

  @Bean
  @ConditionalOnBooleanProperty(name = "axiz.security.rate-limit.enabled")
  @ConditionalOnImperativeApplication
  InitializingBean axizRateLimitStoreGuard(ObjectProvider<RateLimiter> limiter) {
    return () -> {
      if (limiter.getIfAvailable() == null)
        throw new IllegalStateException(
            "Selected axiz.security.rate-limit.store is unavailable: add its adapter and connection"
                + " factory");
    };
  }

  @Bean
  @ConditionalOnBooleanProperty(name = "axiz.security.rate-limit.enabled")
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  InitializingBean axizAsyncRateLimitStoreGuard(ObjectProvider<AsyncRateLimiter> limiter) {
    return () -> {
      if (limiter.getIfAvailable() == null)
        throw new IllegalStateException(
            "Selected axiz.security.rate-limit.store is unavailable: add its async adapter and"
                + " connection factory");
    };
  }

  static String actuatorBase(ManagementWebProperties env) {
    String base = env.basePath();
    return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
  }

  private static boolean hasAuthorities(Authentication authentication, List<String> authorities) {
    return authentication.isAuthenticated()
        && !(authentication instanceof AnonymousAuthenticationToken)
        && authorities.stream()
            .allMatch(
                required ->
                    authentication.getAuthorities().stream()
                        .anyMatch(granted -> required.equals(granted.getAuthority())));
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
  @ConditionalOnClass(name = "org.springframework.security.web.SecurityFilterChain")
  @EnableWebSecurity
  @EnableMethodSecurity
  static class ServletConfiguration {

    @Bean
    ApplicationListener<ApplicationReadyEvent> axizServletAuthorizationCoverage(
        ApplicationContext context,
        AxizSecurityProperties properties,
        ManagementWebProperties environment) {
      return event -> {
        if (event.getApplicationContext() != context) return;
        var mappings =
            context
                .getBeanProvider(
                    org.springframework.web.servlet.mvc.method.annotation
                        .RequestMappingHandlerMapping.class)
                .orderedStream()
                .flatMap(mapping -> mapping.getHandlerMethods().entrySet().stream())
                .map(
                    entry ->
                        new HttpAuthorizationCoverage.Endpoint(
                            entry.getValue(),
                            entry.getKey().getPatternValues(),
                            entry.getKey().getMethodsCondition().getMethods().stream()
                                .map(Enum::name)
                                .collect(Collectors.toSet())))
                .toList();
        var chains = context.getBeanProvider(SecurityFilterChain.class).orderedStream().toList();
        boolean effective =
            chains.size() == 1 && chains.getFirst() instanceof VerifiedServletSecurityChain;
        if (effective
            && context.getBean("springSecurityFilterChain") instanceof FilterChainProxy proxy)
          effective = proxy.getFilterChains().equals(chains);
        else effective = false;
        HttpAuthorizationCoverage.verify(
            context, properties, mappings, false, effective, actuatorBase(environment));
      };
    }

    @Bean
    @ConditionalOnMissingBean
    AuthenticationManagerResolver<HttpServletRequest> axizAuthenticationManagerResolver(
        TrustedIssuerDecoders decoders, AxizJwtConverter converter) {
      AuthenticationManagerResolver<String> byIssuer =
          issuer -> {
            JwtDecoder decoder = decoders.servlet(issuer);
            if (decoder == null) {
              return UNTRUSTED_ISSUER;
            }
            JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
            provider.setJwtAuthenticationConverter(converter);
            AuthenticationManager manager = provider::authenticate;
            return manager;
          };
      return new JwtIssuerAuthenticationManagerResolver(byIssuer);
    }

    /**
     * Un {@code @PreAuthorize} sin argumentos decide antes de leer el cuerpo de la solicitud (403,
     * no 400).
     */
    @Bean
    WebMvcConfigurer axizPreBindingAuthorization(
        ApplicationContext context,
        ObjectProvider<MethodSecurityExpressionHandler> expressionHandlers) {
      var manager = new PreAuthorizeAuthorizationManager();
      manager.setExpressionHandler(expressionHandler(context, expressionHandlers));
      manager.setApplicationContext(context);
      var interceptor = new PreBindingAuthorizationInterceptor(manager);
      return new WebMvcConfigurer() {
        @Override
        public void addInterceptors(InterceptorRegistry registry) {
          registry.addInterceptor(interceptor).order(Ordered.HIGHEST_PRECEDENCE);
        }
      };
    }

    @Bean
    @ConditionalOnMissingBean(RequestRejectedHandler.class)
    RequestRejectedHandler axizRequestRejectedHandler(
        SecurityProblems problems, ObjectProvider<ObservationRegistry> observations) {
      return new CompositeRequestRejectedHandler(
          new ObservationMarkingRequestRejectedHandler(
              observations.getIfAvailable(() -> ObservationRegistry.NOOP)),
          new MalformedRequestHandler(problems));
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    SecurityFilterChain axizSecurityFilterChain(
        HttpSecurity http,
        ManagementWebProperties env,
        AxizSecurityProperties p,
        AuthenticationManagerResolver<HttpServletRequest> resolver,
        SecurityProblems problems,
        ObjectProvider<RateLimiter> limiter)
        throws Exception {
      String actuator = actuatorBase(env);
      ProblemAuthenticationEntryPoint handlers = new ProblemAuthenticationEntryPoint(problems);
      http.csrf(AbstractHttpConfigurer::disable)
          .httpBasic(AbstractHttpConfigurer::disable)
          .formLogin(AbstractHttpConfigurer::disable)
          .logout(AbstractHttpConfigurer::disable)
          .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
          .headers(
              h ->
                  h.contentSecurityPolicy(c -> c.policyDirectives(CSP))
                      .crossOriginResourcePolicy(
                          r ->
                              r.policy(
                                  CrossOriginResourcePolicyHeaderWriter.CrossOriginResourcePolicy
                                      .SAME_ORIGIN))
                      .referrerPolicy(
                          r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
          .authorizeHttpRequests(
              a -> {
                a.requestMatchers(actuator + "/health", actuator + "/health/**").permitAll();
                List<String> anonymous = p.anonymousPaths(actuator);
                if (!anonymous.isEmpty()) {
                  a.requestMatchers(anonymous.toArray(String[]::new)).permitAll();
                }
                a.requestMatchers(actuator + "/**").hasAuthority(p.actuatorAuthority());
                for (var rule : p.authorization().rules()) {
                  var manager =
                      (AuthorizationManager<RequestAuthorizationContext>)
                          (authentication, request) ->
                              new AuthorizationDecision(
                                  hasAuthorities(authentication.get(), rule.authorities()));
                  if (rule.methods().isEmpty())
                    a.requestMatchers(rule.paths().toArray(String[]::new)).access(manager);
                  else
                    for (String method : rule.methods())
                      a.requestMatchers(
                              HttpMethod.valueOf(method), rule.paths().toArray(String[]::new))
                          .access(manager);
                }
                a.anyRequest().authenticated();
              })
          .oauth2ResourceServer(
              o ->
                  o.authenticationManagerResolver(resolver)
                      .authenticationEntryPoint(handlers)
                      .accessDeniedHandler(handlers))
          .exceptionHandling(
              e -> e.authenticationEntryPoint(handlers).accessDeniedHandler(handlers))
          .addFilterAfter(new CallerContextFilter(), BearerTokenAuthenticationFilter.class);
      RateLimiter rl = limiter.getIfAvailable();
      if (p.rateLimit().enabled() && rl != null) {
        http.addFilterAfter(
            new RateLimitFilter(rl, new RateLimitRules(p.rateLimit().rules()), problems),
            AuthorizationFilter.class);
      }
      return new VerifiedServletSecurityChain(http.build());
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
  @ConditionalOnClass(name = "org.springframework.security.web.server.SecurityWebFilterChain")
  @EnableWebFluxSecurity
  @EnableReactiveMethodSecurity
  static class ReactiveConfiguration {
    @Bean(destroyMethod = "dispose", defaultCandidate = false)
    @ConditionalOnMissingBean(name = "axizSecurityRenderingScheduler")
    Scheduler axizSecurityRenderingScheduler() {
      return Schedulers.newBoundedElastic(4, 64, "axiz-security-render", 60, true);
    }

    @Bean
    ApplicationListener<ApplicationReadyEvent> axizReactiveAuthorizationCoverage(
        ApplicationContext context,
        AxizSecurityProperties properties,
        ManagementWebProperties environment) {
      return event -> {
        if (event.getApplicationContext() != context) return;
        var mappings =
            context
                .getBeanProvider(
                    org.springframework.web.reactive.result.method.annotation
                        .RequestMappingHandlerMapping.class)
                .orderedStream()
                .flatMap(mapping -> mapping.getHandlerMethods().entrySet().stream())
                .map(
                    entry ->
                        new HttpAuthorizationCoverage.Endpoint(
                            entry.getValue(),
                            entry.getKey().getPatternsCondition().getPatterns().stream()
                                .map(PathPattern::getPatternString)
                                .collect(Collectors.toSet()),
                            entry.getKey().getMethodsCondition().getMethods().stream()
                                .map(Enum::name)
                                .collect(Collectors.toSet())))
                .toList();
        var chains = context.getBeanProvider(SecurityWebFilterChain.class).orderedStream().toList();
        boolean effective =
            chains.size() == 1 && chains.getFirst() instanceof VerifiedReactiveSecurityChain;
        HttpAuthorizationCoverage.verify(
            context, properties, mappings, true, effective, actuatorBase(environment));
      };
    }

    @Bean
    @ConditionalOnMissingBean
    JwtIssuerReactiveAuthenticationManagerResolver axizReactiveAuthenticationManagerResolver(
        TrustedIssuerDecoders decoders, AxizJwtConverter converter) {
      return new JwtIssuerReactiveAuthenticationManagerResolver(
          issuer -> {
            ReactiveJwtDecoder decoder = decoders.reactive(issuer);
            if (decoder == null) {
              return Mono.empty();
            }
            JwtReactiveAuthenticationManager manager =
                new JwtReactiveAuthenticationManager(decoder);
            manager.setJwtAuthenticationConverter(
                new ReactiveJwtAuthenticationConverterAdapter(converter::convert));
            return Mono.<ReactiveAuthenticationManager>just(manager);
          });
    }

    /**
     * Un {@code @PreAuthorize} sin argumentos decide antes de leer el cuerpo de la solicitud (403,
     * no 400).
     */
    @Bean
    PreBindingAuthorizationWebFilter axizPreBindingAuthorizationWebFilter(
        ApplicationContext context,
        ObjectProvider<MethodSecurityExpressionHandler> expressionHandlers) {
      var manager =
          new PreAuthorizeReactiveAuthorizationManager(
              expressionHandler(context, expressionHandlers));
      manager.setApplicationContext(context);
      return new PreBindingAuthorizationWebFilter(
          () ->
              context.getBean(
                  "requestMappingHandlerMapping",
                  org.springframework.web.reactive.result.method.annotation
                      .RequestMappingHandlerMapping.class),
          manager);
    }

    @Bean
    @ConditionalOnMissingBean(SecurityWebFilterChain.class)
    SecurityWebFilterChain axizSecurityWebFilterChain(
        ServerHttpSecurity http,
        ManagementWebProperties env,
        AxizSecurityProperties p,
        JwtIssuerReactiveAuthenticationManagerResolver resolver,
        SecurityProblems problems,
        ObjectProvider<AsyncRateLimiter> limiter,
        @Qualifier("axizSecurityRenderingScheduler") Scheduler scheduler) {
      String actuator = actuatorBase(env);
      ReactiveProblemHandlers handlers = new ReactiveProblemHandlers(problems, scheduler);
      http.csrf(ServerHttpSecurity.CsrfSpec::disable)
          .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
          .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
          .logout(ServerHttpSecurity.LogoutSpec::disable)
          .headers(
              h ->
                  h.contentSecurityPolicy(c -> c.policyDirectives(CSP))
                      .crossOriginResourcePolicy(
                          r ->
                              r.policy(
                                  CrossOriginResourcePolicyServerHttpHeadersWriter
                                      .CrossOriginResourcePolicy.SAME_ORIGIN))
                      .referrerPolicy(
                          r ->
                              r.policy(
                                  ReferrerPolicyServerHttpHeadersWriter.ReferrerPolicy
                                      .NO_REFERRER)))
          .authorizeExchange(
              a -> {
                a.pathMatchers(actuator + "/health", actuator + "/health/**").permitAll();
                List<String> anonymous = p.anonymousPaths(actuator);
                if (!anonymous.isEmpty()) {
                  a.pathMatchers(anonymous.toArray(String[]::new)).permitAll();
                }
                a.pathMatchers(actuator + "/**").hasAuthority(p.actuatorAuthority());
                for (var rule : p.authorization().rules()) {
                  var manager =
                      (ReactiveAuthorizationManager<AuthorizationContext>)
                          (authentication, request) ->
                              authentication
                                  .map(
                                      value ->
                                          (AuthorizationResult)
                                              new AuthorizationDecision(
                                                  hasAuthorities(value, rule.authorities())))
                                  .defaultIfEmpty(new AuthorizationDecision(false));
                  if (rule.methods().isEmpty())
                    a.pathMatchers(rule.paths().toArray(String[]::new)).access(manager);
                  else
                    for (String method : rule.methods())
                      a.pathMatchers(
                              HttpMethod.valueOf(method), rule.paths().toArray(String[]::new))
                          .access(manager);
                }
                a.anyExchange().authenticated();
              })
          .oauth2ResourceServer(
              o ->
                  o.authenticationManagerResolver(resolver)
                      .authenticationEntryPoint(handlers)
                      .accessDeniedHandler(handlers))
          .exceptionHandling(
              e -> e.authenticationEntryPoint(handlers).accessDeniedHandler(handlers))
          .addFilterAfter(new CallerContextWebFilter(), SecurityWebFiltersOrder.AUTHENTICATION);
      AsyncRateLimiter rl = limiter.getIfAvailable();
      if (p.rateLimit().enabled() && rl != null) {
        http.addFilterAfter(
            new RateLimitWebFilter(
                rl, new RateLimitRules(p.rateLimit().rules()), problems, scheduler),
            SecurityWebFiltersOrder.AUTHORIZATION);
      }
      return new VerifiedReactiveSecurityChain(http.build());
    }
  }

  /** El manejador de expresiones de seguridad de métodos de la aplicación, o el de por defecto. */
  static MethodSecurityExpressionHandler expressionHandler(
      ApplicationContext context, ObjectProvider<MethodSecurityExpressionHandler> handlers) {
    return handlers.getIfAvailable(
        () -> {
          var handler = new DefaultMethodSecurityExpressionHandler();
          handler.setApplicationContext(context);
          return handler;
        });
  }
}

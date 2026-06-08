package com.simform.otel.common.config;

import com.simform.otel.common.aspect.TracingAspect;
import io.opentelemetry.api.OpenTelemetry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * Registers the {@link TracingAspect} for any application that has {@code otel-common}
 * on its classpath. Discovered automatically through
 * {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} —
 * no {@code @Import} or {@code @ComponentScan} needed in the service.
 *
 * <p>Ordering matters: the {@link OpenTelemetry} bean is itself created by the
 * {@code opentelemetry-spring-boot-starter}'s auto-configuration. {@code @AutoConfigureAfter}
 * guarantees this class runs <em>after</em> that bean is registered, so the aspect can
 * inject it. (Relying on {@code @ConditionalOnBean} here without the ordering hint is the
 * classic trap: the condition is evaluated before the starter has defined the bean, the
 * aspect is silently skipped, and {@code @Traced} produces no spans.)
 *
 * <p>{@code @ConditionalOnClass} keeps the library safe to include in modules that do not
 * use OpenTelemetry at all.
 */
@AutoConfiguration
@AutoConfigureAfter(name = "io.opentelemetry.instrumentation.spring.autoconfigure.OpenTelemetryAutoConfiguration")
@EnableAspectJAutoProxy
@ConditionalOnClass(OpenTelemetry.class)
public class OtelCommonAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TracingAspect tracingAspect(OpenTelemetry openTelemetry) {
        return new TracingAspect(openTelemetry);
    }
}

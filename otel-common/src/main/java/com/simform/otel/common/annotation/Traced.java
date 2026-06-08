package com.simform.otel.common.annotation;

import io.opentelemetry.api.trace.SpanKind;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method whose execution should be wrapped in an OpenTelemetry span.
 *
 * <p>The {@code TracingAspect} intercepts every annotated method, starts a span,
 * makes it the current span for the calling thread, records any thrown exception,
 * and ends the span — so business code never touches span lifecycle boilerplate.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Traced {

    /** Span name. Defaults to {@code ClassName.methodName} when left empty. */
    String value() default "";

    /** OpenTelemetry span kind. Defaults to {@link SpanKind#INTERNAL}. */
    SpanKind kind() default SpanKind.INTERNAL;
}

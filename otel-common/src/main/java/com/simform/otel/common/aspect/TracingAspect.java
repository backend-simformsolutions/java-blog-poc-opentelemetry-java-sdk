package com.simform.otel.common.aspect;

import com.simform.otel.common.annotation.Traced;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;

/**
 * Wraps every {@link Traced}-annotated method in an OpenTelemetry span.
 *
 * <p>The advice owns the full span lifecycle: it builds the span, makes it current
 * (so {@code Span.current()} inside the method body returns it), records any thrown
 * exception with {@code ERROR} status, and always ends the span. Business code is
 * left with nothing but business logic.
 */
@Aspect
public class TracingAspect {

    private final OpenTelemetry openTelemetry;

    public TracingAspect(OpenTelemetry openTelemetry) {
        this.openTelemetry = openTelemetry;
    }

    @Around("@annotation(traced)")
    public Object traceMethod(ProceedingJoinPoint pjp, Traced traced) throws Throwable {
        String spanName = resolveSpanName(pjp, traced);
        Tracer tracer = openTelemetry.getTracer(pjp.getTarget().getClass().getName());

        Span span = tracer.spanBuilder(spanName)
                .setSpanKind(traced.kind())
                .startSpan();

        // makeCurrent() attaches the span to the thread-local context. Anything that
        // reads Context.current() afterwards — Span.current(), an outbound HTTP
        // propagator, the next @Traced method — sees this span as the parent.
        try (Scope scope = span.makeCurrent()) {
            return pjp.proceed();
        } catch (Throwable t) {
            span.recordException(t);
            span.setStatus(StatusCode.ERROR, t.getMessage());
            throw t;
        } finally {
            span.end();
        }
    }

    private String resolveSpanName(ProceedingJoinPoint pjp, Traced traced) {
        if (!traced.value().isEmpty()) {
            return traced.value();
        }
        String className = pjp.getTarget().getClass().getSimpleName();
        String methodName = ((MethodSignature) pjp.getSignature()).getMethod().getName();
        return className + "." + methodName;
    }
}

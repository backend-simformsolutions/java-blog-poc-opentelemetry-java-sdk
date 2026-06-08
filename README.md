# java-blog-poc-opentelemetry-java-sdk

Companion repository for the blog **OpenTelemetry Java SDK — Standardized Tracing & Metrics**.

Two small Spring Boot services (`order-service`, `inventory-service`) instrumented with the
OpenTelemetry Java SDK. Traces and metrics flow over OTLP gRPC into a local OpenTelemetry
Collector, which fans them out to **Jaeger** (traces) and **Prometheus + Grafana** (metrics).

A shared `otel-common` library provides a single `@Traced` annotation and an AOP aspect that
handles span lifecycle for every service — no boilerplate in business code.

> **The point of this demo is context propagation.** A `POST /api/orders` request produces a
> single distributed trace whose `trace_id` is **identical across both services**, rendered as
> one five-span waterfall in Jaeger. See [How trace context crosses the wire](#how-trace-context-crosses-the-wire).

---

## Versions

| Component | Version | Notes |
|---|---|---|
| Spring Boot | 3.4.1 | |
| JDK | **17** | Build/run on JDK 17–23. Spring AOP (CGLIB) is not reliable on JDK 24/25, which breaks the `@Traced` aspect. |
| OpenTelemetry Instrumentation BOM | 2.11.0 | pins the Spring Boot starter + stable artifacts |
| OpenTelemetry Instrumentation BOM (alpha) | 2.11.0-alpha | pins library instrumentations not yet in the stable BOM (`opentelemetry-logback-mdc-1.0`) |
| OpenTelemetry API / SDK | 1.45.0 | managed transitively by the BOM |
| OpenTelemetry Collector (contrib) | 0.116.1 | |
| Jaeger (all-in-one) | 1.62.0 | OTLP receiver enabled |
| Prometheus | v3.0.1 | |
| Grafana | 11.4.0 | |

## Architecture

```
+----------------+   HTTP + W3C traceparent   +-------------------+
|  order-service | -------------------------> | inventory-service |
|   (port 8080)  |                            |    (port 8081)    |
+--------+-------+                            +---------+---------+
         |                                              |
         |  OTLP gRPC :4317                             |  OTLP gRPC :4317
         v                                              v
                    +-------------------------+
                    | OpenTelemetry Collector |
                    +-----+-------------+-----+
                  traces  |             |  metrics (:8889 scrape)
                          v             v
                    +-----------+   +---------------+
                    |  Jaeger   |   |  Prometheus   |
                    | (UI 16686)|   |  (UI :9090)   |
                    +-----------+   +-------+-------+
                                            |
                                            v
                                       +---------+
                                       | Grafana |
                                       | (:3000) |
                                       +---------+
```

## Prerequisites

- JDK 17 (a 17–23 JDK; **not** 24/25 — see the version table above)
- Maven 3.9+
- Docker + Docker Compose v2

## Quickstart

```bash
# 1. Start the observability backend (Collector + Jaeger + Prometheus + Grafana)
cd docker
docker compose up -d
cd ..

# 2. Build all modules with a JDK 17 toolchain
#    (example: export JAVA_HOME to a Corretto/Temurin 17 install first)
mvn clean package -DskipTests

# 3. Run inventory-service (terminal A) — start this first; order-service calls it
java -jar inventory-service/target/inventory-service.jar
#    or: cd inventory-service && mvn spring-boot:run

# 4. Run order-service (terminal B)
java -jar order-service/target/order-service.jar
#    or: cd order-service && mvn spring-boot:run

# 5. Generate traffic (terminal C)
curl -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"sku":"SKU-001","quantity":2}'
```

> If `mvn` runs on JDK 24/25 by default, point it at a 17 JDK for this build, e.g.
> `JAVA_HOME=$(/usr/libexec/java_home -v 17) mvn clean package -DskipTests` (macOS).

## Example traffic

```bash
# Happy path — reserves inventory, returns 200 CREATED
curl -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"sku":"SKU-001","quantity":2}'

# Out-of-stock path — any SKU starting with "OOS-" fails the reservation.
# inventory-service marks its span ERROR; order-service throws and returns 500.
curl -i -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"sku":"OOS-999","quantity":1}'

# Lookup (single service, no downstream call)
curl http://localhost:8080/api/orders/any-id
```

## What to look at

| URL | What you see |
|---|---|
| [http://localhost:16686](http://localhost:16686) | **Jaeger.** Service = `order-service` → **Find Traces**. A happy-path trace is a five-span waterfall (below). The out-of-stock trace has a red error badge; the `InventoryService.reserve` span shows `otel.status_code=ERROR`, and `OrderService.createOrder` carries the recorded `IllegalStateException`. |
| [http://localhost:9090](http://localhost:9090) | **Prometheus.** Try `rate(orders_created_total[1m])` for throughput by SKU, or `histogram_quantile(0.95, sum by (le) (rate(orders_processing_duration_milliseconds_bucket[5m])))` for p95 latency. |
| [http://localhost:3000](http://localhost:3000) | **Grafana** (`admin` / `admin`). Prometheus is pre-provisioned as a data source — add a Time series panel with the PromQL above. |
| [http://localhost:8889/metrics](http://localhost:8889/metrics) | The Collector's Prometheus exporter — the raw metric text Prometheus scrapes. Verify a custom metric arrived here before expecting it in Prometheus. |
| [http://localhost:8888/metrics](http://localhost:8888/metrics) | The Collector's own internal telemetry (spans/metrics received, exported, refused). |

### The trace you get

```
POST /api/orders               order-service     SERVER     ← auto-instrumented HTTP span
  OrderService.createOrder     order-service     INTERNAL   ← @Traced (otel-common)
    InventoryClient.reserve    order-service     CLIENT     ← @Traced(kind = CLIENT)
      POST /api/inventory/reserve   inventory-service  SERVER     ← joined via traceparent header
        InventoryService.reserve    inventory-service  INTERNAL   ← @Traced
```

All five spans share one `trace_id`. The two HTTP spans are created automatically by the
starter; the three `INTERNAL`/`CLIENT` spans come from `@Traced` in `otel-common`.

### Log correlation

Both services print `trace_id` / `span_id` on every line (populated in the Logback MDC by
`opentelemetry-logback-mdc-1.0`). The same request, across two processes:

```
# order-service
INFO  c.s.o.o.controller.OrderController [trace_id=c328832f27a87a8e31c7e4ca6af90636 span_id=a28ce76477a38cac] - Received createOrder request: sku=SKU-001 qty=2
INFO  c.s.otel.order.service.OrderService [trace_id=c328832f27a87a8e31c7e4ca6af90636 span_id=112254d7fb046758] - Calling inventory-service to reserve: sku=SKU-001 qty=2

# inventory-service (different process, SAME trace_id)
INFO  c.s.o.i.c.InventoryController [trace_id=c328832f27a87a8e31c7e4ca6af90636 span_id=e3cd...] - Received reserve request: sku=SKU-001 qty=2
INFO  c.s.o.i.service.InventoryService [trace_id=c328832f27a87a8e31c7e4ca6af90636 span_id=f9e5...] - Inventory reserved: sku=SKU-001 qty=2
```

`grep trace_id=c328832f27a87a8e31c7e4ca6af90636` across both logs reconstructs the whole request.

## How trace context crosses the wire

This is the mechanism the demo exists to show, and the one thing that is easy to get wrong.

**Receiving side (inventory-service): automatic.** The starter's Spring MVC instrumentation
reads the incoming `traceparent` header on `POST /api/inventory/reserve` and starts its server
span as a child of the caller's span. No code required.

**Sending side (order-service): explicit, in `InventoryClient`.** A common mistake is to assume
any `RestClient`/`RestTemplate` is auto-instrumented. It is **not** unless the HTTP client is the
Spring-managed, instrumented bean. A client built from a bare `RestClient.builder()` sends **no**
`traceparent`, the downstream service starts a brand-new trace, and the waterfall silently splits
into two unrelated traces.

To make propagation deterministic, `InventoryClient` injects the context itself with the
OpenTelemetry `TextMapPropagator`:

```java
private static final TextMapSetter<HttpHeaders> SETTER = HttpHeaders::set;

this.propagator = openTelemetry.getPropagators().getTextMapPropagator();
this.restClient = RestClient.builder()
        .baseUrl(baseUrl)
        .requestInterceptor((request, body, execution) -> {
            // write traceparent (and baggage) into the outgoing headers
            propagator.inject(Context.current(), request.getHeaders(), SETTER);
            return execution.execute(request, body);
        })
        .build();
```

Because `InventoryClient.reserve` is `@Traced(kind = CLIENT)`, the active context at injection
time is the CLIENT span — so inventory-service's server span attaches directly beneath it.

## How `otel-common` works

`otel-common` is a plain Maven JAR (not a Spring Boot app). It ships three things:

- **`@Traced`** — a method annotation declaring span name and `SpanKind`.
- **`TracingAspect`** — an `@Around` advice that starts a span, makes it current, records any
  thrown exception with `ERROR` status, and ends it in a `finally`. Business code keeps only
  business logic and enriches the span via `Span.current()`.
- **`OtelCommonAutoConfiguration`** — registered via
  `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, so any
  service with `otel-common` on its classpath gets the aspect automatically.

```java
@Traced("OrderService.createOrder")
public OrderResponse createOrder(OrderRequest request) {
    Span span = Span.current();                 // the span the aspect just started
    span.setAttribute("order.sku", request.sku());
    span.addEvent("reserving-inventory");
    // ... business logic; the aspect ends the span and records exceptions for us
}
```

### Auto-configuration ordering — the subtle bug

The aspect needs the `OpenTelemetry` bean, which the
`opentelemetry-spring-boot-starter` creates in **its own** auto-configuration. If
`OtelCommonAutoConfiguration` guards the aspect with `@ConditionalOnBean(OpenTelemetry.class)`
**without** ordering itself after the starter, the condition is evaluated before that bean
exists, the aspect is silently skipped, and `@Traced` produces **no spans** — you get only the
two auto HTTP spans and no `OrderService.createOrder` child. The fix is an explicit ordering hint:

```java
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
```

## Custom metrics

Instruments are built in each service from the injected `OpenTelemetry` bean (they carry
business-specific names, so they stay in the service, not in `otel-common`). The Collector's
Prometheus exporter renames them per Prometheus conventions:

| Instrument (code) | Type | Unit | Exposed in Prometheus | Labels |
|---|---|---|---|---|
| `orders.created` | LongCounter | 1 | `orders_created_total` | `order_sku` |
| `orders.processing.duration` | DoubleHistogram | ms | `orders_processing_duration_milliseconds_{bucket,sum,count}` | `order_sku` |
| `inventory.reservations` | LongCounter | 1 | `inventory_reservations_total` | `inventory_sku`, `inventory_reserved` |

Every series also carries `job="simform/<service-name>"` (from `service.namespace` +
`service.name`) and a per-process `instance` id.

```promql
# Order throughput by SKU
rate(orders_created_total[1m])

# p95 order processing latency (ms)
histogram_quantile(0.95, sum by (le) (rate(orders_processing_duration_milliseconds_bucket[5m])))

# Inventory reservation success ratio
sum(rate(inventory_reservations_total{inventory_reserved="true"}[5m]))
  / sum(rate(inventory_reservations_total[5m]))
```

## Configuration

Each service is configured entirely through `application.yml`; the starter reads the `otel.*`
properties and assembles the `OpenTelemetry` bean. Key settings:

```yaml
otel:
  service:
    name: order-service
  resource:
    attributes:
      "[service.namespace]": simform          # bracket form preserves the dotted key
      "[service.version]": 1.0.0
      "[deployment.environment]": local
  propagators: tracecontext,baggage           # W3C Trace Context on the wire
  traces:
    exporter: otlp
    sampler: always_on                         # demo: sample every trace (prod: parentbased_traceidratio)
  metrics:
    exporter: otlp
  logs:
    exporter: none                             # logs are correlated via MDC, not exported over OTLP
  exporter:
    otlp:
      endpoint: http://localhost:4317
      protocol: grpc
  metric:
    export:
      interval: 5000                           # ms — short so metrics appear quickly in the demo
```

### Optional: programmatic SDK config (`manual-otel` profile)

`order-service` ships `OpenTelemetryConfig` behind the `manual-otel` profile. It builds the same
`OpenTelemetry` bean by hand (`SdkTracerProvider`, `SdkMeterProvider`, OTLP exporters, W3C
propagator) for when you need fine-grained control. The starter's bean is
`@ConditionalOnMissingBean`, so it steps aside when this one is present.

```bash
SPRING_PROFILES_ACTIVE=manual-otel mvn -pl order-service spring-boot:run
```

## Project layout

```
java-blog-poc-opentelemetry-java-sdk/
├── pom.xml                       # parent: pins OTel instrumentation BOM (+ alpha BOM)
├── BLOG.md                       # the published blog (Markdown source)
├── README.md
├── LICENSE
├── docker/
│   ├── docker-compose.yml        # Collector + Jaeger + Prometheus + Grafana
│   ├── otel-collector-config.yaml
│   ├── prometheus.yml
│   └── grafana/provisioning/datasources/datasource.yml
├── otel-common/                  # shared instrumentation library (plain JAR)
│   └── src/main/java/com/simform/otel/common/
│       ├── annotation/Traced.java
│       ├── aspect/TracingAspect.java
│       └── config/OtelCommonAutoConfiguration.java
│   └── src/main/resources/META-INF/spring/...AutoConfiguration.imports
├── order-service/                # port 8080 — entry point, calls inventory-service
│   └── src/main/java/com/simform/otel/order/
│       ├── controller/OrderController.java
│       ├── service/OrderService.java        # @Traced + Span.current() + custom metrics
│       ├── service/InventoryClient.java     # explicit W3C context propagation
│       └── config/OpenTelemetryConfig.java  # manual-otel profile (optional)
└── inventory-service/            # port 8081 — reserves stock
    └── src/main/java/com/simform/otel/inventory/
        ├── controller/InventoryController.java
        └── service/InventoryService.java    # @Traced + manual ERROR status for OOS
```

## Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| No traces in Jaeger | Collector not reachable on `localhost:4317` | `docker compose ps` — confirm `otel-collector` is `Up` |
| `Connection refused` on startup | Service started before the Collector was healthy | Wait ~10s after `docker compose up -d`, then start the services |
| Trace splits into two (no shared `trace_id`) | Outbound client not propagating `traceparent` | Use the explicit propagator injection in `InventoryClient` (not a bare `RestClient`) |
| Only 2 spans; no `@Traced` children | Aspect not registered (auto-config ordering) | Ensure `@AutoConfigureAfter(...OpenTelemetryAutoConfiguration)` on `OtelCommonAutoConfiguration` |
| `@Traced` works in tests but not at runtime on JDK 24/25 | Spring AOP/CGLIB unsupported on that JDK | Build/run on JDK 17–23 |
| `orders_created_total` missing in Prometheus | Metric not emitted yet / export interval | Hit `POST /api/orders` once; metrics appear within ~5–10s |
| Ports already in use | Conflict on 3000/9090/4317/4318/8888/8889/16686/8080/8081 | Stop the conflicting process or remap in compose / `application.yml` |

## Stopping the stack

```bash
cd docker
docker compose down -v
```

## License

MIT — see [LICENSE](LICENSE).

## Blog

Full write-up: [BLOG.md](BLOG.md).

# Módulo 12 · Hands-on: Observabilidad con Spring Boot 4, OpenTelemetry, Prometheus y Grafana

Una API de cafetería (`cafe-api`) que se llama a sí misma por HTTP (café → inventario) para tener **dos saltos** que observar, con métricas propias, un health indicator propio y errores aleatorios.

```
                      ┌─────────── métricas (pull) /actuator/prometheus ◄── Prometheus ──┐
 cafe-api (Spring Boot 4)                                                                 ├──► Grafana
                      └─ trazas (push, OTLP) ──► OpenTelemetry Collector ──► Tempo ──────┘
```

| Pilar | Cómo sale de la app | Dónde se ve |
|---|---|---|
| **Métricas** | Micrometer → `/actuator/prometheus` (pull). Opcional: OTLP (push) | Prometheus / Grafana |
| **Trazas** | Micrometer Tracing + OpenTelemetry → OTLP | Collector → Tempo / Grafana |
| **Logs** | stdout con `traceId` y `spanId` en cada línea (correlación) | consola (en producción: Loki) |

## Requisitos
JDK 25 · Maven 3.9+ · Docker con Compose v2.

## 1. Levantar el stack
```bash
docker compose up -d
```
- Grafana → http://localhost:3000 (acceso anónimo como Admin, solo para el curso). El dashboard **Cafe → Cafe API** y los data sources (Prometheus y Tempo) ya vienen aprovisionados.
- Prometheus → http://localhost:9090 (Status → Targets: `cafe-api` debe estar *UP* cuando corra la app)
- Alternativa todo en uno: `docker compose -f compose.lgtm.yaml up -d` (Grafana + Prometheus + Tempo + Loki + Collector en un contenedor).

## 2. Ejecutar la aplicación
```bash
mvn verify
mvn spring-boot:run
```
Con `spring-boot-docker-compose` y el Collector en `compose.yaml`, Spring Boot **autoconfigura** el destino OTLP. Si levantas el stack a mano, `application.yml` ya apunta a `http://localhost:4318/v1/traces`.

## 3. Actuator: salud, info y métricas
```bash
curl localhost:8080/actuator                         # endpoints expuestos
curl localhost:8080/actuator/health                  # con detalles (incluye "milk")
curl localhost:8080/actuator/health/liveness         # ¿está vivo? (Kubernetes/Cloud Run)
curl localhost:8080/actuator/health/readiness        # ¿puede recibir tráfico? (incluye "milk")
curl localhost:8080/actuator/info
curl localhost:8080/actuator/metrics                 # lista de métricas
curl "localhost:8080/actuator/metrics/http.server.requests"
curl localhost:8080/actuator/prometheus | head -50   # formato que lee Prometheus
```
Prueba el **health indicator propio**: vacía la leche rápido con una ráfaga (`./scripts/load.sh 15 0.1`, ~10 pedidos/s) → `readiness` pasa a `DOWN`. Rellena con `curl -X POST localhost:8080/api/milk/refill/50`. En Grafana, los paneles *Leche disponible* (gauge `milk.liters`) muestran cómo baja hasta 0 y vuelve a subir.

## 4. Generar tráfico y ver métricas
```bash
./scripts/load.sh 120        # un pedido cada 2 s: la leche aguanta los 120 s
./scripts/load.sh 60 0.1     # ráfaga de ~10 pedidos/s (la leche se acaba en ~8 s)
```
En Grafana abre el dashboard **Cafe API**: *Rate* (peticiones/s), *Errors* (5xx), *Duration* (p95) —los tres de **RED**— la métrica propia `coffee_orders_total` y, abajo, dos paneles del **cliente de inventario** (`http_client_requests_seconds`): llamadas/s por status (verás los 503) y latencia media/máxima de la dependencia. Al final, *Preparación de café por tipo* muestra cuánto tarda la observación `coffee.prepare` (media y máximo por `coffee_type`) y, a su lado, *Molienda* muestra lo mismo para `coffee.grind`: compáralos para ver qué parte del pedido se lleva el tiempo. Debajo, *Cafés en preparación* muestra el gauge `coffee.in.progress` (ahora y pico del último minuto): súbelo con una ráfaga (`./scripts/load.sh 60 0.1`). En la última fila, *Leche disponible* muestra el gauge `milk.liters` (ahora y en el tiempo).

PromQL para practicar en Prometheus (http://localhost:9090/query). Son **4 consultas independientes**: ejecuta **una por cuadro** (usa *+ Add query* para tener varias a la vez); si las pegas juntas da `parse error: unexpected identifier`.
```promql
# 1. Peticiones/s por endpoint
sum by (uri) (rate(http_server_requests_seconds_count{job="cafe-api"}[1m]))
```
```promql
# 2. Latencia p95 por endpoint
histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket{job="cafe-api"}[1m])))
```
```promql
# 3. Pedidos de café/s por tipo y resultado
sum by (type, result) (rate(coffee_orders_total[1m]))
```
```promql
# 4. Memoria heap usada de la JVM
sum(jvm_memory_used_bytes{area="heap"})
```

## 5. Trazas distribuidas
1. Haz una petición: `curl -i localhost:8080/api/coffee/latte`.
2. En Grafana → **Explore** → data source **Tempo** → *Search* (service `cafe-api`) → abre una traza.
3. Observa los *spans* (5 en total, todos con el mismo `traceId`):
   ```
   http get /api/coffee/{type}          (servidor)
   └─ coffee.prepare
      ├─ grind-beans
      └─ http get                       (cliente, RestClient)
         └─ http get /api/inventory/{type}   (servidor: el "segundo servicio")
   ```
   El salto cliente → servidor viaja en la cabecera W3C `traceparent`. Esto solo funciona porque `InventoryClient` usa el `RestClient.Builder` **autoconfigurado** (`spring-boot-starter-restclient`); un builder creado a mano o `RestClient.create()` no lleva observación y la traza se queda en 3 spans.
4. En los logs de la app cada línea trae `[cafe-api,<traceId>,<spanId>]`: copia el `traceId` y búscalo en Tempo.
5. Busca trazas con error: `{ status = error }` (TraceQL) — son las reservas de inventario que fallaron (15 %).

## 6. Instrumentación propia: qué emite la app y cómo explorarlo

### 6.1 Catálogo de señales
| Señal | Categoría | Qué simula / para qué sirve | Tipo | Dónde está en el código | Nombre en Prometheus | Etiquetas |
|---|---|---|---|---|---|---|
| `coffee.orders` | 📊 **Métrica** | **Métrica de negocio**: cuántos cafés se venden y cuántos fallan. Responde "¿cuántos lattes vendimos?" y "¿qué % de pedidos falla?" | `Counter` (solo sube) | `CoffeeService.count()` | `coffee_orders_total` | `type`, `result` (`ok`/`error`) |
| `coffee.in.progress` | 📊 **Métrica** | **Saturación**: cafés en preparación en este momento (la "cola" de la barra). Si crece sin bajar, la cafetería no da abasto | `Gauge` (sube y baja) | constructor de `CoffeeService` | `coffee_in_progress` | — |
| `coffee.prepare` | 🔭 **Observación** (métrica + traza) | **El proceso completo de preparar un café** (moler + reservar inventario + usar leche). Mide cuánto tarda cada tipo y qué parte del pedido se lleva el tiempo | `Observation` → Timer + LongTaskTimer + **span** | `CoffeeService.order()` | `coffee_prepare_seconds_{count,sum,max}`, `coffee_prepare_active_seconds_*` | `coffee_type`, `error` |
| `coffee.grind` | 🔭 **Observación** (métrica + traza) | **Un paso interno lento**: moler el grano (10–60 ms al azar). Enseña a instrumentar un método solo con una anotación | `@Observed` → Timer + LongTaskTimer + **span** `grind-beans` | `Grinder.grind()` | `coffee_grind_seconds_{count,sum,max}`, `coffee_grind_active_seconds_*` | `class`, `method`, `error` |
| `http.client.requests` | 🔭 **Observación** automática (métrica + traza) | **Dependencia externa**: la llamada al "servicio de inventario", que tarda 20–180 ms y falla el 15 % (`demo.failure-rate`). Así se ve cómo un fallo aguas abajo se convierte en error del pedido | automática (`RestClient` autoconfigurado) | `InventoryClient.reserve()` | `http_client_requests_seconds_{count,sum,max}` | `client_name`, `method`, `uri`, `status`, `outcome`, `exception` |
| `http.server.requests` | 🔭 **Observación** automática (métrica + traza) | **Métricas RED** de la API (Rate, Errors, Duration) sin escribir código | automática (Spring MVC) | — | `http_server_requests_seconds_{count,sum,bucket,max}` | `method`, `uri`, `status`, `outcome`, `exception` |
| `milk.liters` | 📊 **Métrica** | **El mismo recurso, visto como número**: litros que quedan. La salud solo dice `UP`/`DOWN`; la métrica muestra la tendencia y permite alertar **antes** de llegar a 0 | `Gauge` registrado con un `MeterBinder` | `MilkMetrics.bindTo()` | `milk_liters` | — |
| `milk` | ❤️ **Salud** (health check) | **Recurso que se agota**: 50 litros que bajan 1 por latte/cappuccino. Al llegar a 0 la app deja de estar *ready* (en Kubernetes dejaría de recibir tráfico) | `HealthIndicator` | `MilkHealthIndicator` | — (solo en `/actuator/health`) | — |

**Categorías:**
- 📊 **Métrica**: solo produce un número en Prometheus (`Counter`, `Gauge`). No aparece en Tempo.
- 🔭 **Observación**: una sola instrumentación (API `Observation` de Micrometer) que produce **métrica y span** a la vez. Puede ser propia (`Observation.createNotStarted`, `@Observed`) o automática (Spring MVC, `RestClient`).
- ❤️ **Salud**: no es métrica ni traza; es un estado `UP`/`DOWN` en `/actuator/health` que usan Kubernetes o un balanceador.

Observa la diferencia entre **un `Counter`/`Gauge` a mano** (solo métrica) y **una `Observation`** (métrica *y* span con el mismo código). La `lowCardinalityKeyValue("coffee.type", …)` aparece como etiqueta `coffee_type` en Prometheus **y** como atributo `coffee.type` en el span.

#### Dónde ver cada señal
📈 Grafana → dashboard **Cafe → Cafe API** (http://localhost:3000) · 🔎 Prometheus → http://localhost:9090/query · 🧵 Tempo → Grafana → *Explore* → **Tempo** · ⚙️ Actuator → `curl localhost:8080/actuator/...` · 📜 Logs → consola de la app.

| Señal | Dónde verlo |
|---|---|
| `coffee.orders` | 📈 Grafana: panel *Pedidos de café por tipo y resultado* · 🔎 Prometheus (6.3) · ⚙️ `/actuator/metrics/coffee.orders` |
| `coffee.in.progress` | 📈 Grafana: panel *Cafés en preparación* · 🔎 Prometheus (6.3) · ⚙️ `/actuator/metrics/coffee.in.progress` |
| `coffee.prepare` | 🧵 Tempo: span `coffee.prepare` (atributo `coffee.type`) · 📈 Grafana: panel *Preparación de café por tipo* · 🔎 Prometheus (6.3) · ⚙️ `/actuator/metrics/coffee.prepare` · 📜 Logs: `Pedido de … atendido` / `Falló el pedido` |
| `coffee.grind` | 📈 Grafana: panel *Molienda* · 🧵 Tempo: span `grind-beans` · 🔎 Prometheus: `coffee_grind_seconds_*` · ⚙️ `/actuator/metrics/coffee.grind` |
| `http.client.requests` | 📈 Grafana: paneles *Cliente de inventario* (2) · 🧵 Tempo: span `http get` (cliente) · ⚙️ `/actuator/metrics/http.client.requests` |
| `http.server.requests` | 📈 Grafana: paneles *Rate*, *Errors* y *Duration* (RED) · 🧵 Tempo: span `http get /api/coffee/{type}` y `http get /api/inventory/{type}` · ⚙️ `/actuator/metrics/http.server.requests` |
| `milk.liters` | 📈 Grafana: paneles *Leche disponible ahora* (gauge) y *Leche disponible en el tiempo* · 🔎 Prometheus: `milk_liters` · ⚙️ `/actuator/metrics/milk.liters` |
| `milk` | ⚙️ `/actuator/health` y `/actuator/health/readiness` (como estado no aparece en Grafana ni en Tempo; su valor se ve en `milk.liters`) |

Míralas sin Prometheus:
```bash
curl -s localhost:8080/actuator/prometheus | grep ^coffee_
curl -s "localhost:8080/actuator/metrics/coffee.orders?tag=result:error"
curl -s "localhost:8080/actuator/metrics/coffee.prepare?tag=coffee.type:latte"
```

### 6.2 Escenarios para provocar
| Haz esto | Respuesta | Qué mirar |
|---|---|---|
| `curl localhost:8080/api/coffee/latte` | `200` | `coffee_orders_total{result="ok"}` sube; traza con `coffee.prepare` y `grind-beans` |
| `curl localhost:8080/api/coffee/mocha` | `400` | `http_server_requests_seconds_count{status="400"}` sube, pero `coffee_orders_total` **no** (el tipo se valida antes del servicio) |
| Repite pedidos hasta que falle el inventario (15 %) | `500` con un JSON corto (`ProblemDetail`) | `coffee_orders_total{result="error"}`, `coffee_prepare_seconds_count{error="InventoryUnavailableException"}`, spans en rojo, **una** línea `WARN Falló el pedido…` (sin stack trace) |
| `./scripts/load.sh 60 0.1` (ráfaga en paralelo) | — | `coffee_in_progress` > 0 mientras dura la carga |
| ~50 lattes/cappuccinos | `200` | `readiness` pasa a `DOWN` (`"reason": "Sin leche"`); los pedidos **siguen** respondiendo: la salud y las métricas cuentan cosas distintas |
| Arranca con `--demo.failure-rate=0.5` (o `0` para no tener errores) | — | La tasa de error del dashboard sigue el valor que configures |

```bash
mvn spring-boot:run -Dspring-boot.run.arguments=--demo.failure-rate=0.5
```

### 6.3 PromQL sobre las métricas propias
Una consulta por cuadro:
```promql
# Porcentaje de pedidos con error
sum(rate(coffee_orders_total{result="error"}[1m])) / sum(rate(coffee_orders_total[1m]))
```
```promql
# Pedidos de los últimos 15 min por tipo
sum by (type) (increase(coffee_orders_total[15m]))
```
```promql
# Duración media de preparación por tipo (sum / count)
sum by (coffee_type) (rate(coffee_prepare_seconds_sum[1m])) / sum by (coffee_type) (rate(coffee_prepare_seconds_count[1m]))
```
```promql
# Peor preparación reciente por tipo
max by (coffee_type) (coffee_prepare_seconds_max)
```
```promql
# Errores de preparación agrupados por excepción
sum by (error) (rate(coffee_prepare_seconds_count{error!="none"}[5m]))
```
```promql
# Pico de cafés en paralelo en los últimos 5 min
max_over_time(coffee_in_progress[5m])
```
```promql
# Peticiones 5xx por segundo
sum(rate(http_server_requests_seconds_count{job="cafe-api", status=~"5.."}[1m]))
```
> `coffee_prepare_seconds` **no tiene buckets**, así que no admite `histogram_quantile`. Para tener un p95, añade `coffee.prepare: true` en `management.metrics.distribution.percentiles-histogram` y aparecerá `coffee_prepare_seconds_bucket`.

### 6.4 TraceQL en Tempo (Grafana → Explore → Tempo → TraceQL)
```traceql
{ name = "coffee.prepare" && span.coffee.type = "latte" }
```
```traceql
{ name = "coffee.prepare" && duration > 150ms }
```
```traceql
{ span.status = "500" }
```
```traceql
{ kind = client && span.status = "503" }
```
```traceql
{ span.uri = "/api/coffee/{type}" } >> { name = "grind-beans" && duration > 40ms }
```
La última usa el operador estructural `>>` ("descendiente de"): pedidos de café en los que **moler** tardó más de 40 ms.

### 6.5 Logs ↔ trazas
Cada pedido escribe dos líneas que llevan el mismo `traceId`:
```
INFO  [cafe-api,<traceId>,<spanId>] ... Pedido de LATTE atendido en 143 ms
WARN  [cafe-api,<traceId>,<spanId>] ... Falló el pedido de ESPRESSO: Inventario no disponible para espresso (HTTP 503)
```
Copia el `traceId` de un `WARN` y pégalo en Tempo (*Search → Trace ID*) para ver en qué paso se fue el tiempo antes del error. El formato lo define `logging.pattern.correlation` en `application.yml`.

**Un fallo = una línea de log.** `InventoryClient` convierte el 503 en `InventoryUnavailableException` (mensaje corto, sin el JSON de la respuesta) y `CoffeeExceptionHandler` la responde como `500` sin dejar que llegue a Tomcat, que imprimiría ~70 líneas de stack trace. El detalle no se pierde: el handler llama a `observation.error(e)` para que el span del servidor quede en error y `http.server.requests` conserve la etiqueta `exception`. Con observabilidad, el log solo necesita el `traceId`: la traza ya cuenta dónde falló.

## 7. Push vs pull de métricas (OTLP)
Cambia en `application.yml` `management.otlp.metrics.export.enabled: true`. Spring Boot enviará las métricas por OTLP al Collector, que las expone en `:8889` y Prometheus las scrapea (job `otel-collector`). Verás las mismas métricas por dos caminos: Micrometer es el estándar de instrumentación; OTLP es el estándar de transporte.

## 8. Qué hay de nuevo en Spring Boot 4 (lo que usa este proyecto)
- `spring-boot-starter-opentelemetry`: SDK de OpenTelemetry + exportador OTLP + puente Micrometer, en una sola dependencia.
- Docker Compose reconoce `otel/opentelemetry-collector-contrib` y `grafana/otel-lgtm` y configura OTLP solo.
- Variables de entorno estándar de OpenTelemetry (`OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SERVICE_NAME`…) mapeadas a propiedades Spring.
- Propagación de contexto a `@Async` y a Kafka/RabbitMQ con convenciones de observación.
- Sondas `liveness`/`readiness` activas por defecto y clases de salud en `org.springframework.boot.health.contributor`.
- Micrometer 1.16+/1.17 y Micrometer Tracing 1.6+/1.7 (según la versión de Boot).

## 9. Limpieza
```bash
docker compose down -v
```

## Ideas para practicar
1. Crea una alerta en Grafana: `rate(http_server_requests_seconds_count{status=~"5.."}[1m]) > 0.5`.
2. Añade `@Timed` o `@Counted` a otro método y busca su métrica.
3. Observa la **cardinalidad**: cambia la etiqueta `type` por el id del pedido y mira cuántas series crea (¡y por qué no se debe hacer!).
4. Reduce `management.tracing.sampling.probability` a `0.1` y compara el volumen de trazas.
5. Combina con el módulo 11: activa `spring.kafka.template.observation-enabled` y sigue un mensaje de Kafka como parte de la traza.
6. Crea una alerta en Grafana sobre el gauge de la leche: `milk_liters{job="cafe-api"} < 10` durante 1 min. Compara cuándo salta la alerta y cuándo `readiness` pasa a `DOWN`.
7. Añade `.highCardinalityKeyValue("order.id", id)` a la observación `coffee.prepare`: el id aparece en el **span** pero **no** crea series en Prometheus. Compáralo con la idea 3.
8. Mide cuánta leche gasta cada pedido con un `DistributionSummary` (`milk.used`, etiqueta `type`) y grafica su media.
9. Activa el histograma de `coffee.prepare` (ver 6.3) y añade al dashboard un panel con su p95 por tipo de café.
10. Haz que `MilkStock.use()` lance una excepción cuando no quede leche y observa cómo cambian `coffee_orders_total{result="error"}`, la traza y el log.

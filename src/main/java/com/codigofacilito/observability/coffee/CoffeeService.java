package com.codigofacilito.observability.coffee;

import com.codigofacilito.observability.inventory.InventoryClient;
import com.codigofacilito.observability.milk.MilkStock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CoffeeService {

    private static final Logger log = LoggerFactory.getLogger(CoffeeService.class);

    private final InventoryClient inventory;
    private final Grinder grinder;
    private final MilkStock milk;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final AtomicInteger inProgress = new AtomicInteger();

    public CoffeeService(InventoryClient inventory, Grinder grinder, MilkStock milk,
                         MeterRegistry meters, ObservationRegistry observations) {
        this.inventory = inventory;
        this.grinder = grinder;
        this.milk = milk;
        this.meters = meters;
        this.observations = observations;

        // Gauge: valor que sube y baja (cuántos cafés se están preparando ahora)
        Gauge.builder("coffee.in.progress", inProgress, AtomicInteger::get)
                .description("Cafés en preparación")
                .register(meters);
    }

    public CoffeeOrder order(CoffeeType type) {
        inProgress.incrementAndGet();
        long start = System.nanoTime();
        try {
            // Observation = UNA instrumentación → métrica (Timer) + traza (span)
            CoffeeOrder order = Observation.createNotStarted("coffee.prepare", observations)
                    .lowCardinalityKeyValue("coffee.type", type.tag())      // va a métricas y trazas
                    .observe(() -> prepare(type));
            count(type, "ok");
            return order;
        } catch (RuntimeException e) {
            count(type, "error");
            log.warn("Falló el pedido de {}: {}", type, e.getMessage());
            throw e;
        } finally {
            inProgress.decrementAndGet();
            log.info("Pedido de {} atendido en {} ms", type, (System.nanoTime() - start) / 1_000_000);
        }
    }

    private CoffeeOrder prepare(CoffeeType type) {
        long start = System.nanoTime();
        grinder.grind();
        inventory.reserve(type);            // llamada HTTP: el contexto de la traza viaja en la cabecera traceparent
        milk.use(type);
        return new CoffeeOrder(UUID.randomUUID().toString(), type.tag(), (System.nanoTime() - start) / 1_000_000);
    }

    private void count(CoffeeType type, String result) {
        // Counter: solo sube (total de pedidos por tipo y resultado)
        Counter.builder("coffee.orders")
                .description("Pedidos de café")
                .tag("type", type.tag())
                .tag("result", result)
                .register(meters)
                .increment();
    }
}

package com.codigofacilito.observability.milk;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/**
 * Gauge de la leche que queda. Un MeterBinder es otra forma de registrar métricas:
 * Spring Boot llama a bindTo() con el MeterRegistry, sin tocar la clase de negocio (MilkStock).
 * Complementa al health indicator: la salud dice UP/DOWN, la métrica muestra la tendencia
 * y permite alertar ANTES de quedarse sin leche.
 */
@Component
public class MilkMetrics implements MeterBinder {

    private final MilkStock stock;

    public MilkMetrics(MilkStock stock) {
        this.stock = stock;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("milk.liters", stock, MilkStock::liters)
                .description("Litros de leche disponibles")
                .baseUnit("liters")
                .register(registry);
    }
}

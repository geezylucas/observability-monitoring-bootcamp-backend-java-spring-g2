package com.codigofacilito.observability.milk;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/** Health indicator propio: aparece en /actuator/health como "milk" (nombre del bean sin el sufijo). */
@Component
public class MilkHealthIndicator implements HealthIndicator {

    private final MilkStock stock;

    public MilkHealthIndicator(MilkStock stock) {
        this.stock = stock;
    }

    @Override
    public Health health() {
        int liters = stock.liters();
        if (liters <= 0) {
            return Health.down().withDetail("liters", liters).withDetail("reason", "Sin leche").build();
        }
        return Health.up().withDetail("liters", liters).build();
    }
}

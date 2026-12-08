package com.codigofacilito.observability.milk;

import com.codigofacilito.observability.coffee.CoffeeType;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

import static org.assertj.core.api.Assertions.assertThat;

class MilkHealthIndicatorTests {

    @Test
    void estaUpMientrasHayaLeche() {
        var health = new MilkHealthIndicator(new MilkStock()).health();

        assertThat(health.getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void pasaADownCuandoSeAcaba() {
        var stock = new MilkStock();
        for (int i = 0; i < 60; i++) {
            stock.use(CoffeeType.LATTE);
        }

        var health = new MilkHealthIndicator(stock).health();

        assertThat(health.getStatus()).isEqualTo(Status.DOWN);
        assertThat(health.getDetails()).containsEntry("reason", "Sin leche");
    }
}

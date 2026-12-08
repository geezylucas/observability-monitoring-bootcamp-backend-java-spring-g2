package com.codigofacilito.observability.coffee;

import com.codigofacilito.observability.inventory.InventoryClient;
import com.codigofacilito.observability.milk.MilkStock;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.core.instrument.observation.DefaultMeterObservationHandler;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;

/** Probar la instrumentación: un MeterRegistry en memoria nos deja leer las métricas. */
@ExtendWith(MockitoExtension.class)
class CoffeeServiceTests {

    @Mock InventoryClient inventory;
    @Mock Grinder grinder;

    MeterRegistry meters = new SimpleMeterRegistry();
    ObservationRegistry observations = ObservationRegistry.create();
    CoffeeService service;

    @BeforeEach
    void setUp() {
        observations.observationConfig().observationHandler(new DefaultMeterObservationHandler(meters));
        service = new CoffeeService(inventory, grinder, new MilkStock(), meters, observations);
    }

    @Test
    void cuentaElPedidoYMideLaPreparacion() {
        service.order(CoffeeType.LATTE);

        assertThat(meters.get("coffee.orders").tag("type", "latte").tag("result", "ok").counter().count()).isEqualTo(1.0);
        assertThat(meters.get("coffee.prepare").tag("coffee.type", "latte").timer().count()).isEqualTo(1L);
    }

    @Test
    void cuentaLosErrores() {
        doThrow(new IllegalStateException("inventario caído")).when(inventory).reserve(CoffeeType.ESPRESSO);

        assertThatThrownBy(() -> service.order(CoffeeType.ESPRESSO)).isInstanceOf(IllegalStateException.class);

        assertThat(meters.get("coffee.orders").tag("result", "error").counter().count()).isEqualTo(1.0);
    }
}

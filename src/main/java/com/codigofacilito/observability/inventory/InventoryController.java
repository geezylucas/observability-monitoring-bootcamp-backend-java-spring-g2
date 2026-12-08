package com.codigofacilito.observability.inventory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/** "Segundo servicio": lento a veces y con errores aleatorios, para tener qué observar. */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private final double failureRate;

    public InventoryController(@Value("${demo.failure-rate:0.1}") double failureRate) {
        this.failureRate = failureRate;
    }

    @GetMapping("/{type}")
    public Map<String, String> reserve(@PathVariable String type) throws InterruptedException {
        Thread.sleep(ThreadLocalRandom.current().nextInt(20, 180));
        if (ThreadLocalRandom.current().nextDouble() < failureRate) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventario no disponible");
        }
        return Map.of("type", type, "reserved", "true");
    }
}

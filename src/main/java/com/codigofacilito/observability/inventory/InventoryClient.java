package com.codigofacilito.observability.inventory;

import com.codigofacilito.observability.coffee.CoffeeType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * IMPORTANTE: se construye a partir del RestClient.Builder INYECTADO (no con RestClient.create()),
 * porque solo ese builder trae la instrumentación: métrica http.client.requests y propagación
 * de la cabecera W3C "traceparent" hacia el otro servicio.
 */
@Component
public class InventoryClient {

    private final RestClient http;

    public InventoryClient(RestClient.Builder builder, @Value("${demo.inventory-url}") String baseUrl) {
        this.http = builder.baseUrl(baseUrl).build();
    }

    public void reserve(CoffeeType type) {
        http.get().uri("/api/inventory/{type}", type.tag())
                .retrieve()
                // Convierte cualquier 4xx/5xx en una excepción con mensaje corto (sin el cuerpo JSON)
                .onStatus(HttpStatusCode::isError, (request, response) -> {
                    throw new InventoryUnavailableException(type, response.getStatusCode());
                })
                .toBodilessEntity();
    }
}

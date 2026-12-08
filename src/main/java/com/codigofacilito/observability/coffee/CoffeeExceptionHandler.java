package com.codigofacilito.observability.coffee;

import com.codigofacilito.observability.inventory.InventoryUnavailableException;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maneja el fallo del inventario para que no llegue sin capturar hasta Tomcat, que lo
 * registraría como ERROR con el stack trace completo (~70 líneas por pedido fallido).
 * No vuelve a loguear: CoffeeService ya deja una línea WARN con el traceId; el detalle
 * está en la traza (Tempo) y en las métricas.
 *
 * Al manejar la excepción, Spring ya no la ve: hay que avisar a la observación HTTP en curso
 * (observation.error) para que http.server.requests conserve la etiqueta exception y el span
 * del servidor quede en estado de error en Tempo.
 */
@RestControllerAdvice
class CoffeeExceptionHandler {

    private final ObservationRegistry observations;

    // ObjectProvider: en un @WebMvcTest no hay ObservationRegistry, y entonces se usa uno vacío (NOOP)
    CoffeeExceptionHandler(ObjectProvider<ObservationRegistry> observations) {
        this.observations = observations.getIfAvailable(() -> ObservationRegistry.NOOP);
    }

    @ExceptionHandler(InventoryUnavailableException.class)
    ProblemDetail inventoryUnavailable(InventoryUnavailableException e) {
        Observation current = observations.getCurrentObservation();   // la de http.server.requests
        if (current != null) {
            current.error(e);
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
    }
}

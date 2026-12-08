package com.codigofacilito.observability.inventory;

import com.codigofacilito.observability.coffee.CoffeeType;
import org.springframework.http.HttpStatusCode;

/**
 * Error de negocio con un mensaje corto. Sustituye a HttpServerErrorException, cuyo mensaje
 * incluye el cuerpo JSON completo de la respuesta y ensucia el log.
 */
public class InventoryUnavailableException extends RuntimeException {

    public InventoryUnavailableException(CoffeeType type, HttpStatusCode status) {
        super("Inventario no disponible para " + type.tag() + " (HTTP " + status.value() + ")");
    }
}

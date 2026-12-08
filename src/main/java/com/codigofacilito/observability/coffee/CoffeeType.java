package com.codigofacilito.observability.coffee;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;

/**
 * Valores acotados = etiquetas de BAJA cardinalidad. Nunca uses como etiqueta de una métrica
 * algo ilimitado (id de usuario, URL completa...): cada valor distinto crea una serie nueva.
 */
public enum CoffeeType {
    ESPRESSO, LATTE, CAPPUCCINO;

    public static CoffeeType from(String text) {
        try {
            return valueOf(text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de café desconocido: " + text);
        }
    }

    public String tag() {
        return name().toLowerCase(Locale.ROOT);
    }
}

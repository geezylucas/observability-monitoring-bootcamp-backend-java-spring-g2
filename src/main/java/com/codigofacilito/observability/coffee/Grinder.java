package com.codigofacilito.observability.coffee;

import io.micrometer.observation.annotation.Observed;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * @Observed crea una observación (métrica + span) sin escribir código de instrumentación.
 */
@Component
public class Grinder {

    @Observed(name = "coffee.grind", contextualName = "grind-beans")
    public void grind() {
        pause();
    }

    static void pause() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(10, 60));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

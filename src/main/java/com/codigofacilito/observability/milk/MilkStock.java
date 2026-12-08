package com.codigofacilito.observability.milk;

import com.codigofacilito.observability.coffee.CoffeeType;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicInteger;

@Component
public class MilkStock {

    private final AtomicInteger liters = new AtomicInteger(50);

    public void use(CoffeeType type) {
        if (type != CoffeeType.ESPRESSO) {
            liters.updateAndGet(current -> Math.max(0, current - 1));
        }
    }

    public int liters() {
        return liters.get();
    }

    public void refill(int amount) {
        liters.addAndGet(amount);
    }
}

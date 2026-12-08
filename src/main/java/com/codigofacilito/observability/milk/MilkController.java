package com.codigofacilito.observability.milk;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/milk")
public class MilkController {

    private final MilkStock stock;

    public MilkController(MilkStock stock) {
        this.stock = stock;
    }

    @PostMapping("/refill/{liters}")
    public Map<String, Integer> refill(@PathVariable int liters) {
        stock.refill(liters);
        return Map.of("liters", stock.liters());
    }
}

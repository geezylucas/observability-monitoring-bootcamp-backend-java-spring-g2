package com.codigofacilito.observability.coffee;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@WebMvcTest(CoffeeController.class)
class CoffeeControllerTests {

    @Autowired MockMvcTester mvc;
    @MockitoBean CoffeeService service;

    @Test
    void devuelveElPedido() {
        given(service.order(CoffeeType.LATTE)).willReturn(new CoffeeOrder("1", "latte", 120));

        var result = mvc.get().uri("/api/coffee/{type}", "latte").exchange();

        assertThat(result).hasStatus(HttpStatus.OK).bodyJson().extractingPath("$.type").isEqualTo("latte");
    }

    @Test
    void rechazaUnTipoDesconocido() {
        var result = mvc.get().uri("/api/coffee/{type}", "te-verde").exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }
}

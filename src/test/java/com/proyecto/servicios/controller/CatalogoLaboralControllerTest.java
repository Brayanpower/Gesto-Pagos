package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.catalogos.CatalogoOcupacionResponse;
import com.proyecto.servicios.model.catalogos.RangoSueldoResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogoLaboralControllerTest {

    private final CatalogoLaboralController controller = new CatalogoLaboralController();

    @Test
    @DisplayName("GET /catalogos/rangos-sueldo devuelve rangos desde 2,000 MXN")
    void listarRangosSueldo_desdeDosMil() {
        ResponseEntity<List<RangoSueldoResponse>> response = controller.listarRangosSueldo();
        List<RangoSueldoResponse> rangos = response.getBody();
        assertNotNull(rangos);
        assertEquals(6, rangos.size());
        assertEquals(new BigDecimal("2000.00"), rangos.get(0).getMinimo());
        assertEquals("$2,000 - $5,000 MXN", rangos.get(0).getEtiqueta());
        assertTrue(rangos.stream().anyMatch(r -> r.getEtiqueta().contains("$5,000 - $10,000")));
        assertTrue(rangos.stream().anyMatch(r -> r.getEtiqueta().contains("$10,000 - $15,000")));
    }

    @Test
    @DisplayName("GET /catalogos/ocupaciones devuelve catalogo de tipos de trabajo incluyendo Otro")
    void listarOcupaciones_contieneCatalogoCompleto() {
        ResponseEntity<List<CatalogoOcupacionResponse>> response = controller.listarOcupaciones();
        List<CatalogoOcupacionResponse> ocupaciones = response.getBody();
        assertNotNull(ocupaciones);
        assertTrue(ocupaciones.size() >= 10);
        assertTrue(ocupaciones.stream().anyMatch(o -> "Otro".equals(o.getNombre())));
    }
}

package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.catalogos.CatalogoOcupacionResponse;
import com.proyecto.servicios.model.catalogos.RangoSueldoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/catalogos")
@Tag(name = "Catálogos Laborales", description = "Catálogos de rangos de sueldo mensual y ocupaciones para onboarding")
public class CatalogoLaboralController {

    private static final List<RangoSueldoResponse> RANGOS_SUELDO = List.of(
            new RangoSueldoResponse(1, "$2,000 - $5,000 MXN", new BigDecimal("2000.00"), new BigDecimal("5000.00"), new BigDecimal("3500.00")),
            new RangoSueldoResponse(2, "$5,000 - $10,000 MXN", new BigDecimal("5000.00"), new BigDecimal("10000.00"), new BigDecimal("7500.00")),
            new RangoSueldoResponse(3, "$10,000 - $15,000 MXN", new BigDecimal("10000.00"), new BigDecimal("15000.00"), new BigDecimal("12500.00")),
            new RangoSueldoResponse(4, "$15,000 - $25,000 MXN", new BigDecimal("15000.00"), new BigDecimal("25000.00"), new BigDecimal("20000.00")),
            new RangoSueldoResponse(5, "$25,000 - $50,000 MXN", new BigDecimal("25000.00"), new BigDecimal("50000.00"), new BigDecimal("37500.00")),
            new RangoSueldoResponse(6, "Más de $50,000 MXN", new BigDecimal("50000.01"), null, new BigDecimal("60000.00"))
    );

    private static final List<CatalogoOcupacionResponse> OCUPACIONES = List.of(
            new CatalogoOcupacionResponse(1, "Empleado sector privado"),
            new CatalogoOcupacionResponse(2, "Empleado sector público / Gobierno"),
            new CatalogoOcupacionResponse(3, "Comerciante / Negocio propio"),
            new CatalogoOcupacionResponse(4, "Profesionista independiente / Freelance"),
            new CatalogoOcupacionResponse(5, "Empresario / Socio"),
            new CatalogoOcupacionResponse(6, "Ingeniería / Tecnología"),
            new CatalogoOcupacionResponse(7, "Profesional de la salud"),
            new CatalogoOcupacionResponse(8, "Docente / Investigador"),
            new CatalogoOcupacionResponse(9, "Estudiante"),
            new CatalogoOcupacionResponse(10, "Trabajador agrícola / ganadero"),
            new CatalogoOcupacionResponse(11, "Jubilado / Pensionado"),
            new CatalogoOcupacionResponse(12, "Hogar / Ama de casa"),
            new CatalogoOcupacionResponse(13, "Otro")
    );

    @Operation(summary = "Listar rangos de sueldo mensual", description = "Devuelve los rangos salariales en MXN disponibles para el registro de clientes")
    @GetMapping(value = "/rangos-sueldo", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<RangoSueldoResponse>> listarRangosSueldo() {
        return ResponseEntity.ok(RANGOS_SUELDO);
    }

    @Operation(summary = "Listar ocupaciones / tipos de trabajo", description = "Devuelve el catálogo de ocupaciones para el registro de clientes")
    @GetMapping(value = "/ocupaciones", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<CatalogoOcupacionResponse>> listarOcupaciones() {
        return ResponseEntity.ok(OCUPACIONES);
    }
}

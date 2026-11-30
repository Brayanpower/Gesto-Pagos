package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.catalogos.CodigoPostalResponse;
import com.proyecto.servicios.service.CopomexService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/catalogos/cp")
@Tag(name = "Catálogo de Códigos Postales (COPOMEX)", description = "Consulta país, estado, municipio y colonias por código postal")
public class CopomexController {

    private final CopomexService copomexService;

    public CopomexController(CopomexService copomexService) {
        this.copomexService = copomexService;
    }

    @Operation(summary = "Consultar código postal", description = "Obtiene país, estado, municipio y colonias asociados a un código postal de 5 dígitos mediante COPOMEX")
    @GetMapping(value = "/{cp}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CodigoPostalResponse> consultarPorCp(@PathVariable("cp") String cp) {
        return ResponseEntity.ok(copomexService.consultarPorCodigoPostal(cp));
    }
}

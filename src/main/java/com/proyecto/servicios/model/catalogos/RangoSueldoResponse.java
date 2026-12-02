package com.proyecto.servicios.model.catalogos;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RangoSueldoResponse {

    private Integer id;
    private String etiqueta;
    private BigDecimal minimo;
    private BigDecimal maximo;
    private BigDecimal valorReferencia;
}

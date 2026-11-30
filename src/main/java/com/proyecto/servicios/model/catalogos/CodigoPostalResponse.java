package com.proyecto.servicios.model.catalogos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CodigoPostalResponse {

    private String cp;
    private String pais;
    private String estado;
    private String municipio;
    private String ciudad;
    private List<String> colonias;
}

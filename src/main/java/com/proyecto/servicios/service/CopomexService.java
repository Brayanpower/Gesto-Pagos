package com.proyecto.servicios.service;

import com.proyecto.servicios.model.catalogos.CodigoPostalResponse;

public interface CopomexService {

    CodigoPostalResponse consultarPorCodigoPostal(String cp);
}

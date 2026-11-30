package com.proyecto.servicios.service.Impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.exception.ProveedorExternoException;
import com.proyecto.servicios.exception.ResourceNotFoundException;
import com.proyecto.servicios.model.catalogos.CodigoPostalResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CopomexServiceImplTest {

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("Consulta COPOMEX parsea colonias y reutiliza cache en memoria sin gastar peticiones extra")
    void consultarPorCodigoPostal_parseaYCachea() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> httpResponse = mock(HttpResponse.class);
        when(httpResponse.statusCode()).thenReturn(200);
        when(httpResponse.body()).thenReturn("""
                {
                  "error": false,
                  "code_error": 0,
                  "error_message": null,
                  "response": {
                    "cp": "06700",
                    "asentamiento": ["Roma Norte", "Roma Sur", "Roma Norte"],
                    "municipio": "Cuauhtémoc",
                    "estado": "Ciudad de México",
                    "ciudad": "Ciudad de México",
                    "pais": "México"
                  }
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(httpResponse);

        CopomexServiceImpl service = new CopomexServiceImpl(
                new ObjectMapper(),
                httpClient,
                "https://api.copomex.com/query",
                "token-test");

        CodigoPostalResponse first = service.consultarPorCodigoPostal("06700");
        CodigoPostalResponse second = service.consultarPorCodigoPostal("06700");

        assertEquals("06700", first.getCp());
        assertEquals("México", first.getPais());
        assertEquals("Ciudad de México", first.getEstado());
        assertEquals("Cuauhtémoc", first.getMunicipio());
        assertEquals(2, first.getColonias().size());
        assertEquals("Roma Norte", first.getColonias().get(0));
        assertEquals("Roma Sur", first.getColonias().get(1));
        assertSame(first, second);
        verify(httpClient, times(1)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("Codigo postal con formato invalido falla antes de llamar a COPOMEX")
    void consultarPorCodigoPostal_invalido_lanzaIllegalArgument() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        CopomexServiceImpl service = new CopomexServiceImpl(
                new ObjectMapper(),
                httpClient,
                "https://api.copomex.com/query",
                "token-test");

        assertThrows(IllegalArgumentException.class, () -> service.consultarPorCodigoPostal("123"));
        verify(httpClient, never()).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("Codigo postal inexistente en COPOMEX lanza ResourceNotFoundException")
    void consultarPorCodigoPostal_noEncontrado_lanzaNotFound() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> httpResponse = mock(HttpResponse.class);
        when(httpResponse.statusCode()).thenReturn(200);
        when(httpResponse.body()).thenReturn("""
                {
                  "error": true,
                  "code_error": 105,
                  "error_message": "El codigo postal no existe",
                  "response": null
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(httpResponse);

        CopomexServiceImpl service = new CopomexServiceImpl(
                new ObjectMapper(),
                httpClient,
                "https://api.copomex.com/query",
                "token-test");

        assertThrows(ResourceNotFoundException.class, () -> service.consultarPorCodigoPostal("99999"));
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("Error de proveedor en COPOMEX lanza ProveedorExternoException")
    void consultarPorCodigoPostal_errorProveedor_lanzaProveedorExterno() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> httpResponse = mock(HttpResponse.class);
        when(httpResponse.statusCode()).thenReturn(500);
        when(httpResponse.body()).thenReturn("""
                {
                  "error": true,
                  "code_error": 500,
                  "error_message": "Limite alcanzado"
                }
                """);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(httpResponse);

        CopomexServiceImpl service = new CopomexServiceImpl(
                new ObjectMapper(),
                httpClient,
                "https://api.copomex.com/query",
                "token-test");

        assertThrows(ProveedorExternoException.class, () -> service.consultarPorCodigoPostal("01000"));
    }
}

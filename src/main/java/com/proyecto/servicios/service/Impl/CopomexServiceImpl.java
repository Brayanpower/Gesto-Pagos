package com.proyecto.servicios.service.Impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.exception.ProveedorExternoException;
import com.proyecto.servicios.exception.ResourceNotFoundException;
import com.proyecto.servicios.model.catalogos.CodigoPostalResponse;
import com.proyecto.servicios.service.CopomexService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Slf4j
@Service
public class CopomexServiceImpl implements CopomexService {

    private static final Pattern CP_PATTERN = Pattern.compile("^\\d{5}$");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String baseUrl;
    private final String token;
    private final ConcurrentHashMap<String, CodigoPostalResponse> cache = new ConcurrentHashMap<>();

    @Autowired
    public CopomexServiceImpl(
            ObjectMapper objectMapper,
            @Value("${app.copomex.base-url:https://api.copomex.com/query}") String baseUrl,
            @Value("${app.copomex.token:pruebas}") String token) {
        this(
                objectMapper,
                HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build(),
                baseUrl,
                token);
    }

    CopomexServiceImpl(
            ObjectMapper objectMapper,
            HttpClient httpClient,
            String baseUrl,
            String token) {
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
        this.baseUrl = normalizarBaseUrl(baseUrl);
        this.token = token == null || token.isBlank() ? "pruebas" : token.trim();
    }

    @Override
    public CodigoPostalResponse consultarPorCodigoPostal(String cpRaw) {
        String cp = cpRaw == null ? "" : cpRaw.trim();
        if (!CP_PATTERN.matcher(cp).matches()) {
            throw new IllegalArgumentException("El codigo postal debe contener exactamente 5 digitos numericos");
        }

        CodigoPostalResponse cached = cache.get(cp);
        if (cached != null) {
            log.debug("Codigo postal {} obtenido desde cache en memoria", cp);
            return cached;
        }

        String encodedToken = URLEncoder.encode(token, StandardCharsets.UTF_8);
        String url = baseUrl + "/info_cp/" + cp + "?type=simplified&token=" + encodedToken;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", "application/json")
                .GET()
                .build();

        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Consulta COPOMEX interrumpida para CP {}", cp);
            throw new ProveedorExternoException("No fue posible consultar el codigo postal en este momento. Intente nuevamente.", ex);
        } catch (IOException ex) {
            log.warn("Error de comunicacion consultando COPOMEX para CP {}: {}", cp, ex.getClass().getSimpleName());
            throw new ProveedorExternoException("No fue posible consultar el codigo postal en este momento. Intente nuevamente.", ex);
        }

        int statusCode = response.statusCode();
        if (statusCode == 404) {
            throw new ResourceNotFoundException("No se encontro informacion para el codigo postal: " + cp);
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(response.body() == null ? "" : response.body());
        } catch (IOException ex) {
            log.warn("Respuesta JSON invalida desde COPOMEX para CP {} (HTTP {})", cp, statusCode);
            throw new ProveedorExternoException("No fue posible consultar el codigo postal en este momento. Intente nuevamente.", ex);
        }

        if (root.isArray() && !root.isEmpty()) {
            root = root.get(0);
        }

        boolean hasError = root.path("error").asBoolean(false);
        int codeError = root.path("code_error").asInt(0);
        String errorMessage = textoLimpio(root.path("error_message"));

        if (hasError || statusCode < 200 || statusCode >= 300) {
            if (isNotFoundError(statusCode, codeError, errorMessage)) {
                throw new ResourceNotFoundException("No se encontro informacion para el codigo postal: " + cp);
            }
            log.warn("COPOMEX rechazo consulta para CP {} (HTTP {}, codeError={})", cp, statusCode, codeError);
            throw new ProveedorExternoException("No fue posible consultar el codigo postal en este momento. Intente nuevamente.");
        }

        JsonNode body = root.path("response");
        String pais = textoLimpio(body.path("pais"));
        if (pais == null) {
            pais = "México";
        }
        String estado = textoLimpio(body.path("estado"));
        String municipio = textoLimpio(body.path("municipio"));
        String ciudad = textoLimpio(body.path("ciudad"));
        List<String> colonias = extraerColonias(body.path("asentamiento"));

        if (estado == null || municipio == null || colonias.isEmpty()) {
            throw new ResourceNotFoundException("No se encontro informacion para el codigo postal: " + cp);
        }

        CodigoPostalResponse result = CodigoPostalResponse.builder()
                .cp(cp)
                .pais(pais)
                .estado(estado)
                .municipio(municipio)
                .ciudad(ciudad)
                .colonias(colonias)
                .build();

        cache.put(cp, result);
        return result;
    }

    private static List<String> extraerColonias(JsonNode asentamientoNode) {
        Set<String> colonias = new LinkedHashSet<>();
        if (asentamientoNode.isArray()) {
            for (JsonNode item : asentamientoNode) {
                String value = textoLimpio(item);
                if (value != null) {
                    colonias.add(value);
                }
            }
        } else {
            String value = textoLimpio(asentamientoNode);
            if (value != null) {
                colonias.add(value);
            }
        }
        return new ArrayList<>(colonias);
    }

    private static boolean isNotFoundError(int statusCode, int codeError, String errorMessage) {
        if (statusCode == 404 || codeError == 105) {
            return true;
        }
        if (errorMessage == null) {
            return false;
        }
        String lower = errorMessage.toLowerCase();
        return lower.contains("no encontrado") || lower.contains("not found") || lower.contains("no existe");
    }

    private static String textoLimpio(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String value = node.asText("").trim();
        return value.isEmpty() ? null : value;
    }

    private static String normalizarBaseUrl(String raw) {
        String base = (raw == null || raw.isBlank()) ? "https://api.copomex.com/query" : raw.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base;
    }
}

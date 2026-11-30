package com.proyecto.servicios.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Carga variables de entorno desde un archivo {@code .env} local al iniciar {@code App.main},
 * permitiendo ejecutar el proyecto desde IntelliJ IDEA o {@code bootRun} sin exportar el shell manualmente.
 * Las variables reales del sistema operativo y propiedades {@code -D} siempre tienen prioridad.
 */
@Slf4j
public final class DotEnvLoader {

    private static final String EXPORT_PREFIX = "export ";

    private DotEnvLoader() {
    }

    public static void loadIfPresent() {
        loadFromPath(Path.of(".env"));
    }

    static void loadFromPath(Path envPath) {
        if (envPath == null || !Files.isRegularFile(envPath)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(envPath, StandardCharsets.UTF_8);
            for (String rawLine : lines) {
                parseAndApplyLine(rawLine);
            }
        } catch (IOException ex) {
            log.warn("No se pudo leer el archivo .env local ({})", ex.getClass().getSimpleName());
        }
    }

    private static void parseAndApplyLine(String rawLine) {
        if (rawLine == null) {
            return;
        }
        String trimmed = rawLine.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("#")) {
            return;
        }
        if (trimmed.startsWith(EXPORT_PREFIX)) {
            trimmed = trimmed.substring(EXPORT_PREFIX.length()).trim();
        }
        int separatorIdx = trimmed.indexOf('=');
        if (separatorIdx <= 0) {
            return;
        }
        String key = trimmed.substring(0, separatorIdx).trim();
        if (key.isEmpty()) {
            return;
        }
        String value = stripMatchingQuotes(trimmed.substring(separatorIdx + 1).trim());
        if (System.getenv(key) == null && System.getProperty(key) == null) {
            System.setProperty(key, value);
        }
    }

    private static String stripMatchingQuotes(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }
}

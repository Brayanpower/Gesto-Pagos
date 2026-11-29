package com.proyecto.servicios.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@DisplayName("Pruebas de DotEnvLoader")
class DotEnvLoaderTest {

    private static final List<String> TEST_KEYS = List.of(
            "TEST_DOTENV_JWT",
            "TEST_DOTENV_BASE64",
            "TEST_DOTENV_SINGLE",
            "TEST_DOTENV_EXPORT",
            "TEST_DOTENV_PORT",
            "TEST_DOTENV_FROM",
            "TEST_DOTENV_EMPTY",
            "TEST_DOTENV_EXISTING"
    );

    @TempDir
    Path tempDir;

    @AfterEach
    void limpiarPropiedades() {
        for (String key : TEST_KEYS) {
            System.clearProperty(key);
        }
    }

    @Test
    @DisplayName("Carga pares KEY=VALUE con comillas dobles, simples, prefijo export y signos = en el valor")
    void loadFromPath_archivoValido_cargaPropiedadesYRespetaComentarios() throws Exception {
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, """
                # Comentario inicial

                TEST_DOTENV_JWT="404E635266556A586E3272357538782F"
                TEST_DOTENV_BASE64="HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA="
                TEST_DOTENV_SINGLE='jdbc:postgresql://localhost:5432/db?sslmode=require'
                export TEST_DOTENV_EXPORT=valor-sin-comillas
                TEST_DOTENV_PORT=465
                TEST_DOTENV_FROM="ManoLocal <correo@ejemplo.com>"
                TEST_DOTENV_EMPTY=""
                """, StandardCharsets.UTF_8);

        DotEnvLoader.loadFromPath(envFile);

        assertEquals("404E635266556A586E3272357538782F", System.getProperty("TEST_DOTENV_JWT"));
        assertEquals("HPo7OLqB4Fkk4E2yGOtwqw8H5fHR9kNx67OR4g4UdlA=", System.getProperty("TEST_DOTENV_BASE64"));
        assertEquals("jdbc:postgresql://localhost:5432/db?sslmode=require", System.getProperty("TEST_DOTENV_SINGLE"));
        assertEquals("valor-sin-comillas", System.getProperty("TEST_DOTENV_EXPORT"));
        assertEquals("465", System.getProperty("TEST_DOTENV_PORT"));
        assertEquals("ManoLocal <correo@ejemplo.com>", System.getProperty("TEST_DOTENV_FROM"));
        assertEquals("", System.getProperty("TEST_DOTENV_EMPTY"));
    }

    @Test
    @DisplayName("No sobrescribe propiedades de sistema ya definidas previamente")
    void loadFromPath_propiedadPreexistente_noSobrescribe() throws Exception {
        System.setProperty("TEST_DOTENV_EXISTING", "valor-previo-sistema");
        Path envFile = tempDir.resolve(".env");
        Files.writeString(envFile, "TEST_DOTENV_EXISTING=\"valor-desde-archivo\"\n", StandardCharsets.UTF_8);

        DotEnvLoader.loadFromPath(envFile);

        assertEquals("valor-previo-sistema", System.getProperty("TEST_DOTENV_EXISTING"));
    }

    @Test
    @DisplayName("Cuando el archivo .env no existe no lanza excepcion ni modifica propiedades")
    void loadFromPath_archivoInexistente_noFalla() {
        Path missing = tempDir.resolve("inexistente.env");

        assertDoesNotThrow(() -> DotEnvLoader.loadFromPath(missing));
        assertNull(System.getProperty("TEST_DOTENV_JWT"));
    }
}

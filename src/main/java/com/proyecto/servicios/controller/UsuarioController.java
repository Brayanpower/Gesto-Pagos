package com.proyecto.servicios.controller;

import com.proyecto.servicios.model.GenericResponse;
import com.proyecto.servicios.model.seguridad.CambiarPasswordRequest;
import com.proyecto.servicios.model.seguridad.UsuarioActualizacionRequest;
import com.proyecto.servicios.model.seguridad.UsuarioBusquedaRequest;
import com.proyecto.servicios.model.seguridad.UsuarioBusquedaResponse;
import com.proyecto.servicios.model.seguridad.UsuarioCreacionRequest;
import com.proyecto.servicios.model.seguridad.UsuarioEstadoRequest;
import com.proyecto.servicios.model.seguridad.UsuarioResponse;
import com.proyecto.servicios.service.UsuarioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/usuarios")
@Tag(name = "Administración de Usuarios (Solo ADMIN)", description = "Endpoints exclusivos de ROLE_ADMIN para alta, consulta, actualización y activación/desactivación de usuarios")
@SecurityRequirement(name = "BearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class UsuarioController {

    private final UsuarioService usuarioService;

    public UsuarioController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @PutMapping(value = "/mi-password", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('CLIENTE', 'ADMIN')")
    @Operation(summary = "Cambiar mi propia contraseña", description = "Permite al usuario autenticado cambiar únicamente su propia contraseña validando su contraseña actual")
    public ResponseEntity<GenericResponse> cambiarMiPassword(@Valid @RequestBody CambiarPasswordRequest request) {
        usuarioService.cambiarMiPassword(request);
        GenericResponse response = new GenericResponse();
        response.setCodigo(0);
        response.setMensaje("Contraseña actualizada correctamente.");
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PostMapping(value = "/cliente/{clienteId}/password-temporal", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Generar contraseña temporal para cliente (Solo ADMIN)", description = "Genera una contraseña temporal aleatoria y la envía al correo del cliente, cerrando sus sesiones activas")
    public ResponseEntity<UsuarioResponse> generarPasswordTemporalPorCliente(@PathVariable("clienteId") Long clienteId) {
        return new ResponseEntity<>(usuarioService.generarPasswordTemporalPorCliente(clienteId), HttpStatus.OK);
    }

    @PostMapping(value = "/cliente/{clienteId}/reset-totp", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Restablecer 2FA TOTP de un cliente (Solo ADMIN)", description = "Elimina el secreto TOTP actual de un cliente por clienteId para que vuelva a vincular su autenticador")
    public ResponseEntity<UsuarioResponse> resetearTotpPorCliente(@PathVariable("clienteId") Long clienteId) {
        return new ResponseEntity<>(usuarioService.resetearTotpPorCliente(clienteId), HttpStatus.OK);
    }

    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Crear usuario de acceso", description = "Registra un usuario vinculado a un cliente existente con contraseña BCrypt. El id, el estado y las fechas los asigna el servidor")
    public ResponseEntity<UsuarioResponse> crear(@Valid @RequestBody UsuarioCreacionRequest request) {
        return new ResponseEntity<>(usuarioService.crear(request), HttpStatus.CREATED);
    }

    @PostMapping(value = "/buscar", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Consultar usuarios con filtros combinables", description = "Único endpoint de consulta: combina opcionalmente id, correo, rol, activo y clienteId")
    public ResponseEntity<UsuarioBusquedaResponse> buscar(@Valid @RequestBody UsuarioBusquedaRequest request) {
        return new ResponseEntity<>(usuarioService.buscar(request), HttpStatus.OK);
    }

    @PutMapping(value = "/actualizar", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Actualizar usuario", description = "Actualiza correo, contraseña y/o rol. No permite modificar id, fechas de creación ni password hash")
    public ResponseEntity<UsuarioResponse> actualizar(@Valid @RequestBody UsuarioActualizacionRequest request) {
        return new ResponseEntity<>(usuarioService.actualizar(request), HttpStatus.OK);
    }

    @PutMapping(value = "/estado", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Activar o desactivar usuario", description = "Cambia el estado lógico del usuario a partir de su id enviado en el body")
    public ResponseEntity<UsuarioResponse> cambiarEstado(@Valid @RequestBody UsuarioEstadoRequest request) {
        return new ResponseEntity<>(usuarioService.cambiarEstado(request), HttpStatus.OK);
    }

    @PostMapping(value = "/{id}/reset-totp", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Restablecer 2FA TOTP de un usuario (Solo ADMIN)", description = "Elimina el secreto TOTP actual y códigos de respaldo, cierra sesiones activas y obliga a re-enrolar en el siguiente inicio de sesión")
    public ResponseEntity<UsuarioResponse> resetearTotp(@PathVariable("id") Long id) {
        return new ResponseEntity<>(usuarioService.resetearTotp(id), HttpStatus.OK);
    }
}

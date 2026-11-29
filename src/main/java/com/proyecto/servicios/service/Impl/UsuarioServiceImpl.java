package com.proyecto.servicios.service.Impl;

import com.proyecto.servicios.entity.clientes.Cliente;
import com.proyecto.servicios.entity.seguridad.Usuario;
import com.proyecto.servicios.exception.DuplicateResourceException;
import com.proyecto.servicios.exception.ReglaNegocioException;
import com.proyecto.servicios.exception.ResourceNotFoundException;
import com.proyecto.servicios.exception.UsuarioNotFoundException;
import com.proyecto.servicios.mapper.UsuarioMapper;
import com.proyecto.servicios.model.seguridad.CambiarPasswordRequest;
import com.proyecto.servicios.model.seguridad.ClientMetadata;
import com.proyecto.servicios.model.seguridad.UsuarioActualizacionRequest;
import com.proyecto.servicios.model.seguridad.UsuarioBusquedaRequest;
import com.proyecto.servicios.model.seguridad.UsuarioBusquedaResponse;
import com.proyecto.servicios.model.seguridad.UsuarioCreacionRequest;
import com.proyecto.servicios.model.seguridad.UsuarioEstadoRequest;
import com.proyecto.servicios.model.seguridad.UsuarioResponse;
import com.proyecto.servicios.repositorys.clientes.ClienteRepository;
import com.proyecto.servicios.repositorys.seguridad.MfaRecoveryCodeRepository;
import com.proyecto.servicios.repositorys.seguridad.RefreshTokenRepository;
import com.proyecto.servicios.repositorys.seguridad.UsuarioRepository;
import com.proyecto.servicios.security.AuthenticatedUserService;
import com.proyecto.servicios.service.UsuarioService;
import jakarta.persistence.criteria.Predicate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
@Slf4j
public class UsuarioServiceImpl implements UsuarioService {

    private final UsuarioRepository usuarioRepository;
    private final ClienteRepository clienteRepository;
    private final UsuarioMapper usuarioMapper;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MfaRecoveryCodeRepository mfaRecoveryCodeRepository;
    private final EmailNotificationService emailNotificationService;

    public UsuarioServiceImpl(
            UsuarioRepository usuarioRepository,
            ClienteRepository clienteRepository,
            UsuarioMapper usuarioMapper,
            PasswordEncoder passwordEncoder,
            RefreshTokenRepository refreshTokenRepository,
            MfaRecoveryCodeRepository mfaRecoveryCodeRepository,
            EmailNotificationService emailNotificationService) {
        this.usuarioRepository = usuarioRepository;
        this.clienteRepository = clienteRepository;
        this.usuarioMapper = usuarioMapper;
        this.passwordEncoder = passwordEncoder;
        this.refreshTokenRepository = refreshTokenRepository;
        this.mfaRecoveryCodeRepository = mfaRecoveryCodeRepository;
        this.emailNotificationService = emailNotificationService;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse crear(UsuarioCreacionRequest request) {
        log.info("Iniciando alta de usuario con correo: {}", request.getCorreo());

        String rol = resolverRolCreacion(request);
        String correo = request.getCorreo().trim().toLowerCase();

        if (usuarioRepository.existsByCorreo(correo) || clienteRepository.existsByCorreo(correo)) {
            throw new DuplicateResourceException("Ya existe un usuario registrado con el correo: " + correo);
        }

        Cliente cliente = resolverClienteParaRol(rol, request.getClienteId());

        Usuario usuario = new Usuario();
        usuario.setCliente(cliente);
        usuario.setCorreo(correo);
        usuario.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        usuario.setRol(rol);
        usuario.setActivo(true);

        Usuario guardado = usuarioRepository.save(usuario);
        log.info("Usuario creado exitosamente con ID {} y rol {}", guardado.getId(), guardado.getRol());

        return construirResponse(guardado, "Usuario creado exitosamente");
    }

    private String resolverRolCreacion(UsuarioCreacionRequest request) {
        if (request.getRol() == null || request.getRol().isBlank()) {
            return request.getClienteId() == null
                    ? AuthenticatedUserService.ROLE_ADMIN
                    : AuthenticatedUserService.ROLE_CLIENTE;
        }
        return request.getRol().trim().toUpperCase();
    }

    private Cliente resolverClienteParaRol(String rol, Long clienteId) {
        if (AuthenticatedUserService.ROLE_ADMIN.equals(rol)) {
            if (clienteId != null) {
                throw new ReglaNegocioException("Un usuario ROLE_ADMIN no puede estar vinculado a un cliente ni a una cuenta bancaria.");
            }
            return null;
        }

        if (clienteId == null) {
            throw new ReglaNegocioException("Un usuario ROLE_CLIENTE debe asociarse a un cliente existente.");
        }

        Cliente cliente = clienteRepository.findById(clienteId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente no encontrado con ID: " + clienteId));

        if (!cliente.isActivo()) {
            throw new ReglaNegocioException("No es posible crear un usuario para un cliente inactivo (ID: " + cliente.getId() + ")");
        }
        if (cliente.getUsuario() != null) {
            throw new DuplicateResourceException("El cliente con ID " + cliente.getId() + " ya tiene un usuario de acceso asignado");
        }
        return cliente;
    }

    @Override
    @Transactional(readOnly = true)
    public UsuarioBusquedaResponse buscar(UsuarioBusquedaRequest request) {
        log.info("Busqueda de usuarios con filtros combinables");

        Specification<Usuario> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (request.getId() != null) {
                predicates.add(cb.equal(root.get("id"), request.getId()));
            }
            if (request.getCorreo() != null && !request.getCorreo().isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("correo")), request.getCorreo().trim().toLowerCase()));
            }
            if (request.getRol() != null && !request.getRol().isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("rol")), request.getRol().trim().toUpperCase()));
            }
            if (request.getActivo() != null) {
                predicates.add(cb.equal(root.get("activo"), request.getActivo()));
            }
            if (request.getClienteId() != null) {
                predicates.add(cb.equal(root.get("cliente").get("id"), request.getClienteId()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        List<Usuario> usuarios = usuarioRepository.findAll(spec, Sort.by("id"));

        if (request.getId() != null && usuarios.isEmpty()) {
            throw new UsuarioNotFoundException(request.getId());
        }

        UsuarioBusquedaResponse response = new UsuarioBusquedaResponse();
        response.setCodigo(0);
        response.setMensaje("Consulta exitosa");
        response.setUsuarios(usuarioMapper.toResponses(usuarios));
        return response;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse actualizar(UsuarioActualizacionRequest request) {
        log.info("Actualizacion de datos del usuario con ID: {}", request.getId());

        Usuario usuario = usuarioRepository.findById(request.getId())
                .orElseThrow(() -> new UsuarioNotFoundException(request.getId()));

        boolean correoActualizado = false;
        if (request.getCorreo() != null && !request.getCorreo().isBlank()) {
            String nuevoCorreo = request.getCorreo().trim().toLowerCase();
            if (!usuario.getCorreo().equalsIgnoreCase(nuevoCorreo)) {
                boolean duplicadoEnUsuario = usuarioRepository.existsByCorreoAndIdNot(nuevoCorreo, usuario.getId());
                boolean duplicadoEnCliente = usuario.getCliente() != null
                        ? clienteRepository.existsByCorreoAndIdNot(nuevoCorreo, usuario.getCliente().getId())
                        : clienteRepository.existsByCorreo(nuevoCorreo);
                if (duplicadoEnUsuario || duplicadoEnCliente) {
                    throw new DuplicateResourceException("El correo electronico ya pertenece a otro usuario: " + nuevoCorreo);
                }
                usuario.setCorreo(nuevoCorreo);
                if (usuario.getCliente() != null) {
                    usuario.getCliente().setCorreo(nuevoCorreo);
                    clienteRepository.save(usuario.getCliente());
                }
                usuario.incrementarTokenVersion();
                correoActualizado = true;
            }
        }

        boolean passwordActualizado = false;
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            usuario.setPasswordHash(passwordEncoder.encode(request.getPassword()));
            if (!correoActualizado) {
                usuario.incrementarTokenVersion();
            }
            passwordActualizado = true;
        }

        if (request.getRol() != null && !request.getRol().isBlank()) {
            String rolSolicitado = request.getRol().trim().toUpperCase();
            if (!usuario.getRol().equalsIgnoreCase(rolSolicitado)) {
                throw new ReglaNegocioException("No esta permitido cambiar el rol de un usuario existente.");
            }
        }

        Usuario guardado = usuarioRepository.save(usuario);
        if (passwordActualizado || correoActualizado) {
            refreshTokenRepository.revocarTodosPorUsuarioId(usuario.getId());
        }
        log.info("Usuario con ID {} actualizado exitosamente", guardado.getId());

        return construirResponse(guardado, "Usuario actualizado exitosamente");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse cambiarEstado(UsuarioEstadoRequest request) {
        log.info("Cambiando estado del usuario con ID {} a activo={}", request.getId(), request.getActivo());

        Usuario usuario = usuarioRepository.findById(request.getId())
                .orElseThrow(() -> new UsuarioNotFoundException(request.getId()));

        boolean desactivando = Boolean.FALSE.equals(request.getActivo());
        if (desactivando && estaAutenticadoComo(usuario.getCorreo())) {
            throw new ReglaNegocioException("No es posible desactivar la cuenta con la que se encuentra autenticado");
        }

        usuario.setActivo(request.getActivo());
        if (desactivando) {
            usuario.incrementarTokenVersion();
        }

        Usuario guardado = usuarioRepository.save(usuario);
        if (desactivando) {
            refreshTokenRepository.revocarTodosPorUsuarioId(usuario.getId());
        }
        String mensaje = guardado.isActivo()
                ? "Usuario activado exitosamente"
                : "Usuario desactivado exitosamente";
        log.info("Usuario con ID {} {}", guardado.getId(), guardado.isActivo() ? "activado" : "desactivado");

        return construirResponse(guardado, mensaje);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse resetearTotp(Long usuarioId) {
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new UsuarioNotFoundException(usuarioId));

        usuario.setTotpHabilitado(false);
        usuario.setTotpSecretEnc(null);
        usuario.setTotpConfiguradoEn(null);
        usuario.setTotpUltimoPaso(null);
        usuario.incrementarTokenVersion();

        Usuario guardado = usuarioRepository.save(usuario);
        refreshTokenRepository.revocarTodosPorUsuarioId(usuarioId);
        mfaRecoveryCodeRepository.deleteByUsuarioId(usuarioId);
        log.info("TOTP restablecido por administrador para usuario ID {}", usuarioId);
        if (emailNotificationService != null) {
            String nombre = guardado.getCliente() != null && guardado.getCliente().getNombre() != null
                    ? guardado.getCliente().getNombre()
                    : guardado.getCorreo();
            emailNotificationService.enviarAlertaSeguridad(
                    guardado.getCorreo(),
                    nombre,
                    "Restablecimiento de 2FA por administrador",
                    "Un administrador restablecio tu autenticacion 2FA y cerro tus sesiones activas.",
                    ClientMetadata.desconocido(),
                    LocalDateTime.now(ZoneId.systemDefault()));
        }

        return construirResponse(
                guardado,
                "TOTP restablecido; el usuario debera reconfigurar Google Authenticator en su proximo inicio de sesion");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cambiarMiPassword(CambiarPasswordRequest request) {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion == null || !autenticacion.isAuthenticated() || autenticacion.getName() == null) {
            throw new AccessDeniedException("Debe iniciar sesion para cambiar su contrasena.");
        }
        String correo = autenticacion.getName().trim().toLowerCase();
        Usuario usuario = usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new ResourceNotFoundException("Usuario autenticado no encontrado."));
        if (!usuario.isActivo()) {
            throw new AccessDeniedException("La cuenta de usuario no se encuentra activa.");
        }
        if (!passwordEncoder.matches(request.getPasswordActual(), usuario.getPasswordHash())) {
            throw new ReglaNegocioException("La contrasena actual es incorrecta.");
        }
        if (passwordEncoder.matches(request.getNuevaPassword(), usuario.getPasswordHash())) {
            throw new ReglaNegocioException("La nueva contrasena debe ser diferente a la actual.");
        }

        usuario.setPasswordHash(passwordEncoder.encode(request.getNuevaPassword()));
        usuarioRepository.save(usuario);
        log.info("Contrasena actualizada por el propio usuario ID {}", usuario.getId());

        if (emailNotificationService != null) {
            String nombre = usuario.getCliente() != null && usuario.getCliente().getNombre() != null
                    ? usuario.getCliente().getNombre()
                    : usuario.getCorreo();
            emailNotificationService.enviarAlertaSeguridad(
                    usuario.getCorreo(),
                    nombre,
                    "Cambio de contraseña",
                    "Actualizaste tu contraseña de acceso correctamente.",
                    ClientMetadata.desconocido(),
                    LocalDateTime.now(ZoneId.systemDefault()));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse generarPasswordTemporalPorCliente(Long clienteId) {
        Usuario usuario = usuarioRepository.findByClienteId(clienteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No se encontro usuario de acceso para el cliente ID: " + clienteId));
        if (!AuthenticatedUserService.ROLE_CLIENTE.equalsIgnoreCase(usuario.getRol())) {
            throw new ReglaNegocioException("Solo se puede generar contrasena temporal para clientes.");
        }

        String passwordTemporal = generarPasswordTemporalSegura();
        usuario.setPasswordHash(passwordEncoder.encode(passwordTemporal));
        usuario.setIntentosFallidos(0);
        usuario.setBloqueadoHasta(null);
        usuario.incrementarTokenVersion();

        Usuario guardado = usuarioRepository.save(usuario);
        refreshTokenRepository.revocarTodosPorUsuarioId(usuario.getId());

        if (emailNotificationService == null) {
            throw new ReglaNegocioException("El servicio de correo no esta disponible para enviar la contrasena temporal.");
        }
        String nombre = guardado.getCliente() != null && guardado.getCliente().getNombre() != null
                ? guardado.getCliente().getNombre()
                : guardado.getCorreo();
        emailNotificationService.enviarPasswordTemporal(guardado.getCorreo(), nombre, passwordTemporal);
        log.info("Contrasena temporal generada y enviada por administrador al cliente ID {}", clienteId);

        return construirResponse(
                guardado,
                "Contraseña temporal generada y enviada al correo del cliente.");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UsuarioResponse resetearTotpPorCliente(Long clienteId) {
        Usuario usuario = usuarioRepository.findByClienteId(clienteId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No se encontro usuario de acceso para el cliente ID: " + clienteId));
        return resetearTotp(usuario.getId());
    }

    private static final String TEMP_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String TEMP_LOWER = "abcdefghijkmnopqrstuvwxyz";
    private static final String TEMP_DIGITS = "23456789";
    private static final String TEMP_SPECIAL = "@$!%*?&._-";
    private static final String TEMP_ALL = TEMP_UPPER + TEMP_LOWER + TEMP_DIGITS + TEMP_SPECIAL;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private String generarPasswordTemporalSegura() {
        List<Character> chars = new ArrayList<>(12);
        for (int i = 0; i < 2; i++) {
            chars.add(TEMP_UPPER.charAt(SECURE_RANDOM.nextInt(TEMP_UPPER.length())));
            chars.add(TEMP_LOWER.charAt(SECURE_RANDOM.nextInt(TEMP_LOWER.length())));
            chars.add(TEMP_DIGITS.charAt(SECURE_RANDOM.nextInt(TEMP_DIGITS.length())));
            chars.add(TEMP_SPECIAL.charAt(SECURE_RANDOM.nextInt(TEMP_SPECIAL.length())));
        }
        while (chars.size() < 12) {
            chars.add(TEMP_ALL.charAt(SECURE_RANDOM.nextInt(TEMP_ALL.length())));
        }
        Collections.shuffle(chars, SECURE_RANDOM);
        StringBuilder sb = new StringBuilder(chars.size());
        for (char c : chars) {
            sb.append(c);
        }
        return sb.toString();
    }

    private UsuarioResponse construirResponse(Usuario usuario, String mensaje) {
        UsuarioResponse response = usuarioMapper.toResponse(usuario);
        response.setCodigo(0);
        response.setMensaje(mensaje);
        return response;
    }

    private boolean estaAutenticadoComo(String correo) {
        Authentication autenticacion = SecurityContextHolder.getContext().getAuthentication();
        return autenticacion != null
                && autenticacion.isAuthenticated()
                && autenticacion.getName() != null
                && autenticacion.getName().equalsIgnoreCase(correo);
    }
}

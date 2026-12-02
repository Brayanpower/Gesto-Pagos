package com.proyecto.servicios.service.Impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proyecto.servicios.entity.cuentas.EstatusCuenta;
import com.proyecto.servicios.exception.ReglaNegocioException;
import com.proyecto.servicios.model.notificacion.ComprobantePagoEmailData;
import com.proyecto.servicios.model.seguridad.ClientMetadata;
import com.proyecto.servicios.security.LogSanitizer;
import jakarta.annotation.PostConstruct;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
@Slf4j
public class EmailNotificationService {

    private static final DateTimeFormatter FECHA_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final String HEADER_BRAND = "GestoPago · Banca Digital";
    private static final Duration HTTP_TIMEOUT = Duration.ofSeconds(10);

    private enum MailTransport {
        BREVO,
        RESEND,
        SMTP,
        NONE
    }

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Value("${app.mail.enabled:true}")
    private boolean mailEnabled = true;

    @Value("${app.mail.provider:AUTO}")
    private String mailProvider = "AUTO";

    @Value("${app.mail.from:}")
    private String mailFrom = "";

    @Value("${app.mail.brevo.api-key:}")
    private String brevoApiKey = "";

    @Value("${app.mail.brevo.url:https://api.brevo.com/v3/smtp/email}")
    private String brevoApiUrl = "https://api.brevo.com/v3/smtp/email";

    @Value("${app.mail.resend.api-key:}")
    private String resendApiKey = "";

    @Value("${app.mail.resend.url:https://api.resend.com/emails}")
    private String resendApiUrl = "https://api.resend.com/emails";

    @Value("${spring.mail.host:}")
    private String smtpHost = "";

    @Value("${spring.mail.username:}")
    private String smtpUsername = "";

    @Value("${spring.mail.password:}")
    private String smtpPassword = "";

    @Autowired
    public EmailNotificationService(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this(
                mailSenderProvider,
                HttpClient.newBuilder().connectTimeout(HTTP_TIMEOUT).build(),
                new ObjectMapper());
    }

    EmailNotificationService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            HttpClient httpClient,
            ObjectMapper objectMapper) {
        this.mailSenderProvider = mailSenderProvider;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    void logTransporteActivo() {
        MailTransport transporte = resolverTransporte();
        boolean tieneFrom = hasText(resolverFromEfectivo());
        log.info("Servicio de correo inicializado: transporte={}, remitenteConfigurado={}", transporte, tieneFrom);
    }

    /**
     * Envia de forma sincrona el codigo OTP temporal de 6 digitos por correo electronico.
     * Lanza ReglaNegocioException si el servicio SMTP no esta configurado o falla el envio.
     */
    public void enviarCodigoOtpCorreo(
            String destinatario,
            String nombre,
            String codigoOtp,
            long minutosVigencia,
            String proposito) {
        String propositoSeguro = esc(hasText(proposito) ? proposito : "Verificacion de acceso 2FA");
        String nombreSeguro = esc(resolverNombre(nombre));
        String otpSeguro = esc(codigoOtp);
        long vigencia = Math.max(1L, minutosVigencia);

        String cuerpo = """
                <p style="margin:0 0 12px 0;font-size:15px;color:#1c1f26;">Hola <strong>%s</strong>,</p>
                <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#4b5563;">Recibimos una solicitud para: <strong>%s</strong>.</p>
                <div style="margin:20px 0;padding:20px;background:#fff5f7;border:1px solid #fecdd6;border-radius:10px;text-align:center;">
                  <div style="font-size:12px;text-transform:uppercase;letter-spacing:0.8px;color:#b8001f;font-weight:700;margin-bottom:8px;">Código de verificación de un solo uso</div>
                  <div style="font-size:32px;font-weight:800;letter-spacing:8px;font-family:monospace;color:#1c1f26;">%s</div>
                  <div style="font-size:12px;color:#6b7280;margin-top:10px;">Vigencia: <strong>%d minuto(s)</strong>. Nunca compartas este código con terceros.</div>
                </div>
                <p style="margin:0;font-size:13px;line-height:1.5;color:#4b5563;">Si no realizaste esta solicitud, ignora este correo y actualiza tu contraseña de inmediato desde tu perfil.</p>
                """.formatted(nombreSeguro, propositoSeguro, otpSeguro, vigencia);

        enviarHtml(
                destinatario,
                "Código de verificación 2FA - " + limpiarHeader(hasText(proposito) ? proposito : "Acceso"),
                envolverPlantilla("Código de verificación", cuerpo),
                true);
    }

    /**
     * Envia por correo los 8 codigos de respaldo emitidos tras completar el primer enrolamiento TOTP.
     */
    @Async("mailTaskExecutor")
    public void enviarCodigosRecuperacion2fa(String destinatario, String nombre, List<String> codigos) {
        if (codigos == null || codigos.isEmpty()) {
            return;
        }
        StringBuilder listaHtml = new StringBuilder("<ul style=\"font-family:monospace;font-size:15px;line-height:1.8;\">");
        for (String codigo : codigos) {
            listaHtml.append("<li>").append(esc(codigo)).append("</li>");
        }
        listaHtml.append("</ul>");

        String cuerpo = """
                <p>Hola <strong>%s</strong>,</p>
                <p>Completaste la configuración inicial de autenticación multifactor (2FA TOTP). Guarda estos <strong>%d códigos de respaldo de un solo uso</strong> en un lugar seguro:</p>
                <div style="margin:16px 0;padding:12px 20px;background:#f9fafb;border:1px solid #e5e7eb;border-radius:8px;">
                  %s
                </div>
                <p style="font-size:13px;color:#4b5563;">Cada código solo puede utilizarse una vez para recuperar el acceso si pierdes tu app autenticadora.</p>
                """.formatted(esc(resolverNombre(nombre)), codigos.size(), listaHtml.toString());

        enviarHtml(
                destinatario,
                "Tus códigos de respaldo 2FA",
                envolverPlantilla("Respaldo de autenticación multifactor", cuerpo),
                false);
    }

    /**
     * Envia una alerta de seguridad ante inicio de sesion, cierre forzado de sesion previa o reset 2FA.
     */
    @Async("mailTaskExecutor")
    public void enviarAlertaSeguridad(
            String destinatario,
            String nombre,
            String tituloEvento,
            String detalle,
            ClientMetadata metadata,
            LocalDateTime fecha) {
        ClientMetadata meta = metadata != null ? metadata : ClientMetadata.desconocido();
        LocalDateTime momento = fecha != null ? fecha : LocalDateTime.now(ZoneId.systemDefault());
        String cuerpo = """
                <p style="margin:0 0 12px 0;font-size:15px;color:#1c1f26;">Hola <strong>%s</strong>,</p>
                <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#4b5563;">Detectamos la siguiente actividad de seguridad en tu cuenta:</p>
                <table style="width:100%%;border-collapse:collapse;margin:14px 0;font-size:13.5px;border:1px solid #e5e9f0;border-radius:8px;">
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:10px 12px;color:#6b7280;width:36%%;">Evento</td><td style="padding:10px 12px;color:#1c1f26;"><strong>%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:10px 12px;color:#6b7280;">Detalle</td><td style="padding:10px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:10px 12px;color:#6b7280;">Fecha y hora</td><td style="padding:10px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:10px 12px;color:#6b7280;">IP de origen</td><td style="padding:10px 12px;color:#1c1f26;">%s</td></tr>
                  <tr><td style="padding:10px 12px;color:#6b7280;">Dispositivo</td><td style="padding:10px 12px;color:#1c1f26;">%s</td></tr>
                </table>
                <p style="margin:0;font-size:13px;line-height:1.5;color:#4b5563;">Si no reconoces esta actividad, cambia tu contraseña de inmediato y comunícate con Atención a Clientes.</p>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(hasText(tituloEvento) ? tituloEvento : "Actividad de seguridad"),
                esc(hasText(detalle) ? detalle : "Evento registrado en tu cuenta"),
                esc(FECHA_FMT.format(momento)),
                esc(meta.ipOrigen()),
                esc(meta.userAgent()));

        enviarHtml(
                destinatario,
                "Alerta de seguridad: " + limpiarHeader(hasText(tituloEvento) ? tituloEvento : "Actividad en tu cuenta"),
                envolverPlantilla("Alerta de seguridad", cuerpo),
                false);
    }

    /**
     * Envia el comprobante de una compra o pago de servicio GestoPago confirmado como EXITOSA.
     */
    @Async("mailTaskExecutor")
    public void enviarComprobantePagoServicio(
            String destinatario,
            String nombre,
            ComprobantePagoEmailData comprobante) {
        if (comprobante == null) {
            return;
        }
        LocalDateTime fechaOp = comprobante.fechaOperacion() != null
                ? comprobante.fechaOperacion()
                : LocalDateTime.now(ZoneId.systemDefault());
        String cuentaEnmascarada = LogSanitizer.maskAccount(comprobante.numeroCuenta());
        String referenciaOTel = hasText(comprobante.referencia())
                ? comprobante.referencia()
                : (hasText(comprobante.telefono()) ? comprobante.telefono() : "N/A");

        String cuerpo = """
                <p style="margin:0 0 12px 0;font-size:15px;color:#1c1f26;">Hola <strong>%s</strong>,</p>
                <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#4b5563;">Tu pago de servicio / compra se procesó correctamente. Aquí tienes el detalle de tu comprobante:</p>
                <div style="margin:0 0 16px 0;padding:16px;background:#e7f6ee;border:1px solid #b7e4c7;border-radius:10px;text-align:center;">
                  <span style="display:inline-block;padding:4px 10px;border-radius:12px;background:#0e8a4e;color:#ffffff;font-size:11px;font-weight:700;letter-spacing:0.6px;">OPERACIÓN EXITOSA</span>
                  <div style="font-size:28px;font-weight:800;color:#1c1f26;margin-top:8px;">$%s MXN</div>
                  <div style="font-size:12.5px;color:#4b5563;margin-top:2px;">%s · %s</div>
                </div>
                <table style="width:100%%;border-collapse:collapse;margin:14px 0;font-size:13.5px;border:1px solid #e5e9f0;">
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;width:42%%;">Folio UPC</td><td style="padding:9px 12px;color:#1c1f26;"><strong>%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Servicio</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Producto</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Monto</td><td style="padding:9px 12px;color:#1c1f26;"><strong>$%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Cuenta</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Referencia / Teléfono</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Autorización proveedor</td><td style="padding:9px 12px;color:#1c1f26;"><strong>%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Folio proveedor</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr><td style="padding:9px 12px;color:#6b7280;">Fecha y hora</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                </table>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(formatearMonto(comprobante.monto())),
                esc(valorO(comprobante.nombreServicio(), "Servicio GestoPago")),
                esc(valorO(comprobante.nombreProducto(), "Producto")),
                esc(valorO(comprobante.upc(), "N/A")),
                esc(valorO(comprobante.nombreServicio(), "Servicio GestoPago")),
                esc(valorO(comprobante.nombreProducto(), "Producto")),
                esc(formatearMonto(comprobante.monto())),
                esc(cuentaEnmascarada),
                esc(referenciaOTel),
                esc(valorO(comprobante.numAutorizacion(), "N/A")),
                esc(valorO(comprobante.folioProveedor(), "N/A")),
                esc(FECHA_FMT.format(fechaOp)));

        enviarHtml(
                destinatario,
                "Comprobante de pago exitoso - UPC " + limpiarHeader(valorO(comprobante.upc(), "")),
                envolverPlantilla("Comprobante de operación exitosa", cuerpo),
                false);
    }

    /**
     * Notifica al cliente cuando una compra o pago de servicio fue rechazada o no pudo aplicarse.
     */
    @Async("mailTaskExecutor")
    public void enviarNotificacionCompraRechazada(
            String destinatario,
            String nombre,
            ComprobantePagoEmailData comprobante) {
        if (comprobante == null) {
            return;
        }
        LocalDateTime fechaOp = comprobante.fechaOperacion() != null
                ? comprobante.fechaOperacion()
                : LocalDateTime.now(ZoneId.systemDefault());
        String cuentaEnmascarada = LogSanitizer.maskAccount(comprobante.numeroCuenta());
        String referenciaOTel = hasText(comprobante.referencia())
                ? comprobante.referencia()
                : (hasText(comprobante.telefono()) ? comprobante.telefono() : "N/A");

        String cuerpo = """
                <p style="margin:0 0 12px 0;font-size:15px;color:#1c1f26;">Hola <strong>%s</strong>,</p>
                <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#4b5563;">Te informamos que tu intento de pago o compra de servicio en tu cuenta terminación <strong>%s</strong> fue <strong>rechazado</strong>. No se aplicó ningún cargo definitivo.</p>
                <div style="margin:0 0 16px 0;padding:16px;background:#fdecec;border:1px solid #f5c2c7;border-radius:10px;text-align:center;">
                  <span style="display:inline-block;padding:4px 10px;border-radius:12px;background:#d32f2f;color:#ffffff;font-size:11px;font-weight:700;letter-spacing:0.6px;">RECHAZADA</span>
                  <div style="font-size:26px;font-weight:800;color:#1c1f26;margin-top:8px;">$%s MXN</div>
                  <div style="font-size:12.5px;color:#4b5563;margin-top:2px;">%s · %s</div>
                </div>
                <table style="width:100%%;border-collapse:collapse;margin:14px 0;font-size:13.5px;border:1px solid #e5e9f0;">
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;width:42%%;">Folio UPC</td><td style="padding:9px 12px;color:#1c1f26;"><strong>%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Servicio</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Producto</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Monto intentado</td><td style="padding:9px 12px;color:#1c1f26;"><strong>$%s</strong></td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Cuenta</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Referencia / Teléfono</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                  <tr style="border-bottom:1px solid #e5e9f0;"><td style="padding:9px 12px;color:#6b7280;">Estatus</td><td style="padding:9px 12px;"><strong style="color:#d32f2f;">RECHAZADA</strong></td></tr>
                  <tr style="background:#f9fafb;"><td style="padding:9px 12px;color:#6b7280;">Fecha y hora</td><td style="padding:9px 12px;color:#1c1f26;">%s</td></tr>
                </table>
                <p style="margin:0;font-size:13px;color:#4b5563;">Puedes consultar el detalle en tu historial de operaciones dentro de la app.</p>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(cuentaEnmascarada),
                esc(formatearMonto(comprobante.monto())),
                esc(valorO(comprobante.nombreServicio(), "Servicio GestoPago")),
                esc(valorO(comprobante.nombreProducto(), "Producto")),
                esc(valorO(comprobante.upc(), "N/A")),
                esc(valorO(comprobante.nombreServicio(), "Servicio GestoPago")),
                esc(valorO(comprobante.nombreProducto(), "Producto")),
                esc(formatearMonto(comprobante.monto())),
                esc(cuentaEnmascarada),
                esc(referenciaOTel),
                esc(FECHA_FMT.format(fechaOp)));

        enviarHtml(
                destinatario,
                "Notificación de operación rechazada - UPC " + limpiarHeader(valorO(comprobante.upc(), "")),
                envolverPlantilla("Aviso de operación rechazada", cuerpo),
                false);
    }

    /**
     * Envia de forma sincrona una contraseña temporal autogenerada cuando un administrador restablece el acceso del cliente.
     */
    public void enviarPasswordTemporal(
            String destinatario,
            String nombre,
            String passwordTemporal) {
        String cuerpo = """
                <p style="margin:0 0 12px 0;font-size:15px;color:#1c1f26;">Hola <strong>%s</strong>,</p>
                <p style="margin:0 0 16px 0;font-size:14px;line-height:1.5;color:#4b5563;">Un administrador generó una <strong>contraseña temporal</strong> para ayudarte a recuperar el acceso a tu cuenta:</p>
                <div style="margin:20px 0;padding:18px;background:#1c1f26;border-radius:10px;text-align:center;">
                  <div style="font-size:11.5px;text-transform:uppercase;letter-spacing:0.8px;color:#d1d5db;margin-bottom:8px;">Contraseña temporal de acceso</div>
                  <div style="font-size:22px;font-weight:700;letter-spacing:2px;font-family:monospace;color:#ffffff;">%s</div>
                </div>
                <p style="margin:0;font-size:13px;line-height:1.5;color:#4b5563;">Tus sesiones anteriores fueron cerradas por seguridad. Inicia sesión con esta contraseña y cámbiala de inmediato desde <strong>Mi Perfil → Cambiar contraseña</strong>.</p>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(passwordTemporal));

        enviarHtml(
                destinatario,
                "Contraseña temporal de acceso - GestoPago",
                envolverPlantilla("Restablecimiento de contraseña", cuerpo),
                true);
    }

    /**
     * Notifica al cliente que su solicitud de onboarding fue recibida y su cuenta quedo en revision.
     */
    @Async("mailTaskExecutor")
    public void enviarNotificacionOnboardingRecibido(
            String destinatario,
            String nombre,
            String numeroCuenta,
            BigDecimal saldoInicial) {
        String cuerpo = """
                <p>Hola <strong>%s</strong>,</p>
                <p>Recibimos tu solicitud de registro correctamente. Tu cuenta de ahorro terminación <strong>%s</strong> quedó registrada con estatus <strong>PENDIENTE_REVISION</strong> y saldo inicial de <strong>$%s</strong>.</p>
                <p style="font-size:13px;color:#4b5563;">Te notificaremos por este medio en cuanto un administrador concluya la revisión de tu cuenta.</p>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(LogSanitizer.maskAccount(numeroCuenta)),
                esc(formatearMonto(saldoInicial)));

        enviarHtml(
                destinatario,
                "Solicitud de onboarding recibida",
                envolverPlantilla("Onboarding en revisión", cuerpo),
                false);
    }

    /**
     * Notifica al cliente el dictamen administrativo sobre el estatus de su cuenta bancaria.
     */
    @Async("mailTaskExecutor")
    public void enviarNotificacionDictamenCuenta(
            String destinatario,
            String nombre,
            String numeroCuenta,
            EstatusCuenta nuevoEstatus,
            String observacion) {
        String estatusTexto = nuevoEstatus != null ? nuevoEstatus.name() : "ACTUALIZADA";
        String obsTexto = hasText(observacion) ? observacion : "Sin observaciones adicionales";

        String cuerpo = """
                <p>Hola <strong>%s</strong>,</p>
                <p>Te informamos que tu cuenta de ahorro terminación <strong>%s</strong> cambió al estatus: <strong>%s</strong>.</p>
                <p><strong>Observación:</strong> %s</p>
                """.formatted(
                esc(resolverNombre(nombre)),
                esc(LogSanitizer.maskAccount(numeroCuenta)),
                esc(estatusTexto),
                esc(obsTexto));

        enviarHtml(
                destinatario,
                "Actualización de estatus de tu cuenta: " + limpiarHeader(estatusTexto),
                envolverPlantilla("Dictamen de cuenta de ahorro", cuerpo),
                false);
    }

    private MailTransport resolverTransporte() {
        if (!mailEnabled) {
            return MailTransport.NONE;
        }
        String modoRaw = limpiarValorEnv(mailProvider);
        String modo = hasText(modoRaw) ? modoRaw.toUpperCase(Locale.ROOT) : "AUTO";
        return switch (modo) {
            case "BREVO" -> brevoDisponible() ? MailTransport.BREVO : MailTransport.NONE;
            case "RESEND" -> resendDisponible() ? MailTransport.RESEND : MailTransport.NONE;
            case "SMTP" -> smtpEstaConfigurado() ? MailTransport.SMTP : MailTransport.NONE;
            default -> {
                if (brevoDisponible()) {
                    yield MailTransport.BREVO;
                }
                if (resendDisponible()) {
                    yield MailTransport.RESEND;
                }
                yield smtpEstaConfigurado() ? MailTransport.SMTP : MailTransport.NONE;
            }
        };
    }

    private boolean brevoDisponible() {
        return hasText(limpiarValorEnv(brevoApiKey))
                && hasText(limpiarValorEnv(brevoApiUrl))
                && hasText(resolverFromEfectivo());
    }

    private boolean resendDisponible() {
        return hasText(limpiarValorEnv(resendApiKey))
                && hasText(limpiarValorEnv(resendApiUrl))
                && hasText(resolverFromEfectivo());
    }

    private boolean smtpEstaConfigurado() {
        return mailSenderProvider.getIfAvailable() != null
                && hasText(limpiarValorEnv(smtpHost))
                && hasText(limpiarValorEnv(smtpUsername))
                && hasText(limpiarValorEnv(smtpPassword));
    }

    private String resolverFromEfectivo() {
        String cleanFrom = limpiarValorEnv(mailFrom);
        if (hasText(cleanFrom)) {
            return cleanFrom;
        }
        String cleanUser = limpiarValorEnv(smtpUsername);
        return hasText(cleanUser) ? cleanUser : "";
    }

    private void enviarHtml(String destinatario, String asunto, String htmlBody, boolean lanzarSiFalla) {
        if (!hasText(destinatario)) {
            if (lanzarSiFalla) {
                throw new ReglaNegocioException("El usuario no cuenta con un correo electronico valido para recibir el codigo OTP.");
            }
            return;
        }
        MailTransport transport = resolverTransporte();
        switch (transport) {
            case NONE -> {
                if (lanzarSiFalla) {
                    throw new ReglaNegocioException("El servicio de correo no esta configurado en el servidor.");
                }
                log.debug("Envio de correo omitido (transporte de correo no configurado o deshabilitado)");
            }
            case BREVO -> ejecutarEnvioHttps(transport, destinatario, asunto, htmlBody, lanzarSiFalla, this::enviarPorBrevo);
            case RESEND -> ejecutarEnvioHttps(transport, destinatario, asunto, htmlBody, lanzarSiFalla, this::enviarPorResend);
            case SMTP -> enviarPorSmtp(destinatario, asunto, htmlBody, lanzarSiFalla);
        }
    }

    @FunctionalInterface
    private interface HttpsMailSender {
        void send(String destinatario, String asunto, String htmlBody)
                throws IOException, InterruptedException, MessagingException;
    }

    private void ejecutarEnvioHttps(
            MailTransport transport,
            String destinatario,
            String asunto,
            String htmlBody,
            boolean lanzarSiFalla,
            HttpsMailSender sender) {
        try {
            sender.send(destinatario, asunto, htmlBody);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("Envio de correo via HTTPS {} interrumpido", transport);
            if (lanzarSiFalla) {
                throw new ReglaNegocioException("No fue posible enviar el codigo de verificacion por correo electronico.");
            }
        } catch (IOException | MessagingException | IllegalArgumentException ex) {
            log.warn("Error al enviar correo via HTTPS {} ({}): {}",
                    transport,
                    ex.getClass().getSimpleName(),
                    LogSanitizer.sanitize(ex.getMessage()));
            if (lanzarSiFalla) {
                throw new ReglaNegocioException("No fue posible enviar el codigo de verificacion por correo electronico.");
            }
        }
    }

    private void enviarPorBrevo(String destinatario, String asunto, String htmlBody)
            throws IOException, InterruptedException, MessagingException {
        InternetAddress parsed = new InternetAddress(resolverFromEfectivo());
        String senderEmail = parsed.getAddress();
        if (!hasText(senderEmail)) {
            throw new MessagingException("Remitente de correo invalido");
        }
        String senderName = hasText(parsed.getPersonal()) ? parsed.getPersonal().trim() : "ManoLocal";
        Map<String, Object> payload = Map.of(
                "sender", Map.of("name", senderName, "email", senderEmail),
                "to", List.of(Map.of("email", destinatario.trim())),
                "subject", limpiarHeader(asunto),
                "htmlContent", htmlBody);
        String json = objectMapper.writeValueAsString(payload);

        HttpRequest request = HttpRequest.newBuilder(URI.create(limpiarValorEnv(brevoApiUrl)))
                .timeout(HTTP_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("api-key", limpiarValorEnv(brevoApiKey))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Brevo HTTP " + response.statusCode() + ": " + resumirErrorBody(response.body()));
        }
    }

    private void enviarPorResend(String destinatario, String asunto, String htmlBody)
            throws IOException, InterruptedException {
        Map<String, Object> payload = Map.of(
                "from", resolverFromEfectivo(),
                "to", List.of(destinatario.trim()),
                "subject", limpiarHeader(asunto),
                "html", htmlBody);
        String json = objectMapper.writeValueAsString(payload);

        HttpRequest request = HttpRequest.newBuilder(URI.create(limpiarValorEnv(resendApiUrl)))
                .timeout(HTTP_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + limpiarValorEnv(resendApiKey))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Resend HTTP " + response.statusCode() + ": " + resumirErrorBody(response.body()));
        }
    }

    private void enviarPorSmtp(String destinatario, String asunto, String htmlBody, boolean lanzarSiFalla) {
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null) {
            if (lanzarSiFalla) {
                throw new ReglaNegocioException("El cliente SMTP no esta disponible en el servidor.");
            }
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(resolverFromEfectivo()));
            helper.setTo(destinatario.trim());
            helper.setSubject(limpiarHeader(asunto));
            helper.setText(htmlBody, true);
            mailSender.send(message);
        } catch (MailException | MessagingException ex) {
            log.warn("Error al enviar correo electronico ({})", ex.getClass().getSimpleName());
            if (lanzarSiFalla) {
                throw new ReglaNegocioException("No fue posible enviar el codigo de verificacion por correo electronico.");
            }
        }
    }

    private String envolverPlantilla(String titulo, String contenidoHtml) {
        return """
                <div style="background:#f4f6f9;padding:24px 12px;font-family:Arial,Helvetica,sans-serif;color:#1c1f26;">
                  <table style="width:100%%;max-width:600px;margin:0 auto;border-collapse:collapse;background:#ffffff;border:1px solid #e5e9f0;border-radius:12px;overflow:hidden;">
                    <tr>
                      <td style="background:#1c1f26;border-top:4px solid #eb0029;padding:20px 24px;">
                        <div style="font-size:11px;text-transform:uppercase;letter-spacing:1.4px;color:#fda4af;font-weight:700;">%s</div>
                        <h2 style="margin:6px 0 0 0;font-size:20px;line-height:1.3;color:#ffffff;font-weight:800;">%s</h2>
                      </td>
                    </tr>
                    <tr>
                      <td style="padding:24px;">
                        %s
                        <div style="margin-top:24px;padding-top:16px;border-top:1px solid #e5e9f0;">
                          <div style="font-size:13px;font-weight:700;color:#1c1f26;margin-bottom:6px;">Aclaraciones y Reclamaciones:</div>
                          <p style="margin:0;font-size:12.5px;line-height:1.6;color:#6b7280;">
                            Para cualquier duda, aclaración o reclamación sobre esta transacción, comuníquese a nuestra Línea de Atención a Clientes al <strong>800-000-0000</strong> o al correo <a href="mailto:soporte@mibanco.com" style="color:#eb0029;text-decoration:none;font-weight:600;">soporte@mibanco.com</a> dentro de los 30 días naturales posteriores a la fecha de emisión. Conserve este comprobante para cualquier trámite.
                          </p>
                        </div>
                      </td>
                    </tr>
                    <tr>
                      <td style="background:#f9fafb;padding:12px 24px;border-top:1px solid #e5e9f0;font-size:11px;color:#9ca3af;text-align:center;">
                        Mensaje automático generado por GestoPago Banca Digital. Por favor no respondas a este correo.
                      </td>
                    </tr>
                  </table>
                </div>
                """.formatted(esc(HEADER_BRAND), esc(titulo), contenidoHtml);
    }

    private static String resolverNombre(String nombre) {
        return hasText(nombre) ? nombre.trim() : "Usuario";
    }

    private static String valorO(String valor, String fallback) {
        return hasText(valor) ? valor.trim() : fallback;
    }

    private static String formatearMonto(BigDecimal monto) {
        if (monto == null) {
            return "0.00";
        }
        return monto.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String esc(String valor) {
        return valor == null ? "" : HtmlUtils.htmlEscape(valor);
    }

    private static String limpiarHeader(String valor) {
        return valor == null ? "" : valor.replace("\r", " ").replace("\n", " ").trim();
    }

    private static String limpiarValorEnv(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim();
        if (value.length() >= 2
                && ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'")))) {
            value = value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    private static String resumirErrorBody(String body) {
        if (!hasText(body)) {
            return "sin detalle";
        }
        String sanitized = LogSanitizer.sanitize(body).trim();
        return sanitized.length() > 200 ? sanitized.substring(0, 200) : sanitized;
    }

    private static boolean hasText(String valor) {
        return valor != null && !valor.isBlank();
    }
}

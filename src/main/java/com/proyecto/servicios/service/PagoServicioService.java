package com.proyecto.servicios.service;

import com.proyecto.servicios.entity.gestopago.EstatusTransaccion;
import com.proyecto.servicios.model.PageResponse;
import com.proyecto.servicios.model.gestopago.GestoPagoSendTx.HistorialCompraResponse;
import com.proyecto.servicios.model.gestopago.GestoPagoSendTx.PagoServicioResponse;
import com.proyecto.servicios.model.gestopago.GestoPagoSendTx.SendTxRequest;

import org.springframework.data.domain.Pageable;

import java.time.LocalDate;

public interface PagoServicioService {

    void solicitarOtpCorreoCompra();

    PagoServicioResponse procesarPagoServicio(SendTxRequest request, String headerIdempotencyKey);

    PagoServicioResponse consultarTransaccionPorUpc(String upc);

    PagoServicioResponse conciliarTransaccion(String upc);

    PageResponse<HistorialCompraResponse> obtenerHistorialCompras(
            LocalDate fechaInicio,
            LocalDate fechaFin,
            String numeroCuenta,
            EstatusTransaccion estatus,
            Pageable pageable);
}


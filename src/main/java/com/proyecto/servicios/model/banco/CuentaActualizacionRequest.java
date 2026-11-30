package com.proyecto.servicios.model.banco;

import com.proyecto.servicios.entity.cuentas.EstatusCuenta;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CuentaActualizacionRequest {

    @NotNull(message = "El nuevo estatus de la cuenta es obligatorio")
    private EstatusCuenta estatus;

    @Size(max = 255, message = "La observacion de revision no debe exceder 255 caracteres")
    private String observacionRevision;

    @DecimalMin(value = "0.00", message = "El saldo no puede ser negativo")
    @Digits(integer = 13, fraction = 2, message = "El saldo debe tener hasta 13 digitos enteros y maximo 2 decimales")
    private BigDecimal saldo;

    public CuentaActualizacionRequest(EstatusCuenta estatus) {
        this.estatus = estatus;
    }

    public CuentaActualizacionRequest(EstatusCuenta estatus, String observacionRevision) {
        this.estatus = estatus;
        this.observacionRevision = observacionRevision;
    }
}

package com.pasteleria.pos.domain.enums;

public enum PaymentMethod {
    EFECTIVO,
    TARJETA,
    TRANSFERENCIA,
    PEDIDOSYA,
    DEBITO,
    QR,
    /** Baja de productos (se tiran): venta negativa a precio de costo, no mueve caja. */
    BAJA
}

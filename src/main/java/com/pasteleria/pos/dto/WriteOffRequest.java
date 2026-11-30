package com.pasteleria.pos.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Baja de productos (se tiran): se registra como venta negativa a precio de costo. */
public record WriteOffRequest(
        @NotEmpty @Valid List<Item> items,
        @NotBlank(message = "Indicá el motivo de la baja") @Size(max = 500) String detail
) {
    public record Item(
            @NotNull UUID productId,
            @NotNull @Min(1) Integer quantity
    ) {
    }
}

package com.pasteleria.pos.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CouponRequest(
        @NotBlank(message = "Ingresá el código")
        @Pattern(regexp = "^\\s*[A-Za-z0-9_-]{3,30}\\s*$",
                message = "El código debe tener de 3 a 30 letras, números, guiones o guiones bajos")
        String code,
        @NotNull(message = "Indicá la fecha inicial") LocalDate startDate,
        @NotNull(message = "Indicá la fecha final") LocalDate endDate,
        @NotNull(message = "Indicá el límite de uso") @Min(value = 1, message = "El límite de uso debe ser al menos 1")
        Integer usageLimit,
        @NotNull(message = "Indicá el porcentaje de descuento")
        @DecimalMin(value = "0.01", message = "El descuento debe ser mayor a 0%")
        @DecimalMax(value = "99.99", message = "El descuento debe ser menor a 100%")
        BigDecimal discountPercent,
        /** null = activo. */
        Boolean active
) {
}

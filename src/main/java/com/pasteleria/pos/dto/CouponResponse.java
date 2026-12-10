package com.pasteleria.pos.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CouponResponse(
        UUID id,
        String code,
        LocalDate startDate,
        LocalDate endDate,
        int usageLimit,
        int usedCount,
        BigDecimal discountPercent,
        boolean active,
        /** VIGENTE, PROGRAMADO, VENCIDO, AGOTADO o INACTIVO (a la fecha de hoy). */
        String status
) {
}

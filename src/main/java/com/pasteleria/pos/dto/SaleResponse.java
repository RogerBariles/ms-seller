package com.pasteleria.pos.dto;

import com.pasteleria.pos.domain.enums.DiscountType;
import com.pasteleria.pos.domain.enums.PaymentMethod;
import com.pasteleria.pos.domain.enums.RafflePrizeType;
import com.pasteleria.pos.domain.enums.SaleStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record SaleResponse(
        UUID id,
        UUID sellerId,
        String sellerName,
        PaymentMethod paymentMethod,
        Integer installments,
        BigDecimal subtotal,
        BigDecimal discountTotal,
        /** Parte de discountTotal que corresponde al 5% de bienvenida del cliente. */
        BigDecimal customerDiscount,
        /** Código del cupón canjeado (null si no hubo). */
        String couponCode,
        /** Parte de discountTotal que corresponde al cupón. */
        BigDecimal couponDiscount,
        /** Premio con descuento del sorteo/cumpleaños (null si no hubo) y la parte de discountTotal que representa. */
        RafflePrizeType rafflePrize,
        BigDecimal raffleDiscount,
        BigDecimal total,
        BigDecimal cashAmount,
        DiscountType totalDiscountType,
        BigDecimal totalDiscountValue,
        BigDecimal costTotal,
        BigDecimal profit,
        OffsetDateTime createdAt,
        LocalDate accreditedAt,
        SaleStatus status,
        String detail,
        OffsetDateTime cancelledAt,
        String cancelledByName,
        CustomerResponse customer,
        List<SaleItemResponse> items
) {
}

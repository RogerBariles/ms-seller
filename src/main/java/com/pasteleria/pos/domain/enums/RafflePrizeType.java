package com.pasteleria.pos.domain.enums;

import java.math.BigDecimal;

/** Resultado del sorteo al asociar un cliente. Los acumulables se suman a otros descuentos; los demás los reemplazan. */
public enum RafflePrizeType {
    WELCOME(5, true),
    BIRTHDAY(25, false),
    DISCOUNT_3(3, true),
    DISCOUNT_4(4, true),
    DISCOUNT_10(10, false),
    DISCOUNT_15(15, false),
    DISCOUNT_20(20, false),
    DISCOUNT_25(25, false),
    ALFAJOR(null, false),
    CANDLE(null, false),
    SPARKLER(null, false),
    TOPPERS(null, false),
    NO_PRIZE(null, false);

    private final BigDecimal percent;
    private final boolean accumulable;

    RafflePrizeType(Integer percent, boolean accumulable) {
        this.percent = percent == null ? null : BigDecimal.valueOf(percent);
        this.accumulable = accumulable;
    }

    public BigDecimal getPercent() {
        return percent;
    }

    public boolean isAccumulable() {
        return accumulable;
    }

    public boolean isMonetary() {
        return percent != null;
    }

    /** Descuento del sorteo (la bienvenida tiene su propio circuito). */
    public boolean isRaffleDiscount() {
        return isMonetary() && this != WELCOME;
    }
}

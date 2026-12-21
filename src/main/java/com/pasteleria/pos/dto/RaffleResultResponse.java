package com.pasteleria.pos.dto;

import com.pasteleria.pos.domain.enums.RafflePrizeType;
import java.math.BigDecimal;

public record RaffleResultResponse(
        RafflePrizeType type,
        String label,
        /** null en premios físicos y "siga participando". */
        BigDecimal discountPercent
) {
}

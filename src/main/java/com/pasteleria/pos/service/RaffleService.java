package com.pasteleria.pos.service;

import static com.pasteleria.pos.domain.enums.RafflePrizeType.ALFAJOR;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.BIRTHDAY;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.CANDLE;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_10;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_15;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_20;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_25;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_3;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.DISCOUNT_4;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.NO_PRIZE;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.SPARKLER;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.TOPPERS;
import static com.pasteleria.pos.domain.enums.RafflePrizeType.WELCOME;

import com.pasteleria.pos.domain.entity.Customer;
import com.pasteleria.pos.domain.enums.RafflePrizeType;
import com.pasteleria.pos.dto.RaffleResultResponse;
import com.pasteleria.pos.repository.SaleRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sorteo al asociar un cliente a una venta: cliente nuevo → bienvenida; cumpleaños → 25%;
 * si no, ruleta (50% "siga participando", el resto repartido según la antigüedad del cliente).
 */
@Service
public class RaffleService {

    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    enum Tier {
        LOW, MEDIUM, HIGH;

        static Tier fromPurchases(long purchases) {
            if (purchases >= 15) {
                return HIGH;
            }
            return purchases >= 5 ? MEDIUM : LOW;
        }
    }

    /** Pesos sobre 100 por tramo (LOW, MEDIUM, HIGH). Cada columna suma 100. */
    private static final Map<RafflePrizeType, int[]> WEIGHTS = new LinkedHashMap<>();

    static {
        WEIGHTS.put(NO_PRIZE, new int[] {50, 50, 50});
        WEIGHTS.put(ALFAJOR, new int[] {6, 4, 2});
        WEIGHTS.put(CANDLE, new int[] {5, 4, 2});
        WEIGHTS.put(SPARKLER, new int[] {6, 4, 3});
        WEIGHTS.put(TOPPERS, new int[] {7, 5, 3});
        WEIGHTS.put(DISCOUNT_3, new int[] {8, 6, 3});
        WEIGHTS.put(DISCOUNT_4, new int[] {6, 5, 3});
        WEIGHTS.put(DISCOUNT_10, new int[] {5, 8, 8});
        WEIGHTS.put(DISCOUNT_15, new int[] {4, 7, 10});
        WEIGHTS.put(DISCOUNT_20, new int[] {2, 5, 9});
        WEIGHTS.put(DISCOUNT_25, new int[] {1, 2, 7});
    }

    private static final Map<RafflePrizeType, String> LABELS = Map.ofEntries(
            Map.entry(WELCOME, "¡Bienvenida! 5% de descuento"),
            Map.entry(BIRTHDAY, "¡Feliz cumpleaños! 25% de descuento"),
            Map.entry(DISCOUNT_3, "¡Ganaste 3% de descuento!"),
            Map.entry(DISCOUNT_4, "¡Ganaste 4% de descuento!"),
            Map.entry(DISCOUNT_10, "¡Ganaste 10% de descuento!"),
            Map.entry(DISCOUNT_15, "¡Ganaste 15% de descuento!"),
            Map.entry(DISCOUNT_20, "¡Ganaste 20% de descuento!"),
            Map.entry(DISCOUNT_25, "¡Ganaste 25% de descuento!"),
            Map.entry(ALFAJOR, "Ganaste 1 alfajor o cuadrado (cheesecake/tiramisú)"),
            Map.entry(CANDLE, "Ganaste una vela"),
            Map.entry(SPARKLER, "Ganaste una bengala"),
            Map.entry(TOPPERS, "Ganaste toppers"),
            Map.entry(NO_PRIZE, "¡Siga participando!"));

    private final CustomerService customerService;
    private final SaleRepository saleRepository;
    private final Clock clock;
    private final IntSupplier random;

    @Autowired
    public RaffleService(CustomerService customerService, SaleRepository saleRepository) {
        this(customerService, saleRepository, Clock.system(ZONE),
                () -> java.util.concurrent.ThreadLocalRandom.current().nextInt(100));
    }

    RaffleService(CustomerService customerService, SaleRepository saleRepository, Clock clock, IntSupplier random) {
        this.customerService = customerService;
        this.saleRepository = saleRepository;
        this.clock = clock;
        this.random = random;
    }

    @Transactional(readOnly = true)
    public RaffleResultResponse roll(UUID customerId) {
        Customer customer = customerService.getEntity(customerId);
        if (customerService.isFirstPurchase(customerId)) {
            return result(WELCOME);
        }
        if (isBirthdayToday(customer)) {
            return result(BIRTHDAY);
        }
        Tier tier = Tier.fromPurchases(saleRepository.countPurchasesByCustomer(customerId));
        return result(spin(tier));
    }

    public boolean isBirthdayToday(Customer customer) {
        return isBirthday(customer, LocalDate.now(clock));
    }

    public static boolean isBirthday(Customer customer, LocalDate today) {
        return customer.getBirthDate() != null
                && MonthDay.from(customer.getBirthDate()).equals(MonthDay.from(today));
    }

    public static LocalDate todayInArgentina() {
        return LocalDate.now(ZONE);
    }

    RafflePrizeType spin(Tier tier) {
        int roll = random.getAsInt();
        int accumulated = 0;
        for (Map.Entry<RafflePrizeType, int[]> entry : WEIGHTS.entrySet()) {
            accumulated += entry.getValue()[tier.ordinal()];
            if (roll < accumulated) {
                return entry.getKey();
            }
        }
        return NO_PRIZE;
    }

    private static RaffleResultResponse result(RafflePrizeType type) {
        return new RaffleResultResponse(type, LABELS.get(type), type.getPercent());
    }
}

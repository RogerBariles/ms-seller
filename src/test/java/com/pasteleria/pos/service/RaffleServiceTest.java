package com.pasteleria.pos.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.pasteleria.pos.domain.entity.Customer;
import com.pasteleria.pos.domain.enums.RafflePrizeType;
import com.pasteleria.pos.dto.RaffleResultResponse;
import com.pasteleria.pos.repository.SaleRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RaffleServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-21T15:00:00Z"), ZONE);

    private CustomerService customerService;
    private SaleRepository saleRepository;
    private final AtomicInteger roll = new AtomicInteger();
    private RaffleService raffleService;
    private Customer customer;

    @BeforeEach
    void setUp() {
        customerService = mock(CustomerService.class);
        saleRepository = mock(SaleRepository.class);
        raffleService = new RaffleService(customerService, saleRepository, CLOCK, roll::get);
        customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setBirthDate(LocalDate.of(1990, 3, 10));
        when(customerService.getEntity(customer.getId())).thenReturn(customer);
    }

    @Test
    void firstPurchaseGetsWelcomeWithoutSpinning() {
        when(customerService.isFirstPurchase(customer.getId())).thenReturn(true);

        RaffleResultResponse result = raffleService.roll(customer.getId());

        assertEquals(RafflePrizeType.WELCOME, result.type());
        assertEquals(new BigDecimal("5"), result.discountPercent());
    }

    @Test
    void birthdayGets25PercentEvenWithBadLuck() {
        customer.setBirthDate(LocalDate.of(1985, 12, 21));
        roll.set(0);

        RaffleResultResponse result = raffleService.roll(customer.getId());

        assertEquals(RafflePrizeType.BIRTHDAY, result.type());
        assertEquals(new BigDecimal("25"), result.discountPercent());
    }

    @Test
    void halfOfTheSpinsAreKeepParticipating() {
        when(saleRepository.countPurchasesByCustomer(customer.getId())).thenReturn(3L);
        roll.set(0);
        assertEquals(RafflePrizeType.NO_PRIZE, raffleService.roll(customer.getId()).type());
        roll.set(49);
        RaffleResultResponse last = raffleService.roll(customer.getId());
        assertEquals(RafflePrizeType.NO_PRIZE, last.type());
        assertNull(last.discountPercent());
    }

    @Test
    void loyalCustomersGetBigDiscountsWhereNewerOnesGetSmallPrizes() {
        // El mismo número (90) es 10% para un cliente con pocas compras y 20% para uno fiel.
        roll.set(90);
        when(saleRepository.countPurchasesByCustomer(customer.getId())).thenReturn(2L);
        assertEquals(RafflePrizeType.DISCOUNT_10, raffleService.roll(customer.getId()).type());
        when(saleRepository.countPurchasesByCustomer(customer.getId())).thenReturn(20L);
        assertEquals(RafflePrizeType.DISCOUNT_20, raffleService.roll(customer.getId()).type());

        // El 25% es rarísimo para uno nuevo (solo el 99) y mucho más probable para uno fiel (93 a 99).
        roll.set(95);
        when(saleRepository.countPurchasesByCustomer(customer.getId())).thenReturn(2L);
        assertEquals(RafflePrizeType.DISCOUNT_15, raffleService.roll(customer.getId()).type());
        when(saleRepository.countPurchasesByCustomer(customer.getId())).thenReturn(20L);
        assertEquals(RafflePrizeType.DISCOUNT_25, raffleService.roll(customer.getId()).type());
    }

    @Test
    void everyTierWeightsAddUpTo100() {
        for (RaffleService.Tier tier : RaffleService.Tier.values()) {
            roll.set(99);
            // el último número siempre tiene que caer en algún premio de la tabla, nunca en el "por las dudas"
            RafflePrizeType last = raffleService.spin(tier);
            assertEquals(RafflePrizeType.DISCOUNT_25, last);
        }
    }

    @Test
    void tiersFollowPurchaseCount() {
        assertEquals(RaffleService.Tier.LOW, RaffleService.Tier.fromPurchases(1));
        assertEquals(RaffleService.Tier.LOW, RaffleService.Tier.fromPurchases(4));
        assertEquals(RaffleService.Tier.MEDIUM, RaffleService.Tier.fromPurchases(5));
        assertEquals(RaffleService.Tier.MEDIUM, RaffleService.Tier.fromPurchases(14));
        assertEquals(RaffleService.Tier.HIGH, RaffleService.Tier.fromPurchases(15));
    }
}

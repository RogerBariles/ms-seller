package com.pasteleria.pos.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pasteleria.pos.domain.entity.Company;
import com.pasteleria.pos.domain.entity.Product;
import com.pasteleria.pos.domain.entity.Sale;
import com.pasteleria.pos.domain.entity.Shift;
import com.pasteleria.pos.domain.entity.User;
import com.pasteleria.pos.domain.enums.PaymentMethod;
import com.pasteleria.pos.domain.enums.ProductCategory;
import com.pasteleria.pos.domain.enums.RafflePrizeType;
import com.pasteleria.pos.domain.enums.SaleStatus;
import com.pasteleria.pos.domain.enums.ShiftStatus;
import com.pasteleria.pos.domain.enums.UserRole;
import com.pasteleria.pos.dto.CreateSaleRequest;
import com.pasteleria.pos.dto.SaleItemRequest;
import com.pasteleria.pos.dto.SaleResponse;
import com.pasteleria.pos.exception.ApiException;
import com.pasteleria.pos.repository.SaleRepository;
import com.pasteleria.pos.security.SecurityUtils;
import com.pasteleria.pos.security.UserPrincipal;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

class SaleServiceTest {

    private SaleRepository saleRepository;
    private ProductService productService;
    private ShiftService shiftService;
    private CashRegisterService cashRegisterService;
    private UserService userService;
    private StockService stockService;
    private ShiftCashMovementService cashMovementService;
    private CustomerService customerService;
    private SaleService saleService;

    private static final UUID SELLER_ID = UUID.randomUUID();
    private static final UUID SELLER_COMPANY_ID = UUID.randomUUID();
    private User seller;
    private CouponService couponService;
    private MockedStatic<SecurityUtils> securityUtilsMock;
    private MockedStatic<SecurityContextHolder> securityContextHolderMock;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        saleRepository = mock(SaleRepository.class);
        productService = mock(ProductService.class);
        shiftService = mock(ShiftService.class);
        cashRegisterService = mock(CashRegisterService.class);
        userService = mock(UserService.class);
        stockService = mock(StockService.class);
        cashMovementService = mock(ShiftCashMovementService.class);
        customerService = mock(CustomerService.class);
        couponService = mock(CouponService.class);
        saleService = new SaleService(
                saleRepository, productService, shiftService, cashRegisterService, userService, stockService,
                cashMovementService, customerService, couponService);

        seller = createSeller();
        UserPrincipal principal = new UserPrincipal(seller);
        when(userService.getUserEntity(SELLER_ID)).thenReturn(seller);

        securityUtilsMock = Mockito.mockStatic(SecurityUtils.class);
        securityUtilsMock.when(SecurityUtils::currentUser).thenReturn(principal);

        Authentication auth = mock(Authentication.class);
        when(auth.getPrincipal()).thenReturn(principal);
        SecurityContext ctx = mock(SecurityContext.class);
        when(ctx.getAuthentication()).thenReturn(auth);

        securityContextHolderMock = Mockito.mockStatic(SecurityContextHolder.class);
        securityContextHolderMock.when(SecurityContextHolder::getContext).thenReturn(ctx);

        when(cashRegisterService.getOpenCashRegisterForToday()).thenReturn(null);
        Shift shift = new Shift();
        shift.setId(UUID.randomUUID());
        when(shiftService.getRequiredShiftForSale(any())).thenReturn(shift);
    }

    @AfterEach
    void tearDown() {
        if (securityUtilsMock != null) {
            securityUtilsMock.close();
        }
        if (securityContextHolderMock != null) {
            securityContextHolderMock.close();
        }
    }

    @Test
    void createSaleAssociatesCustomer() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        com.pasteleria.pos.domain.entity.Customer customer = new com.pasteleria.pos.domain.entity.Customer();
        customer.setId(UUID.randomUUID());
        customer.setFullName("Ana Pérez");
        customer.setDni("30111222");
        when(customerService.getEntity(customer.getId())).thenReturn(customer);

        SaleResponse response = saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.EFECTIVO,
                null, null, null, null, null, customer.getId()));

        assertNotNull(response.customer());
        assertEquals("30111222", response.customer().dni());
    }

    @Test
    void firstPurchaseOfCustomerGetsFivePercentOffInCash() {
        SaleResponse response = sellWithCustomer(true, PaymentMethod.EFECTIVO, null, null);

        assertEquals(new BigDecimal("5.00"), response.customerDiscount());
        assertEquals(new BigDecimal("95.00"), response.total());
        assertEquals(new BigDecimal("5.00"), response.discountTotal());
        assertEquals(new BigDecimal("95.00"), response.cashAmount());
        assertEquals(false, lastCustomer.isWelcomePending());
    }

    @Test
    void welcomeDiscountAppliesOnTopOfOtherDiscountsAndKeepsPartialCash() {
        // 50 en efectivo + 50 con 10% off = 95 -> 5% de bienvenida = 4.75 -> 90.25 (el efectivo de 50 se mantiene)
        SaleResponse response = sellWithCustomer(true, PaymentMethod.TRANSFERENCIA,
                new BigDecimal("10"), new BigDecimal("50"));

        assertEquals(new BigDecimal("4.75"), response.customerDiscount());
        assertEquals(new BigDecimal("90.25"), response.total());
        assertEquals(new BigDecimal("50.00"), response.cashAmount());
    }

    @Test
    void returningCustomerHasNoWelcomeDiscount() {
        SaleResponse response = sellWithCustomer(false, PaymentMethod.EFECTIVO, null, null);

        assertEquals(new BigDecimal("0.00"), response.customerDiscount());
        assertEquals(new BigDecimal("100.00"), response.total());
    }

    @Test
    void manualTotalIsTheFinalTotalAndWelcomeIsOnlyRecorded() {
        // Lista 100 -> bienvenida sugerida 95; el vendedor edita el TOTAL a 90: se cobra 90, no 85.50
        SaleResponse response = sellWithCustomer(true, PaymentMethod.EFECTIVO, null, null, new BigDecimal("90"));

        assertEquals(new BigDecimal("90.00"), response.total());
        assertEquals(new BigDecimal("10.00"), response.discountTotal());
        assertEquals(new BigDecimal("5.00"), response.customerDiscount());
        assertEquals(new BigDecimal("90.00"), response.cashAmount());
    }

    @Test
    void manualTotalAboveSuggestedKeepsWelcomeWithinTotalDiscount() {
        SaleResponse response = sellWithCustomer(true, PaymentMethod.EFECTIVO, null, null, new BigDecimal("98"));

        assertEquals(new BigDecimal("98.00"), response.total());
        assertEquals(new BigDecimal("2.00"), response.customerDiscount());
    }

    /** Venta de $100 de un cliente que ya compró, con premio del sorteo, descuento manual por ítem y cupón opcionales. */
    private SaleResponse sellWithRafflePrize(
            RafflePrizeType prize, java.time.LocalDate birthDate, BigDecimal itemPercentOff, String couponCode) {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        com.pasteleria.pos.domain.entity.Customer customer = new com.pasteleria.pos.domain.entity.Customer();
        customer.setId(UUID.randomUUID());
        customer.setBirthDate(birthDate);
        when(customerService.getEntity(customer.getId())).thenReturn(customer);
        when(customerService.isFirstPurchase(customer.getId())).thenReturn(false);
        if (couponCode != null) {
            com.pasteleria.pos.domain.entity.Coupon coupon = new com.pasteleria.pos.domain.entity.Coupon();
            coupon.setCode(couponCode);
            coupon.setDiscountPercent(new BigDecimal("10"));
            when(couponService.redeem(couponCode)).thenReturn(coupon);
        }
        return saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1,
                        itemPercentOff != null ? com.pasteleria.pos.domain.enums.DiscountType.PERCENTAGE : null,
                        itemPercentOff)),
                PaymentMethod.EFECTIVO, null, null, null, null, null, customer.getId(), couponCode, prize));
    }

    @Test
    void accumulableRafflePrizeStacksWithItemDiscount() {
        SaleResponse response = sellWithRafflePrize(
                RafflePrizeType.DISCOUNT_4, java.time.LocalDate.of(1990, 1, 1), new BigDecimal("10"), null);

        // 100 - 10% ítem = 90; 4% sobre 90 = 3.60
        assertEquals(RafflePrizeType.DISCOUNT_4, response.rafflePrize());
        assertEquals(new BigDecimal("3.60"), response.raffleDiscount());
        assertEquals(new BigDecimal("86.40"), response.total());
        assertEquals(new BigDecimal("13.60"), response.discountTotal());
    }

    @Test
    void exclusiveRafflePrizeReplacesItemDiscount() {
        SaleResponse response = sellWithRafflePrize(
                RafflePrizeType.DISCOUNT_15, java.time.LocalDate.of(1990, 1, 1), new BigDecimal("10"), null);

        // el descuento por ítem se descarta: 15% sobre 100
        assertEquals(RafflePrizeType.DISCOUNT_15, response.rafflePrize());
        assertEquals(new BigDecimal("15.00"), response.raffleDiscount());
        assertEquals(new BigDecimal("85.00"), response.total());
        assertEquals(new BigDecimal("15.00"), response.discountTotal());
    }

    @Test
    void birthdayPrizeAppliesOnlyOnTheRealBirthday() {
        java.time.LocalDate today = RaffleService.todayInArgentina();

        SaleResponse onBirthday = sellWithRafflePrize(RafflePrizeType.BIRTHDAY, today.minusYears(30), null, null);
        assertEquals(RafflePrizeType.BIRTHDAY, onBirthday.rafflePrize());
        assertEquals(new BigDecimal("75.00"), onBirthday.total());

        SaleResponse otherDay = sellWithRafflePrize(RafflePrizeType.BIRTHDAY, today.minusYears(30).plusDays(1), null, null);
        assertEquals(null, otherDay.rafflePrize());
        assertEquals(new BigDecimal("100.00"), otherDay.total());
    }

    @Test
    void rafflePrizeIsIgnoredWithCoupon() {
        SaleResponse response = sellWithRafflePrize(
                RafflePrizeType.DISCOUNT_25, java.time.LocalDate.of(1990, 1, 1), null, "PROMO10");

        assertEquals(null, response.rafflePrize());
        assertEquals(new BigDecimal("0.00"), response.raffleDiscount());
        assertEquals(new BigDecimal("10.00"), response.couponDiscount());
    }

    @Test
    void physicalPrizeDoesNotChangeTheSale() {
        SaleResponse response = sellWithRafflePrize(
                RafflePrizeType.CANDLE, java.time.LocalDate.of(1990, 1, 1), null, null);

        assertEquals(null, response.rafflePrize());
        assertEquals(new BigDecimal("100.00"), response.total());
    }

    private com.pasteleria.pos.domain.entity.Customer lastCustomer;

    private SaleResponse sellWithCustomer(
            boolean firstPurchase, PaymentMethod method, BigDecimal percentOff, BigDecimal cashAmount) {
        return sellWithCustomer(firstPurchase, method, percentOff, cashAmount, null);
    }

    private SaleResponse sellWithCustomer(
            boolean firstPurchase, PaymentMethod method, BigDecimal percentOff, BigDecimal cashAmount,
            BigDecimal manualTotal) {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        com.pasteleria.pos.domain.entity.Customer customer = new com.pasteleria.pos.domain.entity.Customer();
        customer.setId(UUID.randomUUID());
        customer.setFullName("Ana Pérez");
        customer.setDni("30111222");
        when(customerService.getEntity(customer.getId())).thenReturn(customer);
        customer.setWelcomePending(firstPurchase);
        lastCustomer = customer;
        when(customerService.isFirstPurchase(customer.getId())).thenReturn(firstPurchase);

        return saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                method,
                null,
                percentOff != null ? com.pasteleria.pos.domain.enums.DiscountType.PERCENTAGE : null,
                percentOff,
                manualTotal,
                cashAmount,
                customer.getId()));
    }

    @Test
    void writeOffIsNegativeSaleAtCostWithoutCash() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Torta vencida", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SaleResponse response = saleService.createWriteOff(new com.pasteleria.pos.dto.WriteOffRequest(
                List.of(new com.pasteleria.pos.dto.WriteOffRequest.Item(productId, 2)), "  Vencida  "));

        // costo 50 x 2 = -100; la pérdida se cuenta una sola vez (ganancia = -100, no -200)
        assertEquals(PaymentMethod.BAJA, response.paymentMethod());
        assertEquals(new BigDecimal("-100.00"), response.total());
        assertEquals(new BigDecimal("0.00"), response.cashAmount());
        assertEquals(new BigDecimal("0.00"), response.costTotal());
        assertEquals(new BigDecimal("-100.00"), response.profit());
        assertEquals(new BigDecimal("-50.00"), response.items().get(0).unitPrice());
        assertEquals("Vencida", response.detail());
        verify(stockService).deductOnSale(eq(productId), eq(2), any(UUID.class), eq("Baja: Vencida"));
    }

    @Test
    void writeOffRequiresReason() {
        UUID productId = UUID.randomUUID();
        assertThrows(ApiException.class, () -> saleService.createWriteOff(new com.pasteleria.pos.dto.WriteOffRequest(
                List.of(new com.pasteleria.pos.dto.WriteOffRequest.Item(productId, 1)), "   ")));
        verify(stockService, never()).deductOnSale(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any());
    }

    @Test
    void regularSaleCannotUseWriteOffMethod() {
        UUID productId = UUID.randomUUID();
        assertThrows(ApiException.class, () -> saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.BAJA, null, null, null, null, null, null)));
    }

    private com.pasteleria.pos.domain.entity.Coupon coupon(String code, String percent) {
        com.pasteleria.pos.domain.entity.Coupon c = new com.pasteleria.pos.domain.entity.Coupon();
        c.setId(UUID.randomUUID());
        c.setCode(code);
        c.setDiscountPercent(new BigDecimal(percent));
        c.setUsageLimit(10);
        c.setActive(true);
        return c;
    }

    @Test
    void couponReplacesOtherDiscountsAndAppliesToTotal() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(couponService.redeem("promo15")).thenReturn(coupon("PROMO15", "15"));

        // 2 x 100 con 50% por ítem y 10% general: el cupón los quita y aplica 15% sobre 200
        SaleResponse response = saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 2, com.pasteleria.pos.domain.enums.DiscountType.PERCENTAGE, new BigDecimal("50"))),
                PaymentMethod.EFECTIVO, null,
                com.pasteleria.pos.domain.enums.DiscountType.PERCENTAGE, new BigDecimal("10"),
                null, null, null, "promo15"));

        assertEquals("PROMO15", response.couponCode());
        assertEquals(new BigDecimal("30.00"), response.couponDiscount());
        assertEquals(new BigDecimal("170.00"), response.total());
        assertEquals(new BigDecimal("30.00"), response.discountTotal());
        assertEquals(new BigDecimal("0.00"), response.items().get(0).lineDiscount());
    }

    @Test
    void couponIgnoresManualTotalAndWelcome() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);
        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(couponService.redeem("PROMO10")).thenReturn(coupon("PROMO10", "10"));
        com.pasteleria.pos.domain.entity.Customer customer = new com.pasteleria.pos.domain.entity.Customer();
        customer.setId(UUID.randomUUID());
        customer.setWelcomePending(true);
        when(customerService.getEntity(customer.getId())).thenReturn(customer);
        when(customerService.isFirstPurchase(customer.getId())).thenReturn(true);

        SaleResponse response = saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.EFECTIVO, null, null, null,
                new BigDecimal("50"), null, customer.getId(), "PROMO10"));

        assertEquals(new BigDecimal("90.00"), response.total());
        assertEquals(new BigDecimal("0.00"), response.customerDiscount());
        // La bienvenida no se usó: sigue pendiente para la próxima compra
        assertEquals(true, customer.isWelcomePending());
    }

    @Test
    void couponNotAllowedWithPedidosYa() {
        UUID productId = UUID.randomUUID();
        ApiException ex = assertThrows(ApiException.class, () -> saleService.createSale(new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.PEDIDOSYA, null, null, null, null, null, null, "PROMO10")));
        assertEquals("Los cupones no se pueden usar con Pedidos Ya", ex.getMessage());
        verify(couponService, never()).redeem(any());
    }

    @Test
    void cancellingSaleWithCouponReleasesTheUse() {
        com.pasteleria.pos.domain.entity.Coupon promo = coupon("PROMO", "10");
        Sale sale = saleWith(PaymentMethod.TARJETA, BigDecimal.ZERO, shiftWithStatus(ShiftStatus.CLOSED));
        sale.setCoupon(promo);
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));
        when(saleRepository.saveAndFlush(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        saleService.cancelSale(sale.getId(), "Error de carga");

        verify(couponService).release(promo);
    }

    @Test
    void buildItemsWithMatchingCompanySucceeds() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, SELLER_COMPANY_ID, "Product A", true);

        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CreateSaleRequest request = new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.EFECTIVO,
                null, null, null, null, null, null);

        assertDoesNotThrow(() -> saleService.createSale(request));
    }

    @Test
    void buildItemsWithMismatchedCompanyThrows() {
        UUID productId = UUID.randomUUID();
        UUID otherCompanyId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, otherCompanyId, "Other Product", true);

        when(productService.getActiveProduct(productId)).thenReturn(product);

        CreateSaleRequest request = new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.EFECTIVO,
                null, null, null, null, null, null);

        assertThrows(ApiException.class, () -> saleService.createSale(request));
    }

    @Test
    void buildItemsWithNullCompanyProductSkipsValidation() {
        UUID productId = UUID.randomUUID();
        Product product = createProductWithCompany(productId, null, "Birthday Product", true);

        when(productService.getActiveProduct(productId)).thenReturn(product);
        when(saleRepository.save(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CreateSaleRequest request = new CreateSaleRequest(
                List.of(new SaleItemRequest(productId, 1, null, null)),
                PaymentMethod.EFECTIVO,
                null, null, null, null, null, null);

        assertDoesNotThrow(() -> saleService.createSale(request));
    }

    @Test
    void cancelCashSaleRefundsOnItsOpenShiftAndRestoresStock() {
        Shift openShift = shiftWithStatus(ShiftStatus.OPEN);
        Sale sale = saleWith(PaymentMethod.EFECTIVO, new BigDecimal("1500.00"), openShift);
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));
        when(saleRepository.saveAndFlush(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SaleResponse response = saleService.cancelSale(sale.getId(), "  Cliente devolvió la torta  ");

        verify(cashMovementService).registerSaleRefund(
                eq(openShift), eq(new BigDecimal("1500.00")), contains("Cliente devolvió la torta"), eq(seller));
        verify(stockService).restoreOnSaleCancellation(eq(sale), eq(seller), contains("Cliente devolvió la torta"));
        assertEquals(SaleStatus.CANCELLED, response.status());
        assertEquals("Cliente devolvió la torta", response.detail());
        assertNotNull(response.cancelledAt());
        assertEquals("Seller", response.cancelledByName());
    }

    @Test
    void cancelCardSaleDoesNotTouchCash() {
        Sale sale = saleWith(PaymentMethod.TARJETA, BigDecimal.ZERO, shiftWithStatus(ShiftStatus.CLOSED));
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));
        when(saleRepository.saveAndFlush(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));

        SaleResponse response = saleService.cancelSale(sale.getId(), "Error de carga");

        verify(cashMovementService, never()).registerSaleRefund(any(), any(), any(), any());
        verify(stockService).restoreOnSaleCancellation(eq(sale), eq(seller), any());
        assertEquals(SaleStatus.CANCELLED, response.status());
    }

    @Test
    void cancelCashSaleOfClosedShiftUsesAnotherOpenShift() {
        Sale sale = saleWith(PaymentMethod.EFECTIVO, new BigDecimal("800.00"), shiftWithStatus(ShiftStatus.CLOSED));
        Shift currentShift = shiftWithStatus(ShiftStatus.OPEN);
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));
        when(saleRepository.saveAndFlush(any(Sale.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(shiftService.findOpenShiftForCompany(SELLER_ID, SELLER_COMPANY_ID)).thenReturn(Optional.of(currentShift));

        saleService.cancelSale(sale.getId(), "Se anuló al día siguiente");

        verify(cashMovementService).registerSaleRefund(
                eq(currentShift), eq(new BigDecimal("800.00")), any(), eq(seller));
    }

    @Test
    void cancelCashSaleWithoutOpenShiftFailsBeforeTouchingStock() {
        Sale sale = saleWith(PaymentMethod.EFECTIVO, new BigDecimal("800.00"), shiftWithStatus(ShiftStatus.CLOSED));
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));
        when(shiftService.findOpenShiftForCompany(SELLER_ID, SELLER_COMPANY_ID)).thenReturn(Optional.empty());

        assertThrows(ApiException.class, () -> saleService.cancelSale(sale.getId(), "Motivo"));
        verify(stockService, never()).restoreOnSaleCancellation(any(), any(), any());
        assertEquals(SaleStatus.SOLD, sale.getStatus());
    }

    @Test
    void cancelAlreadyCancelledSaleThrows() {
        Sale sale = saleWith(PaymentMethod.EFECTIVO, new BigDecimal("100.00"), shiftWithStatus(ShiftStatus.OPEN));
        sale.setStatus(SaleStatus.CANCELLED);
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));

        assertThrows(ApiException.class, () -> saleService.cancelSale(sale.getId(), "Otra vez"));
        verify(cashMovementService, never()).registerSaleRefund(any(), any(), any(), any());
    }

    @Test
    void cancelWithBlankDetailThrows() {
        Sale sale = saleWith(PaymentMethod.EFECTIVO, new BigDecimal("100.00"), shiftWithStatus(ShiftStatus.OPEN));
        when(saleRepository.findById(sale.getId())).thenReturn(Optional.of(sale));

        assertThrows(ApiException.class, () -> saleService.cancelSale(sale.getId(), "   "));
    }

    private static Shift shiftWithStatus(ShiftStatus status) {
        Shift shift = new Shift();
        shift.setId(UUID.randomUUID());
        shift.setStatus(status);
        return shift;
    }

    private Sale saleWith(PaymentMethod method, BigDecimal cashAmount, Shift shift) {
        Sale sale = new Sale();
        sale.setId(UUID.randomUUID());
        sale.setSeller(seller);
        sale.setCompany(seller.getCompany());
        sale.setShift(shift);
        sale.setPaymentMethod(method);
        sale.setSubtotal(new BigDecimal("1500.00"));
        sale.setDiscountTotal(BigDecimal.ZERO);
        sale.setTotal(new BigDecimal("1500.00"));
        sale.setCashAmount(cashAmount);
        return sale;
    }

    private static Product createProductWithCompany(UUID productId, UUID companyId, String name, boolean active) {
        Product product = new Product();
        product.setId(productId);
        product.setName(name);
        product.setCategory(ProductCategory.TORTAS);
        product.setPrice(new BigDecimal("100.00"));
        product.setPurchasePrice(new BigDecimal("50.00"));
        product.setActive(active);
        if (companyId != null) {
            Company company = new Company();
            company.setId(companyId);
            company.setName("Company");
            company.setActive(true);
            product.setCompany(company);
        }
        return product;
    }

    private static User createSeller() {
        User seller = new User();
        seller.setId(SELLER_ID);
        seller.setName("Seller");
        seller.setUsername("seller");
        seller.setRole(UserRole.SELLER);
        seller.setActive(true);
        if (SELLER_COMPANY_ID != null) {
            Company company = new Company();
            company.setId(SELLER_COMPANY_ID);
            company.setName("Seller Company");
            company.setActive(true);
            seller.setCompany(company);
        }
        return seller;
    }
}

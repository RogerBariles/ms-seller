package com.pasteleria.pos.service;

import com.pasteleria.pos.domain.entity.Coupon;
import com.pasteleria.pos.dto.CouponRequest;
import com.pasteleria.pos.dto.CouponResponse;
import com.pasteleria.pos.exception.ApiException;
import com.pasteleria.pos.repository.CouponRepository;
import com.pasteleria.pos.security.SecurityUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cupones de descuento. Un cupón se puede canjear si está activo, la fecha de hoy
 * (Argentina) está entre la inicial y la final (inclusive) y no llegó al límite de usos.
 */
@Service
public class CouponService {

    static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private final CouponRepository couponRepository;
    private final UserService userService;
    private final Clock clock;

    @Autowired
    public CouponService(CouponRepository couponRepository, UserService userService) {
        this(couponRepository, userService, Clock.system(ZONE));
    }

    CouponService(CouponRepository couponRepository, UserService userService, Clock clock) {
        this.couponRepository = couponRepository;
        this.userService = userService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<CouponResponse> list() {
        LocalDate today = today();
        return couponRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(c -> toResponse(c, today))
                .toList();
    }

    @Transactional
    public CouponResponse create(CouponRequest request) {
        String code = normalizeCode(request.code());
        validateDates(request);
        if (couponRepository.existsByCode(code)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe un cupón con el código " + code);
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        Coupon coupon = new Coupon();
        coupon.setId(UUID.randomUUID());
        coupon.setCode(code);
        coupon.setUsedCount(0);
        coupon.setCreatedBy(userService.getUserEntity(SecurityUtils.currentUser().getId()));
        coupon.setCreatedAt(now);
        apply(coupon, request, now);
        return toResponse(couponRepository.save(coupon), today());
    }

    @Transactional
    public CouponResponse update(UUID id, CouponRequest request) {
        Coupon coupon = couponRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Cupón no encontrado"));
        String code = normalizeCode(request.code());
        validateDates(request);
        if (couponRepository.existsByCodeAndIdNot(code, id)) {
            throw new ApiException(HttpStatus.CONFLICT, "Ya existe un cupón con el código " + code);
        }
        if (request.usageLimit() < coupon.getUsedCount()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "El límite de uso no puede ser menor a los usos que ya tiene (" + coupon.getUsedCount() + ")");
        }
        coupon.setCode(code);
        apply(coupon, request, OffsetDateTime.now(clock));
        return toResponse(couponRepository.save(coupon), today());
    }

    /** Para el botón "Canjear cupón": devuelve el cupón si hoy se puede usar; si no, explica por qué. */
    @Transactional(readOnly = true)
    public CouponResponse validate(String rawCode) {
        Coupon coupon = couponRepository.findByCode(normalizeCode(rawCode))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "El cupón no existe"));
        LocalDate today = today();
        ensureRedeemable(coupon, today);
        return toResponse(coupon, today);
    }

    /** Canjea el cupón en una venta: valida y suma un uso (con la fila bloqueada). */
    @Transactional
    public Coupon redeem(String rawCode) {
        Coupon coupon = couponRepository.findByCodeForUpdate(normalizeCode(rawCode))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "El cupón no existe"));
        ensureRedeemable(coupon, today());
        coupon.setUsedCount(coupon.getUsedCount() + 1);
        return couponRepository.save(coupon);
    }

    /** Devuelve el uso cuando se anula una venta que canjeó el cupón. */
    @Transactional
    public void release(Coupon coupon) {
        Coupon locked = couponRepository.findByIdForUpdate(coupon.getId()).orElse(coupon);
        locked.setUsedCount(Math.max(0, locked.getUsedCount() - 1));
        couponRepository.save(locked);
    }

    public static BigDecimal discountFor(Coupon coupon, BigDecimal total) {
        return total.multiply(coupon.getDiscountPercent())
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
    }

    private void ensureRedeemable(Coupon coupon, LocalDate today) {
        switch (status(coupon, today)) {
            case "INACTIVO" -> throw new ApiException(HttpStatus.BAD_REQUEST, "El cupón " + coupon.getCode() + " está desactivado");
            case "PROGRAMADO" -> throw new ApiException(HttpStatus.BAD_REQUEST,
                    "El cupón " + coupon.getCode() + " todavía no está vigente (desde el " + format(coupon.getStartDate()) + ")");
            case "VENCIDO" -> throw new ApiException(HttpStatus.BAD_REQUEST,
                    "El cupón " + coupon.getCode() + " venció el " + format(coupon.getEndDate()));
            case "AGOTADO" -> throw new ApiException(HttpStatus.BAD_REQUEST,
                    "El cupón " + coupon.getCode() + " ya alcanzó su límite de " + coupon.getUsageLimit() + " usos");
            default -> {
                // VIGENTE
            }
        }
    }

    static String status(Coupon coupon, LocalDate today) {
        if (!coupon.isActive()) return "INACTIVO";
        if (today.isBefore(coupon.getStartDate())) return "PROGRAMADO";
        if (today.isAfter(coupon.getEndDate())) return "VENCIDO";
        if (coupon.getUsedCount() >= coupon.getUsageLimit()) return "AGOTADO";
        return "VIGENTE";
    }

    private static void apply(Coupon coupon, CouponRequest request, OffsetDateTime now) {
        coupon.setStartDate(request.startDate());
        coupon.setEndDate(request.endDate());
        coupon.setUsageLimit(request.usageLimit());
        coupon.setDiscountPercent(request.discountPercent().setScale(2, RoundingMode.HALF_UP));
        coupon.setActive(request.active() == null || request.active());
        coupon.setUpdatedAt(now);
    }

    private static void validateDates(CouponRequest request) {
        if (request.endDate().isBefore(request.startDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "La fecha final no puede ser anterior a la inicial");
        }
    }

    static String normalizeCode(String code) {
        String normalized = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (normalized.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Ingresá el código del cupón");
        }
        return normalized;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static String format(LocalDate date) {
        return String.format("%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
    }

    private static CouponResponse toResponse(Coupon c, LocalDate today) {
        return new CouponResponse(c.getId(), c.getCode(), c.getStartDate(), c.getEndDate(),
                c.getUsageLimit(), c.getUsedCount(), c.getDiscountPercent(), c.isActive(), status(c, today));
    }
}

-- Cupones de descuento (sección Productos > Cupones). Valen en todas las sucursales.
-- El descuento es un porcentaje sobre el total de la venta y no se acumula con otros descuentos.
CREATE TABLE coupons (
    id UUID PRIMARY KEY,
    code VARCHAR(30) NOT NULL UNIQUE,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    usage_limit INTEGER NOT NULL,
    used_count INTEGER NOT NULL DEFAULT 0,
    discount_percent NUMERIC(5, 2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by UUID REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_coupons_dates CHECK (end_date >= start_date),
    CONSTRAINT chk_coupons_limit CHECK (usage_limit > 0 AND used_count >= 0),
    CONSTRAINT chk_coupons_percent CHECK (discount_percent > 0 AND discount_percent < 100)
);

ALTER TABLE sales ADD COLUMN coupon_id UUID REFERENCES coupons(id);
-- Monto descontado por el cupón (ya incluido en discount_total).
ALTER TABLE sales ADD COLUMN coupon_discount NUMERIC(12, 2) NOT NULL DEFAULT 0;
CREATE INDEX idx_sales_coupon_id ON sales(coupon_id);

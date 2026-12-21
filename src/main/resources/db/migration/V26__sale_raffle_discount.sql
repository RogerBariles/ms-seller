-- Descuento ganado en el sorteo o por cumpleaños del cliente. Ya incluido en discount_total; se guarda
-- aparte para reportes. Los premios físicos no se persisten (solo aviso en pantalla).
ALTER TABLE sales ADD COLUMN raffle_discount NUMERIC(12, 2) NOT NULL DEFAULT 0;
ALTER TABLE sales ADD COLUMN raffle_prize VARCHAR(30);

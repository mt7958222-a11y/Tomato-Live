-- Delivery offers table
CREATE TABLE delivery_offers (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,

    order_id BIGINT NOT NULL REFERENCES orders(id),
    rider_id BIGINT NOT NULL REFERENCES riders(id),

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'EXPIRED')),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,

    CONSTRAINT valid_offer_expiry
        CHECK (expires_at > created_at),

    CONSTRAINT unique_order_rider_offer
        UNIQUE (order_id, rider_id)
);

-- Only one pending offer per order at a time
CREATE UNIQUE INDEX idx_one_pending_offer_per_order
ON delivery_offers(order_id)
WHERE status = 'PENDING';

-- Prevent multiple accepted offers for the same order
CREATE UNIQUE INDEX idx_one_accepted_offer_per_order
ON delivery_offers(order_id)
WHERE status = 'ACCEPTED';

-- Indexes for faster dispatch queries
CREATE INDEX idx_delivery_offers_rider_status
ON delivery_offers(rider_id, status);

CREATE INDEX idx_delivery_offers_expiry
ON delivery_offers(expires_at)
WHERE status = 'PENDING';

CREATE INDEX idx_delivery_offers_order
ON delivery_offers(order_id);
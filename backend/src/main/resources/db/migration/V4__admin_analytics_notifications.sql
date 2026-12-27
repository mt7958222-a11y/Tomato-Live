ALTER TABLE orders ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE orders ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();
ALTER TABLE orders ADD COLUMN delivered_at TIMESTAMPTZ;

CREATE TABLE notifications (
  id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  order_id BIGINT REFERENCES orders(id) ON DELETE CASCADE,
  event_type VARCHAR(40) NOT NULL,
  message TEXT NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  read_at TIMESTAMPTZ
);

CREATE INDEX idx_notifications_user_unread
ON notifications(user_id, created_at DESC)
WHERE read_at IS NULL;

CREATE OR REPLACE FUNCTION tomato_order_audit_notify()
RETURNS TRIGGER AS $$
DECLARE
  msg TEXT;
BEGIN
  NEW.updated_at := NOW();

  IF NEW.status = 'DELIVERED' AND OLD.status <> 'DELIVERED' THEN
    NEW.delivered_at := NOW();
  END IF;

  IF NEW.status IS DISTINCT FROM OLD.status THEN
    msg := 'Order #' || NEW.id || ' status changed to ' || REPLACE(NEW.status, '_', ' ');

    INSERT INTO notifications(user_id, order_id, event_type, message)
    VALUES(NEW.customer_id, NEW.id, 'ORDER_STATUS', msg);

    IF NEW.rider_id IS NOT NULL THEN
      INSERT INTO notifications(user_id, order_id, event_type, message)
      VALUES(NEW.rider_id, NEW.id, 'ORDER_STATUS', msg);
    END IF;
  END IF;

  IF NEW.rider_id IS DISTINCT FROM OLD.rider_id AND NEW.rider_id IS NOT NULL THEN
    INSERT INTO notifications(user_id, order_id, event_type, message)
    VALUES(NEW.customer_id, NEW.id, 'RIDER_ASSIGNED',
           'A rider has been assigned to order #' || NEW.id);

    INSERT INTO notifications(user_id, order_id, event_type, message)
    VALUES(NEW.rider_id, NEW.id, 'RIDER_ASSIGNED',
           'You have been assigned to order #' || NEW.id);
  END IF;

  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_order_audit_notify
BEFORE UPDATE ON orders
FOR EACH ROW EXECUTE FUNCTION tomato_order_audit_notify();

CREATE OR REPLACE FUNCTION tomato_order_created_notify()
RETURNS TRIGGER AS $$
BEGIN
  INSERT INTO notifications(user_id, order_id, event_type, message)
  VALUES(NEW.customer_id, NEW.id, 'ORDER_CREATED',
         'Your order #' || NEW.id || ' has been placed');
  RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_order_created_notify
AFTER INSERT ON orders
FOR EACH ROW EXECUTE FUNCTION tomato_order_created_notify();

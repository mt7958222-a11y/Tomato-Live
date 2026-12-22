package com.tomato.live.order;
import static com.tomato.live.order.OrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class OrderStatusTest {
  @Test void legalAndIllegalTransitions() {
    assertTrue(PLACED.allows(ACCEPTED, "RESTAURANT"));
    assertFalse(PLACED.allows(READY, "RESTAURANT"));
    assertFalse(PICKED_UP.allows(CANCELLED, "ADMIN"));
    assertFalse(READY.allows(CANCELLED, "CUSTOMER"));
  }
}

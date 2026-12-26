package com.tomato.live.order;

import static com.tomato.live.order.OrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class OrderStatusTest {

    @Test
    void validRestaurantTransitions() {
        assertTrue(PLACED.allows(ACCEPTED, "RESTAURANT"));
        assertTrue(ACCEPTED.allows(READY, "RESTAURANT"));
    }

    @Test
    void validRiderTransitions() {
        assertTrue(READY.allows(PICKED_UP, "RIDER"));
        assertTrue(PICKED_UP.allows(DELIVERED, "RIDER"));
    }

    @Test
    void invalidRoleTransitions() {
        assertFalse(PLACED.allows(ACCEPTED, "CUSTOMER"));
        assertFalse(PLACED.allows(ACCEPTED, "RIDER"));
        assertFalse(READY.allows(PICKED_UP, "RESTAURANT"));
        assertFalse(PICKED_UP.allows(DELIVERED, "RESTAURANT"));
    }

    @Test
    void customerCancellationRules() {
        assertTrue(PLACED.allows(CANCELLED, "CUSTOMER"));
        assertTrue(ACCEPTED.allows(CANCELLED, "CUSTOMER"));

        assertFalse(READY.allows(CANCELLED, "CUSTOMER"));
        assertFalse(PICKED_UP.allows(CANCELLED, "CUSTOMER"));
        assertFalse(DELIVERED.allows(CANCELLED, "CUSTOMER"));
    }

    @Test
    void restaurantAndAdminCancellationRules() {
        for (String role : new String[]{"RESTAURANT", "ADMIN"}) {
            assertTrue(PLACED.allows(CANCELLED, role));
            assertTrue(ACCEPTED.allows(CANCELLED, role));
            assertTrue(READY.allows(CANCELLED, role));

            assertFalse(PICKED_UP.allows(CANCELLED, role));
            assertFalse(DELIVERED.allows(CANCELLED, role));
        }
    }

    @Test
    void terminalStatesCannotTransition() {
        for (String role : new String[]{
                "CUSTOMER", "RESTAURANT", "RIDER", "ADMIN"
        }) {
            assertFalse(DELIVERED.allows(CANCELLED, role));
            assertFalse(CANCELLED.allows(PLACED, role));
            assertFalse(CANCELLED.allows(ACCEPTED, role));
            assertFalse(CANCELLED.allows(READY, role));
        }
    }

    @Test
    void cannotMoveBackToPlaced() {
        for (OrderStatus status : OrderStatus.values()) {
            assertFalse(status.allows(PLACED, "ADMIN"));
        }
    }
    @Test
void correctRoleButInvalidCurrentStatus() {
    assertFalse(ACCEPTED.allows(ACCEPTED, "RESTAURANT"));
    assertFalse(PLACED.allows(READY, "RESTAURANT"));

    assertFalse(ACCEPTED.allows(PICKED_UP, "RIDER"));
    assertFalse(READY.allows(DELIVERED, "RIDER"));
    assertFalse(ACCEPTED.allows(READY, "CUSTOMER"));
}

}
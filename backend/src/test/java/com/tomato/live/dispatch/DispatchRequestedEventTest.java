package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class DispatchRequestedEventTest {

    @Test
    void createsEventWithOrderId() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(123L);

        assertEquals(123L, event.orderId());
    }

    @Test
    void supportsZeroOrderId() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(0L);

        assertEquals(0L, event.orderId());
    }

    @Test
    void supportsNegativeOrderId() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(-1L);

        assertEquals(-1L, event.orderId());
    }

    @Test
    void eventsWithSameOrderIdAreEqual() {
        DispatchRequestedEvent first = new DispatchRequestedEvent(123L);
        DispatchRequestedEvent second = new DispatchRequestedEvent(123L);

        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    void eventsWithDifferentOrderIdsAreNotEqual() {
        DispatchRequestedEvent first = new DispatchRequestedEvent(123L);
        DispatchRequestedEvent second = new DispatchRequestedEvent(456L);

        assertNotEquals(first, second);
    }

    @Test
    void hasReadableStringRepresentation() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(123L);

        assertEquals("DispatchRequestedEvent[orderId=123]", event.toString());
    }
}
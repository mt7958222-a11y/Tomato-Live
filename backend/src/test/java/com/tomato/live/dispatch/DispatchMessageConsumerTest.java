package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DispatchMessageConsumerTest {

    @Mock
    DispatchService dispatchService;

    private DispatchMessageConsumer consumer;

    @BeforeEach
    void setUp() {
        consumer = new DispatchMessageConsumer(dispatchService);
    }

    @Test
    void consumesDispatchRequestSuccessfully() {
        consumer.consumeDispatchRequest(123L);

        verify(dispatchService).dispatchOrder(123L);
    }

    @Test
    void passesCorrectOrderIdToDispatchService() {
        consumer.consumeDispatchRequest(999L);

        verify(dispatchService).dispatchOrder(999L);
    }

    @Test
    void propagatesDispatchServiceException() {
        doThrow(new RuntimeException("Dispatch failed"))
                .when(dispatchService).dispatchOrder(123L);

        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> consumer.consumeDispatchRequest(123L)
        );

        assertEquals("Dispatch failed", exception.getMessage());
        verify(dispatchService).dispatchOrder(123L);
    }

    @Test
    void propagatesNullPointerExceptionForNullOrderId() {
        assertThrows(
                NullPointerException.class,
                () -> consumer.consumeDispatchRequest(null)
        );

        verifyNoInteractions(dispatchService);
    }
}
package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(MockitoExtension.class)
class OfferRetryJobTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statementSpec;

    @Mock
    JdbcClient.MappedQuerySpec<Long> mappedQuerySpec;

    @Mock
    DispatchService dispatch;

    private OfferRetryJob job;

    @BeforeEach
    void setUp() {
        job = new OfferRetryJob(db, dispatch);

        when(db.sql(anyString())).thenReturn(statementSpec);
        when(statementSpec.query(Long.class)).thenReturn(mappedQuerySpec);
    }

    @Test
    void dispatchesEveryUnassignedReadyOrder() {
        when(mappedQuerySpec.list()).thenReturn(List.of(1L, 2L, 3L));

        job.retryUnassigned();

        verify(dispatch).dispatchOrder(1L);
        verify(dispatch).dispatchOrder(2L);
        verify(dispatch).dispatchOrder(3L);
        verify(dispatch, times(3)).dispatchOrder(anyLong());
    }

    @Test
    void doesNothingWhenNoOrdersAreFound() {
        when(mappedQuerySpec.list()).thenReturn(List.of());

        job.retryUnassigned();

        verifyNoInteractions(dispatch);
    }

    @Test
    void queriesDatabaseForRetryableOrders() {
        when(mappedQuerySpec.list()).thenReturn(List.of());

        job.retryUnassigned();

        verify(db).sql(anyString());
        verify(statementSpec).query(Long.class);
        verify(mappedQuerySpec).list();
    }

    @Test
    void propagatesDatabaseException() {
        when(mappedQuerySpec.list())
                .thenThrow(new RuntimeException("Database unavailable"));

        assertThrows(RuntimeException.class, () -> job.retryUnassigned());

        verifyNoInteractions(dispatch);
    }

    @Test
    void propagatesDispatchException() {
        when(mappedQuerySpec.list()).thenReturn(List.of(10L));

        doThrow(new RuntimeException("Dispatch failed"))
                .when(dispatch).dispatchOrder(10L);

        assertThrows(RuntimeException.class, () -> job.retryUnassigned());

        verify(dispatch).dispatchOrder(10L);
    }
}
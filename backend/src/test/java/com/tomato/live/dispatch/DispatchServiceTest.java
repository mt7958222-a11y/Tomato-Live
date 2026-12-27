package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.sql.ResultSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.tomato.live.location.RiderLocationService;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DispatchServiceTest {

    @Mock
    JdbcClient db;

    @Mock
    RiderGeoService riderGeoService;

    @Mock
    RiderLocationService riderLocationService;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.MappedQuerySpec<Object> mappedQuery;

    @Mock
    JdbcClient.MappedQuerySpec<Boolean> booleanQuery;

    @Mock
    ResultSet resultSet;

    private DispatchService service;

    @BeforeEach
    void setUp() {
        service = new DispatchService(
                db,
                riderGeoService,
                riderLocationService
        );
    }

    private void mockOrder(String status, Long riderId) throws Exception {

        AtomicReference<Object> order = new AtomicReference<>();

        when(db.sql(contains("SELECT o.id, o.status, o.rider_id")))
                .thenReturn(statement);

        when(statement.param("orderId", 10L))
                .thenReturn(statement);

        when(statement.query(any(RowMapper.class)))
                .thenAnswer(invocation -> {
                    RowMapper<?> mapper = invocation.getArgument(0);

                    when(resultSet.getLong("id")).thenReturn(10L);
                    when(resultSet.getString("status")).thenReturn(status);
                    when(resultSet.getObject("rider_id")).thenReturn(riderId);
                    when(resultSet.getDouble("lat")).thenReturn(26.84);
                    when(resultSet.getDouble("lng")).thenReturn(80.94);

                    order.set(mapper.mapRow(resultSet, 0));

                    return mappedQuery;
                });

        when(mappedQuery.optional())
                .thenAnswer(invocation -> Optional.ofNullable(order.get()));
    }

    private void mockReadyOrderWithNoActiveOffer() throws Exception {

        mockOrder("READY", null);

        when(db.sql(contains("UPDATE delivery_offers")))
                .thenReturn(statement);

        when(statement.update()).thenReturn(0);

        when(db.sql(contains("SELECT EXISTS")))
                .thenReturn(statement);

        when(statement.query(Boolean.class))
                .thenReturn(booleanQuery);

        when(booleanQuery.single()).thenReturn(false);
    }

    private void mockEligibleRider(long riderId) {

        when(riderGeoService.findNearbyRiders(
                26.84, 80.94, 10.0
        )).thenReturn(List.of(riderId));

        when(riderLocationService.isRiderOnline(riderId))
                .thenReturn(true);

        // Rider exists.
        JdbcClient.StatementSpec riderStatement =
                mock(JdbcClient.StatementSpec.class);

        @SuppressWarnings("unchecked")
        JdbcClient.MappedQuerySpec<Long> riderQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        when(db.sql(contains("FROM riders")))
                .thenReturn(riderStatement);

        when(riderStatement.param("riderId", riderId))
                .thenReturn(riderStatement);

        when(riderStatement.query(Long.class))
                .thenReturn(riderQuery);

        when(riderQuery.optional())
                .thenReturn(Optional.of(riderId));

        // Rider has not previously handled this order.
        JdbcClient.StatementSpec handledStatement =
                mock(JdbcClient.StatementSpec.class);

        JdbcClient.MappedQuerySpec<Boolean> handledQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        when(db.sql(contains("'DECLINED'")))
                .thenReturn(handledStatement);

        when(handledStatement.param("orderId", 10L))
                .thenReturn(handledStatement);

        when(handledStatement.param("riderId", riderId))
                .thenReturn(handledStatement);

        when(handledStatement.query(Boolean.class))
                .thenReturn(handledQuery);

        when(handledQuery.single()).thenReturn(false);
    }

    private void mockRiderCapacity(long riderId, int pendingCount,
                                   boolean hasCapacity) {

        JdbcClient.StatementSpec countStatement =
                mock(JdbcClient.StatementSpec.class);

        JdbcClient.MappedQuerySpec<Integer> countQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        when(db.sql(contains("SELECT COUNT(*)")))
                .thenReturn(countStatement);

        when(countStatement.param("riderId", riderId))
                .thenReturn(countStatement);

        when(countStatement.query(Integer.class))
                .thenReturn(countQuery);

        when(countQuery.single()).thenReturn(pendingCount);

        JdbcClient.StatementSpec capacityStatement =
                mock(JdbcClient.StatementSpec.class);

        JdbcClient.MappedQuerySpec<Boolean> capacityQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        when(db.sql(contains("active_load +")))
                .thenReturn(capacityStatement);

        when(capacityStatement.param("riderId", riderId))
                .thenReturn(capacityStatement);

        when(capacityStatement.param("pendingCount", pendingCount))
                .thenReturn(capacityStatement);

        when(capacityStatement.query(Boolean.class))
                .thenReturn(capacityQuery);

        when(capacityQuery.single()).thenReturn(hasCapacity);
    }

    @Test
    void skipsDispatchWhenOrderDoesNotExist() {

        when(db.sql(contains("SELECT o.id, o.status, o.rider_id")))
                .thenReturn(statement);

        when(statement.param("orderId", 10L))
                .thenReturn(statement);

        when(statement.query(any(RowMapper.class)))
                .thenReturn(mappedQuery);

        when(mappedQuery.optional())
                .thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verifyNoInteractions(riderGeoService);
        verifyNoInteractions(riderLocationService);
    }

    @Test
    void skipsDispatchWhenOrderIsNotReady() throws Exception {

        mockOrder("PLACED", null);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(db, times(1)).sql(any(String.class));
        verifyNoInteractions(riderGeoService);
        verifyNoInteractions(riderLocationService);
    }

    @Test
    void skipsDispatchWhenOrderAlreadyHasRider() throws Exception {

        mockOrder("READY", 25L);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(db, times(1)).sql(any(String.class));
        verifyNoInteractions(riderGeoService);
        verifyNoInteractions(riderLocationService);
    }

    @Test
    void skipsDispatchWhenActiveOfferAlreadyExists() throws Exception {

        mockOrder("READY", null);

        when(db.sql(contains("UPDATE delivery_offers")))
                .thenReturn(statement);

        when(statement.update()).thenReturn(0);

        when(db.sql(contains("SELECT EXISTS")))
                .thenReturn(statement);

        when(statement.query(Boolean.class))
                .thenReturn(booleanQuery);

        when(booleanQuery.single()).thenReturn(true);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verifyNoInteractions(riderGeoService);
        verifyNoInteractions(riderLocationService);
    }

    @Test
    void skipsDispatchWhenNoNearbyRidersFound() throws Exception {

        mockReadyOrderWithNoActiveOffer();

        when(riderGeoService.findNearbyRiders(
                26.84, 80.94, 10.0
        )).thenReturn(List.of());

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderGeoService).findNearbyRiders(
                26.84, 80.94, 10.0
        );

        verifyNoInteractions(riderLocationService);
    }

    @Test
    void skipsOfflineRider() throws Exception {

        mockReadyOrderWithNoActiveOffer();

        when(riderGeoService.findNearbyRiders(
                26.84, 80.94, 10.0
        )).thenReturn(List.of(55L));

        when(riderLocationService.isRiderOnline(55L))
                .thenReturn(false);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderLocationService).isRiderOnline(55L);

        verify(db, times(3)).sql(any(String.class));
    }

    @Test
    void skipsRiderWhenRiderDoesNotExistInDatabase() throws Exception {

        mockReadyOrderWithNoActiveOffer();

        when(riderGeoService.findNearbyRiders(
                26.84, 80.94, 10.0
        )).thenReturn(List.of(55L));

        when(riderLocationService.isRiderOnline(55L))
                .thenReturn(true);

        JdbcClient.StatementSpec riderStatement =
                mock(JdbcClient.StatementSpec.class);

        @SuppressWarnings("unchecked")
        JdbcClient.MappedQuerySpec<Long> riderQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        when(db.sql(contains("FROM riders")))
                .thenReturn(riderStatement);

        when(riderStatement.param("riderId", 55L))
                .thenReturn(riderStatement);

        when(riderStatement.query(Long.class))
                .thenReturn(riderQuery);

        when(riderQuery.optional())
                .thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderLocationService).isRiderOnline(55L);
        verify(db, never()).sql(contains("INSERT INTO delivery_offers"));
    }

    @Test
    void skipsRiderWhoAlreadyHandledOrder() throws Exception {

        mockReadyOrderWithNoActiveOffer();
        mockEligibleRider(55L);

        JdbcClient.MappedQuerySpec<Boolean> handledQuery =
                mock(JdbcClient.MappedQuerySpec.class);

        JdbcClient.StatementSpec handledStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("'DECLINED'")))
                .thenReturn(handledStatement);

        when(handledStatement.param("orderId", 10L))
                .thenReturn(handledStatement);

        when(handledStatement.param("riderId", 55L))
                .thenReturn(handledStatement);

        when(handledStatement.query(Boolean.class))
                .thenReturn(handledQuery);

        when(handledQuery.single()).thenReturn(true);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderLocationService).isRiderOnline(55L);
        verify(db, never()).sql(contains("INSERT INTO delivery_offers"));
    }

    @Test
    void skipsRiderWhoHasReachedCapacity() throws Exception {

        mockReadyOrderWithNoActiveOffer();
        mockEligibleRider(55L);
        mockRiderCapacity(55L, 1, false);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderLocationService).isRiderOnline(55L);
        verify(db, never()).sql(contains("INSERT INTO delivery_offers"));
    }

    @Test
    void createsOfferForEligibleRider() throws Exception {

        mockReadyOrderWithNoActiveOffer();
        mockEligibleRider(56L);
        mockRiderCapacity(56L, 0, true);

        // Renewing an expired offer: no matching expired offer.
        JdbcClient.StatementSpec renewStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("created_at = NOW()")))
                .thenReturn(renewStatement);

        when(renewStatement.param("orderId", 10L))
                .thenReturn(renewStatement);

        when(renewStatement.param("riderId", 56L))
                .thenReturn(renewStatement);

        when(renewStatement.param("expirySeconds", 30))
                .thenReturn(renewStatement);

        when(renewStatement.update()).thenReturn(0);

        // Insert a new offer.
        JdbcClient.StatementSpec insertStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("INSERT INTO delivery_offers")))
                .thenReturn(insertStatement);

        when(insertStatement.param("orderId", 10L))
                .thenReturn(insertStatement);

        when(insertStatement.param("riderId", 56L))
                .thenReturn(insertStatement);

        when(insertStatement.param("expirySeconds", 30))
                .thenReturn(insertStatement);

        when(insertStatement.update()).thenReturn(1);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(riderLocationService).isRiderOnline(56L);
        verify(db).sql(contains("INSERT INTO delivery_offers"));
    }

    @Test
    void renewsExpiredOfferForEligibleRider() throws Exception {

        mockReadyOrderWithNoActiveOffer();
        mockEligibleRider(57L);
        mockRiderCapacity(57L, 0, true);

        JdbcClient.StatementSpec renewStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("created_at = NOW()")))
                .thenReturn(renewStatement);

        when(renewStatement.param("orderId", 10L))
                .thenReturn(renewStatement);

        when(renewStatement.param("riderId", 57L))
                .thenReturn(renewStatement);

        when(renewStatement.param("expirySeconds", 30))
                .thenReturn(renewStatement);

        when(renewStatement.update()).thenReturn(1);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(renewStatement).update();
        verify(db, never()).sql(contains("INSERT INTO delivery_offers"));
    }

    @Test
    void handlesOfferInsertionConflict() throws Exception {

        mockReadyOrderWithNoActiveOffer();
        mockEligibleRider(58L);
        mockRiderCapacity(58L, 0, true);

        JdbcClient.StatementSpec renewStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("created_at = NOW()")))
                .thenReturn(renewStatement);

        when(renewStatement.param("orderId", 10L))
                .thenReturn(renewStatement);

        when(renewStatement.param("riderId", 58L))
                .thenReturn(renewStatement);

        when(renewStatement.param("expirySeconds", 30))
                .thenReturn(renewStatement);

        when(renewStatement.update()).thenReturn(0);

        JdbcClient.StatementSpec insertStatement =
                mock(JdbcClient.StatementSpec.class);

        when(db.sql(contains("INSERT INTO delivery_offers")))
                .thenReturn(insertStatement);

        when(insertStatement.param("orderId", 10L))
                .thenReturn(insertStatement);

        when(insertStatement.param("riderId", 58L))
                .thenReturn(insertStatement);

        when(insertStatement.param("expirySeconds", 30))
                .thenReturn(insertStatement);

        when(insertStatement.update()).thenReturn(0);

        assertDoesNotThrow(() -> service.dispatchOrder(10L));

        verify(insertStatement).update();
    }
    @Test
void rejectsNonPositiveOfferExpiry() {
    org.junit.jupiter.api.Assertions.assertThrows(
            IllegalArgumentException.class,
            () -> new DispatchService(null, null, null, 0)
    );
}
}

package com.tomato.live.order;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.jdbc.core.simple.JdbcClient;

@ExtendWith(MockitoExtension.class)
class RestaurantControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.ResultQuerySpec resultQuery;

    private RestaurantController controller;

    @BeforeEach
    void setUp() {
        controller = new RestaurantController(db);

        when(db.sql(anyString())).thenReturn(statement);
        when(statement.query()).thenReturn(resultQuery);
    }

    @Test
    void listReturnsRestaurants() {
        List<Map<String, Object>> restaurants = List.of(
                Map.of("id", 10L, "name", "Restaurant One"),
                Map.of("id", 20L, "name", "Restaurant Two")
        );

        when(resultQuery.listOfRows()).thenReturn(restaurants);

        List<Map<String, Object>> result = controller.list();

        assertEquals(2, result.size());
        assertEquals(10L, result.get(0).get("id"));
        assertEquals("Restaurant One", result.get(0).get("name"));
        assertEquals("Restaurant Two", result.get(1).get("name"));

        verify(db).sql(contains("select r.id, u.name"));
        verify(statement).query();
        verify(resultQuery).listOfRows();
    }

    @Test
    void listReturnsEmptyListWhenNoRestaurantsExist() {
        when(resultQuery.listOfRows()).thenReturn(List.of());

        List<Map<String, Object>> result = controller.list();

        assertNotNull(result);
        assertTrue(result.isEmpty());

        verify(resultQuery).listOfRows();
    }

    @Test
    void listUsesDescendingOrderAndLimit100() {
        when(resultQuery.listOfRows()).thenReturn(List.of());

        controller.list();

        verify(db).sql(contains("order by r.id desc limit 100"));
    }
}
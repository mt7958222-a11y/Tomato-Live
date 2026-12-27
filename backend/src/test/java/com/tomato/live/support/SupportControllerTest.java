package com.tomato.live.support;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.util.Map;
import java.util.Optional;

import com.tomato.live.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(MockitoExtension.class)
class SupportControllerTest {

    @Mock
    JdbcClient db;

    @Mock
    JdbcClient.StatementSpec statement;

    @Mock
    JdbcClient.MappedQuerySpec<Map<String, Object>> mappedQuery;

    @Mock
    Jwt jwt;

    private SupportController controller;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();

        server = MockRestServiceServer.bindTo(builder).build();

        controller = new SupportController(
                db, "test-api-key", "test-model", builder);

        lenient().when(db.sql(anyString())).thenReturn(statement);
        lenient().when(statement.params(any(Object[].class))).thenReturn(statement);
        lenient().when(statement.query(any(RowMapper.class))).thenReturn(mappedQuery);

        lenient().when(jwt.getClaimAsString("role")).thenReturn("CUSTOMER");
        lenient().when(jwt.getSubject()).thenReturn("42");
    }

    private Map<String, Object> ownedOrder() {
        return Map.of(
                "id", 7L,
                "status", "READY",
                "paid", true,
                "rider_id", 9L,
                "total", 12000L,
                "delivery_latitude", 26.8,
                "delivery_longitude", 80.9
        );
    }

    @Test
    void customerReceivesGroundedFallbackForOwnedOrder() {
        when(mappedQuery.optional()).thenReturn(Optional.of(ownedOrder()));

        server.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andRespond(withServerError());

        Map<String, Object> response = controller.ask(
                jwt, new SupportController.AskRequest(7L, "Where is my order?"));

        assertEquals(7L, response.get("order_id"));
        assertEquals("GROUNDED_FALLBACK", response.get("source"));
        assertEquals(true, response.get("grounded_in_order_data"));
        assertTrue(((String) response.get("answer")).contains("Rider 9"));

        server.verify();
        verify(db).sql(contains("customer_id = ?"));
    }

    @Test
    void groqSuccessfulResponseReturnsAiAnswer() {
        when(mappedQuery.optional()).thenReturn(Optional.of(ownedOrder()));

        server.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-api-key"))
                .andRespond(withSuccess("""
                        {
                          "choices": [
                            {
                              "message": {
                                "content": "Your order is ready and rider 9 is assigned."
                              }
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        Map<String, Object> response = controller.ask(
                jwt, new SupportController.AskRequest(7L, "What is my order status?"));

        assertEquals("GROQ_AI", response.get("source"));
        assertEquals(
                "Your order is ready and rider 9 is assigned.",
                response.get("answer"));
        assertEquals(true, response.get("grounded_in_order_data"));

        server.verify();
    }

    @Test
    void groqFailureReturnsGroundedFallback() {
        when(mappedQuery.optional()).thenReturn(Optional.of(ownedOrder()));

        server.expect(requestTo("https://api.groq.com/openai/v1/chat/completions"))
                .andRespond(withServerError());

        Map<String, Object> response = controller.ask(
                jwt, new SupportController.AskRequest(7L, "Where is my order?"));

        assertEquals("GROUNDED_FALLBACK", response.get("source"));
        assertTrue(((String) response.get("answer")).contains("Rider 9"));

        server.verify();
    }

    @Test
    void nonCustomerRoleIsForbiddenBeforeDatabaseLookup() {
        when(jwt.getClaimAsString("role")).thenReturn("RIDER");

        assertThrows(
                ApiException.class,
                () -> controller.ask(
                        jwt,
                        new SupportController.AskRequest(7L, "Where is my order?")));

        verifyNoInteractions(db);
    }

    @Test
    void orderNotOwnedOrMissingReturnsNotFound() {
        when(mappedQuery.optional()).thenReturn(Optional.empty());

        assertThrows(
                ApiException.class,
                () -> controller.ask(
                        jwt,
                        new SupportController.AskRequest(999L, "Where is my order?")));
    }

    @Test
    void unassignedOrderDoesNotInventRiderOrEta() {

        controller = new SupportController(
        db, "", "test-model", RestClient.builder());
        when(mappedQuery.optional()).thenReturn(Optional.of(Map.of(

                "id", 8L,
                "status", "READY",
                "paid", true,
                "total", 12000L,
                "delivery_latitude", 26.8,
                "delivery_longitude", 80.9
        )));

        Map<String, Object> response = controller.ask(
                jwt,
                new SupportController.AskRequest(8L, "When will it arrive?"));

        String answer = (String) response.get("answer");

        assertTrue(answer.contains("no rider is assigned"));
        assertTrue(answer.contains("not available"));
        assertFalse(answer.contains("ETA is 10"));
    }
}
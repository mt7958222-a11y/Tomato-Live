package com.tomato.live.config;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;

class RabbitMQConfigTest {

    private RabbitMQConfig config;

    @BeforeEach
    void setUp() {
        config = new RabbitMQConfig();
    }

    @Test
    void hasCorrectQueueName() {
        assertEquals("tomato.dispatch.queue",
                RabbitMQConfig.DISPATCH_QUEUE);
    }

    @Test
    void hasCorrectExchangeName() {
        assertEquals("tomato.dispatch.exchange",
                RabbitMQConfig.DISPATCH_EXCHANGE);
    }

    @Test
    void hasCorrectRoutingKey() {
        assertEquals("tomato.dispatch",
                RabbitMQConfig.DISPATCH_ROUTING_KEY);
    }

    @Test
    void createsDurableDispatchQueue() {
        Queue queue = config.dispatchQueue();

        assertNotNull(queue);
        assertEquals(RabbitMQConfig.DISPATCH_QUEUE, queue.getName());
        assertTrue(queue.isDurable());
        assertFalse(queue.isExclusive());
        assertFalse(queue.isAutoDelete());
    }

    @Test
    void createsDurableDirectExchange() {
        DirectExchange exchange = config.dispatchExchange();

        assertNotNull(exchange);
        assertEquals(RabbitMQConfig.DISPATCH_EXCHANGE,
                exchange.getName());
        assertTrue(exchange.isDurable());
        assertFalse(exchange.isAutoDelete());
    }

    @Test
    void createsCorrectDispatchBinding() {
        Queue queue = config.dispatchQueue();
        DirectExchange exchange = config.dispatchExchange();

        Binding binding = config.dispatchBinding(queue, exchange);

        assertNotNull(binding);
        assertEquals(RabbitMQConfig.DISPATCH_ROUTING_KEY,
                binding.getRoutingKey());
        assertEquals(RabbitMQConfig.DISPATCH_QUEUE,
                binding.getDestination());
        assertEquals(Binding.DestinationType.QUEUE,
                binding.getDestinationType());
        assertEquals(RabbitMQConfig.DISPATCH_EXCHANGE,
                binding.getExchange());
    }
}
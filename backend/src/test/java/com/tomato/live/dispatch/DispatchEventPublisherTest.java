package com.tomato.live.dispatch;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.tomato.live.config.RabbitMQConfig;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

@ExtendWith(MockitoExtension.class)
class DispatchEventPublisherTest {

    @Mock
    RabbitTemplate rabbitTemplate;

    private DispatchEventPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new DispatchEventPublisher(rabbitTemplate);
    }

    @Test
    void publishesDispatchRequestSuccessfully() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(123L);

        publisher.publishDispatchRequest(event);

        verify(rabbitTemplate).convertAndSend(
                RabbitMQConfig.DISPATCH_EXCHANGE,
                RabbitMQConfig.DISPATCH_ROUTING_KEY,
                123L
        );
    }

    @Test
    void publishesCorrectOrderId() {
        DispatchRequestedEvent event = new DispatchRequestedEvent(999L);

        publisher.publishDispatchRequest(event);

        verify(rabbitTemplate).convertAndSend(
                RabbitMQConfig.DISPATCH_EXCHANGE,
                RabbitMQConfig.DISPATCH_ROUTING_KEY,
                999L
        );
    }

    @Test
    void throwsExceptionWhenEventIsNull() {
        assertThrows(
                NullPointerException.class,
                () -> publisher.publishDispatchRequest(null)
        );

        verifyNoInteractions(rabbitTemplate);
    }
}
package com.tomato.live.dispatch;

import com.tomato.live.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class DispatchEventPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(DispatchEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public DispatchEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publishDispatchRequest(DispatchRequestedEvent event) {

        rabbitTemplate.convertAndSend(
                RabbitMQConfig.DISPATCH_EXCHANGE,
                RabbitMQConfig.DISPATCH_ROUTING_KEY,
                event.orderId()
        );

        log.info(
                "Dispatch request published for order ID: {}",
                event.orderId()
        );
    }
}
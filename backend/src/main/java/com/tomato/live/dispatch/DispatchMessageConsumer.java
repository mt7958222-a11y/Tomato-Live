package com.tomato.live.dispatch;

import com.tomato.live.config.RabbitMQConfig;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class DispatchMessageConsumer {

    private static final Logger log =
            LoggerFactory.getLogger(DispatchMessageConsumer.class);

    private final DispatchService dispatchService;

    public DispatchMessageConsumer(DispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    @RabbitListener(queues = RabbitMQConfig.DISPATCH_QUEUE)
    public void consumeDispatchRequest(Long orderId) {

        log.info("Received dispatch request for order {}", orderId);

        try {
            dispatchService.dispatchOrder(orderId);
        } catch (Exception exception) {
            log.error(
                    "Dispatch failed for order {}",
                    orderId,
                    exception
            );

            throw exception;
        }
    }
}
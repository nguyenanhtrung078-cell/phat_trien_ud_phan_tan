package com.notificationservice.listener;

import com.notificationservice.dto.NotificationPayload;
import com.notificationservice.dto.StatusMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderStatusListener {

    private final SimpMessagingTemplate messagingTemplate;

    @RabbitListener(queues = "${rabbitmq.queue.order-status}")
    public void handleStatusUpdate(StatusMessage statusMessage) {
        log.info("[Notification] Received status update: {} -> {} for order {}",
                statusMessage.getOldStatus(),
                statusMessage.getNewStatus(),
                statusMessage.getOrderCode());

        String type = resolveType(statusMessage.getNewStatus());

        NotificationPayload payload = NotificationPayload.builder()
                .orderId(statusMessage.getOrderId())
                .orderCode(statusMessage.getOrderCode())
                .customerName(statusMessage.getCustomerName())
                .status(statusMessage.getNewStatus())
                .previousStatus(statusMessage.getOldStatus())
                .message(statusMessage.getMessage())
                .type(type)
                .timestamp(statusMessage.getTimestamp())
                .build();

        // Broadcast to ALL subscribers
        messagingTemplate.convertAndSend("/topic/order-status", payload);
        log.info("[Notification] Pushed to /topic/order-status for order: {}", statusMessage.getOrderCode());

        // Also push to per-order topic (clients can subscribe to specific order)
        messagingTemplate.convertAndSend("/topic/order/" + statusMessage.getOrderCode(), payload);
        log.info("[Notification] Pushed to /topic/order/{}", statusMessage.getOrderCode());
    }

    private String resolveType(String status) {
        return switch (status) {
            case "COMPLETED" -> "ORDER_COMPLETED";
            case "FAILED", "CANCELLED" -> "ORDER_FAILED";
            default -> "ORDER_UPDATE";
        };
    }
}

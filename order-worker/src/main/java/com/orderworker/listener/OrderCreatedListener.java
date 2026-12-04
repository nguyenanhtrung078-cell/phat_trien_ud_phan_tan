package com.orderworker.listener;

import com.orderworker.dto.OrderMessage;
import com.orderworker.dto.StatusMessage;
import com.orderworker.model.Order;
import com.orderworker.service.OrderStatusUpdater;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCreatedListener {

    private final OrderStatusUpdater orderStatusUpdater;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing-key.order-status}")
    private String orderStatusRoutingKey;

    @Value("${order.processing.delay-ms:3000}")
    private long processingDelayMs;

    @RabbitListener(queues = "${rabbitmq.queue.order-created}")
    public void handleOrderCreated(OrderMessage message) {
        log.info("[Worker] Received order: {} (id={}) from customer: {}",
                message.getOrderCode(), message.getOrderId(), message.getCustomerName());

        String currentStatus = "PENDING";

        try {
            // 1. Transition: Pending -> Processing (committed immediately)
            LocalDateTime processingAt = orderStatusUpdater.updateStatus(
                    message.getOrderCode(), Order.OrderStatus.PROCESSING, null);
            currentStatus = "PROCESSING";
            publishStatusUpdate(message, "PENDING", "PROCESSING",
                    "Order " + message.getOrderCode() + " is being processed.",
                    null, processingAt);

            // 2. Simulate business processing & validate order
            log.info("[Worker] Processing order {} ...", message.getOrderCode());
            Thread.sleep(processingDelayMs);
            validateOrderForFulfillment(message);

            // 3. Transition: Processing -> Completed (committed immediately)
            LocalDateTime completedAt = orderStatusUpdater.updateStatus(
                    message.getOrderCode(), Order.OrderStatus.COMPLETED, null);
            publishStatusUpdate(message, "PROCESSING", "COMPLETED",
                    "Order " + message.getOrderCode() + " completed! Total: $" + message.getTotalAmount(),
                    null, completedAt);

            log.info("[Worker] Order {} completed successfully.", message.getOrderCode());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            String error = "Order processing was interrupted.";
            log.error("[Worker] {}", error);
            markFailedAndPublish(message, currentStatus, error);
        } catch (IllegalArgumentException e) {
            // Business / validation error -> mark Failed, do not requeue
            String error = e.getMessage();
            log.warn("[Worker] Order {} failed validation: {}", message.getOrderCode(), error);
            markFailedAndPublish(message, currentStatus, error);
        } catch (Exception e) {
            String error = "Unexpected error: " + e.getMessage();
            log.error("[Worker] Error processing order {}: {}", message.getOrderCode(), error, e);
            markFailedAndPublish(message, currentStatus, error);
        }
    }

    private void validateOrderForFulfillment(OrderMessage message) {
        if (message.getItems() == null || message.getItems().isEmpty()) {
            throw new IllegalArgumentException("Order has no items.");
        }
        if (message.getTotalAmount() == null || message.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Order total amount must be greater than 0.");
        }
        for (OrderMessage.OrderItemDto item : message.getItems()) {
            if (item.getQuantity() == null || item.getQuantity() <= 0) {
                throw new IllegalArgumentException("Invalid quantity for product: " + item.getProductName());
            }
            if (item.getQuantity() > 1000) {
                throw new IllegalArgumentException(
                        "Insufficient stock for '" + item.getProductName() + "' (requested " + item.getQuantity() + ", max 1000).");
            }
            String nameUpper = item.getProductName() == null ? "" : item.getProductName().toUpperCase();
            if (nameUpper.contains("FAIL") || nameUpper.contains("INVALID")) {
                throw new IllegalArgumentException(
                        "Payment or inventory check failed for product: " + item.getProductName());
            }
        }
    }

    private void markFailedAndPublish(OrderMessage message, String previousStatus, String errorReason) {
        try {
            LocalDateTime failedAt = orderStatusUpdater.updateStatus(
                    message.getOrderCode(), Order.OrderStatus.FAILED, errorReason);
            publishStatusUpdate(message, previousStatus, "FAILED",
                    "Order " + message.getOrderCode() + " failed: " + errorReason,
                    errorReason, failedAt);
        } catch (Exception dbEx) {
            log.error("[Worker] Failed to persist FAILED status for {}: {}", message.getOrderCode(), dbEx.getMessage(), dbEx);
        }
    }

    private void publishStatusUpdate(OrderMessage order,
                                     String oldStatus,
                                     String newStatus,
                                     String msg,
                                     String errorMessage,
                                     LocalDateTime updatedAt) {
        StatusMessage statusMsg = StatusMessage.builder()
                .orderId(order.getOrderId())
                .orderCode(order.getOrderCode())
                .customerName(order.getCustomerName())
                .customerEmail(order.getCustomerEmail())
                .oldStatus(oldStatus)
                .newStatus(newStatus)
                .message(msg)
                .errorMessage(errorMessage)
                .updatedAt(updatedAt)
                .timestamp(updatedAt)
                .build();

        rabbitTemplate.convertAndSend(exchange, orderStatusRoutingKey, statusMsg);
        log.info("[Worker] Status update published: orderId={} ({}) {} -> {}",
                order.getOrderId(), order.getOrderCode(), oldStatus, newStatus);
    }
}

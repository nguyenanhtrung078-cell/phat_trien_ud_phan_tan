package com.orderworker.listener;

import com.orderworker.dto.OrderMessage;
import com.orderworker.dto.StatusMessage;
import com.orderworker.model.Order;
import com.orderworker.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderCreatedListener {

    private final OrderRepository orderRepository;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing-key.order-status}")
    private String orderStatusRoutingKey;

    @Value("${order.processing.delay-ms:3000}")
    private long processingDelayMs;

    @RabbitListener(queues = "${rabbitmq.queue.order-created}")
    @Transactional
    public void handleOrderCreated(OrderMessage message) {
        log.info("[Worker] Received order: {} from customer: {}", message.getOrderCode(), message.getCustomerName());

        try {
            // 1. Update order to PROCESSING
            updateOrderStatus(message.getOrderCode(), Order.OrderStatus.PROCESSING);
            publishStatusUpdate(message, "PENDING", "PROCESSING",
                    "Your order " + message.getOrderCode() + " is being processed.");

            // 2. Simulate business processing time
            log.info("[Worker] Processing order {} ...", message.getOrderCode());
            Thread.sleep(processingDelayMs);

            // 3. Mark COMPLETED
            updateOrderStatus(message.getOrderCode(), Order.OrderStatus.COMPLETED);
            publishStatusUpdate(message, "PROCESSING", "COMPLETED",
                    "Your order " + message.getOrderCode() + " has been completed! Total: $" + message.getTotalAmount());

            log.info("[Worker] Order {} completed successfully.", message.getOrderCode());

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("[Worker] Order processing interrupted: {}", message.getOrderCode());
            updateOrderStatus(message.getOrderCode(), Order.OrderStatus.FAILED);
            publishStatusUpdate(message, "PROCESSING", "FAILED",
                    "Order " + message.getOrderCode() + " processing was interrupted.");
        } catch (Exception e) {
            log.error("[Worker] Error processing order {}: {}", message.getOrderCode(), e.getMessage(), e);
            updateOrderStatus(message.getOrderCode(), Order.OrderStatus.FAILED);
            publishStatusUpdate(message, "PROCESSING", "FAILED",
                    "Order " + message.getOrderCode() + " processing failed: " + e.getMessage());
            throw e;
        }
    }

    private void updateOrderStatus(String orderCode, Order.OrderStatus newStatus) {
        orderRepository.findByOrderCode(orderCode).ifPresentOrElse(order -> {
            order.setStatus(newStatus);
            order.setUpdatedAt(LocalDateTime.now());
            orderRepository.save(order);
            log.info("[Worker] Order {} status updated to {}", orderCode, newStatus);
        }, () -> log.warn("[Worker] Order {} not found in DB", orderCode));
    }

    private void publishStatusUpdate(OrderMessage order, String oldStatus, String newStatus, String msg) {
        StatusMessage statusMsg = StatusMessage.builder()
                .orderId(order.getOrderId())
                .orderCode(order.getOrderCode())
                .customerName(order.getCustomerName())
                .customerEmail(order.getCustomerEmail())
                .oldStatus(oldStatus)
                .newStatus(newStatus)
                .message(msg)
                .timestamp(LocalDateTime.now())
                .build();

        rabbitTemplate.convertAndSend(exchange, orderStatusRoutingKey, statusMsg);
        log.info("[Worker] Status update published: {} -> {} for order {}", oldStatus, newStatus, order.getOrderCode());
    }
}

package com.orderworker.service;

import com.orderworker.model.Order;
import com.orderworker.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStatusUpdater {

    private final OrderRepository orderRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public LocalDateTime updateStatus(String orderCode, Order.OrderStatus newStatus, String errorMessage) {
        LocalDateTime updatedAt = LocalDateTime.now();
        Order order = orderRepository.findByOrderCode(orderCode)
                .orElseThrow(() -> new IllegalStateException("Order not found in DB: " + orderCode));
        order.setStatus(newStatus);
        order.setErrorMessage(errorMessage);
        order.setUpdatedAt(updatedAt);
        orderRepository.save(order);
        log.info("[Worker] Order {} (id={}) status committed to {}", orderCode, order.getId(), newStatus);
        return updatedAt;
    }
}

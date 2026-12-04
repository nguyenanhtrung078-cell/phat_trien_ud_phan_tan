package com.orderapi.service;

import com.orderapi.dto.CreateOrderRequest;
import com.orderapi.dto.OrderMessage;
import com.orderapi.dto.OrderResponse;
import com.orderapi.model.Order;
import com.orderapi.model.OrderItem;
import com.orderapi.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final RabbitTemplate rabbitTemplate;

    @Value("${rabbitmq.exchange}")
    private String exchange;

    @Value("${rabbitmq.routing-key.order-created}")
    private String orderCreatedRoutingKey;

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        log.info("Creating order for customer: {}", request.getCustomerName());

        // Build order items
        List<OrderItem> items = request.getItems().stream().map(itemReq -> {
            BigDecimal subtotal = itemReq.getUnitPrice().multiply(BigDecimal.valueOf(itemReq.getQuantity()));
            return OrderItem.builder()
                    .productName(itemReq.getProductName())
                    .quantity(itemReq.getQuantity())
                    .unitPrice(itemReq.getUnitPrice())
                    .subtotal(subtotal)
                    .build();
        }).collect(Collectors.toList());

        BigDecimal totalAmount = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Order order = Order.builder()
                .orderCode("ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .customerName(request.getCustomerName())
                .customerEmail(request.getCustomerEmail())
                .status(Order.OrderStatus.PENDING)
                .totalAmount(totalAmount)
                .notes(request.getNotes())
                .createdAt(request.getCreatedAt() != null ? request.getCreatedAt() : LocalDateTime.now())
                .build();

        order = orderRepository.save(order);

        // Link items to order
        for (OrderItem item : items) {
            item.setOrder(order);
        }
        order.getItems().addAll(items);
        order = orderRepository.save(order);

        log.info("Order created: {} (id={}) with status PENDING", order.getOrderCode(), order.getId());

        // Publish to RabbitMQ only after the DB transaction commits so Worker sees the saved row
        OrderMessage message = buildOrderMessage(order);
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    rabbitTemplate.convertAndSend(exchange, orderCreatedRoutingKey, message);
                    log.info("Order message published to RabbitMQ after commit: {}", message.getOrderCode());
                }
            });
        } else {
            rabbitTemplate.convertAndSend(exchange, orderCreatedRoutingKey, message);
            log.info("Order message published to RabbitMQ: {}", message.getOrderCode());
        }

        return OrderResponse.from(order);
    }

    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(OrderResponse::from)
                .collect(Collectors.toList());
    }

    public OrderResponse getOrderById(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Order not found with id: " + id));
        return OrderResponse.from(order);
    }

    public OrderResponse getOrderByCode(String code) {
        Order order = orderRepository.findByOrderCode(code)
                .orElseThrow(() -> new RuntimeException("Order not found with code: " + code));
        return OrderResponse.from(order);
    }

    private OrderMessage buildOrderMessage(Order order) {
        List<OrderMessage.OrderItemDto> itemDtos = order.getItems().stream()
                .map(item -> OrderMessage.OrderItemDto.builder()
                        .productName(item.getProductName())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .subtotal(item.getSubtotal())
                        .build())
                .collect(Collectors.toList());

        return OrderMessage.builder()
                .orderId(order.getId())
                .orderCode(order.getOrderCode())
                .customerName(order.getCustomerName())
                .customerEmail(order.getCustomerEmail())
                .status(order.getStatus().name())
                .totalAmount(order.getTotalAmount())
                .items(itemDtos)
                .timestamp(LocalDateTime.now())
                .build();
    }
}

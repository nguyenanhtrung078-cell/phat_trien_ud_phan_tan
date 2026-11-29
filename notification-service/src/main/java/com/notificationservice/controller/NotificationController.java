package com.notificationservice.controller;

import com.notificationservice.dto.NotificationPayload;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class NotificationController {

    private final SimpMessagingTemplate messagingTemplate;

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "notification-service"));
    }

    // Test endpoint: manually push a notification via REST
    @PostMapping("/api/notify/test")
    public ResponseEntity<Map<String, String>> testNotify(@RequestBody NotificationPayload payload) {
        payload.setTimestamp(LocalDateTime.now());
        messagingTemplate.convertAndSend("/topic/order-status", payload);
        return ResponseEntity.ok(Map.of("message", "Notification sent to /topic/order-status"));
    }

    // Client can send a message to /app/subscribe and get a confirmation
    @MessageMapping("/subscribe")
    @SendTo("/topic/order-status")
    public NotificationPayload onSubscribe() {
        return NotificationPayload.builder()
                .type("CONNECTED")
                .message("Connected to Notification Service. Listening for order updates...")
                .timestamp(LocalDateTime.now())
                .build();
    }
}

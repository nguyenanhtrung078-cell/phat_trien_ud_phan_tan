package com.notificationservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationPayload {
    private Long orderId;
    private String orderCode;
    private String customerName;
    private String status;
    private String previousStatus;
    private String message;
    private String errorMessage;
    private String type;
    private LocalDateTime updatedAt;
    private LocalDateTime timestamp;
}

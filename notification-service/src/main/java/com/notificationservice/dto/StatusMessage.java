package com.notificationservice.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class StatusMessage {
    private Long orderId;
    private String orderCode;
    private String customerName;
    private String customerEmail;
    private String oldStatus;
    private String newStatus;
    private String message;
    private String errorMessage;
    private LocalDateTime updatedAt;
    private LocalDateTime timestamp;
}

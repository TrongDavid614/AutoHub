package com.autohub.core.ai.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatRequest {

    @NotBlank(message = "Nội dung câu hỏi không được để trống")
    private String prompt;

    private Long consultationId;

    private Long contextCarId;

    private String contextCarName;

    private Long contextAccessoryId;

    private String contextAccessoryName;

    private Boolean awaitingAccessoryOrder;

    private String contextAccessoryOrderCode;

    private Boolean transactionConfirmed;

    private Boolean transactionCancelled;

    private String pendingTransactionType;

    private String pendingTransactionPrompt;

    private String sessionId;
}

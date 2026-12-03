import { useState, useEffect, useCallback } from 'react';
import { useCartStore } from '@/store/useCartStore';
import type { AiChatMessage, PendingTransaction } from '@/types/ai.types';
import { aiConsultantService } from '../services/ai-consultant.service';

export interface AiConfirmTransactionOptions {
  transactionConfirmed?: boolean;
  transactionCancelled?: boolean;
  pendingTransactionType?: string;
  pendingTransactionPrompt?: string;
}

export interface UseAiConsultantResult {
  messages: AiChatMessage[];
  isLoading: boolean;
  isSending: boolean;
  error: string | null;
  sendMessage: (
    promptText: string,
    contextCarId?: number,
    contextCarName?: string,
    confirmOptions?: AiConfirmTransactionOptions
  ) => Promise<void>;
  confirmPendingTransaction: (
    pending: PendingTransaction,
    contextCarId?: number,
    contextCarName?: string
  ) => void;
  cancelPendingTransaction: (
    pending: PendingTransaction,
    contextCarId?: number,
    contextCarName?: string
  ) => void;
  refetch: () => Promise<void>;
}

export const useAiConsultant = (): UseAiConsultantResult => {
  const [messages, setMessages] = useState<AiChatMessage[]>([]);
  const [isLoading, setIsLoading] = useState<boolean>(true);
  const [isSending, setIsSending] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);

  const fetchHistory = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const data = await aiConsultantService.getInitialMessages();
      setMessages(data);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : 'Không thể kết nối đến Trợ lý ảo AI';
      setError(msg);
    } finally {
      setIsLoading(false);
    }
  }, []);

  const sendMessage = useCallback(
    async (
      promptText: string,
      contextCarId?: number,
      contextCarName?: string,
      confirmOptions?: AiConfirmTransactionOptions
    ) => {
      if (!promptText.trim()) return;

      // Tự động tìm xe trong ngữ cảnh gần nhất nếu không truyền thủ công
      let resolvedCarId = contextCarId;
      let resolvedCarName = contextCarName;

      if (!resolvedCarName) {
        const latestWithCar = [...messages].reverse().find((m) => m.recommendedVehicle);
        if (latestWithCar?.recommendedVehicle) {
          resolvedCarId = latestWithCar.recommendedVehicle.variantId;
          resolvedCarName = latestWithCar.recommendedVehicle.name;
        }
      }

      const latestAiMsg = [...messages].reverse().find((m) => m.sender === 'AI');
      let resolvedTxConfirm = confirmOptions;
      if (!resolvedTxConfirm && latestAiMsg?.pendingTransaction) {
        const lower = promptText.trim().toLowerCase();
        if (lower === 'xác nhận' || lower === 'xac nhan') {
          resolvedTxConfirm = {
            transactionConfirmed: true,
            pendingTransactionType: latestAiMsg.pendingTransaction.transactionType,
            pendingTransactionPrompt: latestAiMsg.pendingTransaction.actionPrompt,
          };
        } else if (lower === 'hủy' || lower === 'huy' || lower === 'hủy giao dịch') {
          resolvedTxConfirm = {
            transactionCancelled: true,
            pendingTransactionType: latestAiMsg.pendingTransaction.transactionType,
          };
        }
      }
      const awaitingAccessoryOrder = Boolean(
        latestAiMsg?.content &&
          (latestAiMsg.content.includes('THÔNG TIN ĐẶT HÀNG PHỤ KIỆN') ||
            latestAiMsg.content.includes('CHỌN PHỤ KIỆN ĐỂ ĐẶT HÀNG'))
      );

      let resolvedAccessoryId: number | undefined;
      let resolvedAccessoryName: string | undefined;
      if (latestAiMsg?.recommendedAccessory) {
        resolvedAccessoryId = latestAiMsg.recommendedAccessory.accessoryId;
        resolvedAccessoryName = latestAiMsg.recommendedAccessory.name;
      } else {
        const latestAccessoryMsg = [...messages]
          .reverse()
          .find(
            (m) =>
              m.uiBlockType === 'ACCESSORY_LIST' ||
              (Boolean(m.recommendedAccessory) && !m.recommendedVehicle)
          );
        if (latestAccessoryMsg?.recommendedAccessory && awaitingAccessoryOrder) {
          resolvedAccessoryId = latestAccessoryMsg.recommendedAccessory.accessoryId;
          resolvedAccessoryName = latestAccessoryMsg.recommendedAccessory.name;
        }
      }

      let contextAccessoryOrderCode: string | undefined;
      if (
        latestAiMsg?.content &&
        !latestAiMsg.content.includes('XÁC NHẬN THANH TOÁN ĐƠN PHỤ KIỆN THÀNH CÔNG')
      ) {
        const orderCodeMatch = latestAiMsg.content.match(/#?(AH-ACC-\d{4}-\d+)/i);
        if (orderCodeMatch) {
          contextAccessoryOrderCode = orderCodeMatch[1].toUpperCase();
        }
      }

      const userTime = new Intl.DateTimeFormat('vi-VN', {
        hour: '2-digit',
        minute: '2-digit',
      }).format(new Date());

      const userMsg: AiChatMessage = {
        id: `user-${Date.now()}`,
        sender: 'USER',
        senderTitle: 'Quý khách (VIP Member)',
        timestamp: userTime,
        avatarText: 'VK',
        content: promptText,
      };

      setMessages((prev) => [...prev, userMsg]);
      setIsSending(true);

      try {
        const aiReply = await aiConsultantService.sendMessage(
          promptText,
          resolvedCarId,
          resolvedCarName,
          {
            contextAccessoryId: resolvedAccessoryId,
            contextAccessoryName: resolvedAccessoryName,
            awaitingAccessoryOrder,
            contextAccessoryOrderCode,
            transactionConfirmed: resolvedTxConfirm?.transactionConfirmed,
            transactionCancelled: resolvedTxConfirm?.transactionCancelled,
            pendingTransactionType: resolvedTxConfirm?.pendingTransactionType,
            pendingTransactionPrompt: resolvedTxConfirm?.pendingTransactionPrompt,
          }
        );
        setMessages((prev) => [...prev, aiReply]);
        if (aiReply.content?.includes('ĐÃ THÊM PHỤ KIỆN VÀO GIỎ HÀNG')) {
          void useCartStore.getState().fetchCartFromServer();
        }
      } catch (err: unknown) {
        const errorMsg = err instanceof Error ? err.message : 'Lỗi khi gửi yêu cầu đến AI';
        setMessages((prev) => [
          ...prev,
          {
            id: `err-${Date.now()}`,
            sender: 'AI',
            senderTitle: 'AutoHub AI',
            timestamp: userTime,
            content: `Xin lỗi quý khách, hệ thống ghi nhận lỗi: ${errorMsg}. Vui lòng thử lại sau giây lát.`,
          },
        ]);
      } finally {
        setIsSending(false);
      }
    },
    [messages]
  );

  const confirmPendingTransaction = useCallback(
    (pending: PendingTransaction, contextCarId?: number, contextCarName?: string) => {
      void sendMessage('Xác nhận', contextCarId, contextCarName, {
        transactionConfirmed: true,
        pendingTransactionType: pending.transactionType,
        pendingTransactionPrompt: pending.actionPrompt,
      });
    },
    [sendMessage]
  );

  const cancelPendingTransaction = useCallback(
    (pending: PendingTransaction, contextCarId?: number, contextCarName?: string) => {
      void sendMessage('Hủy', contextCarId, contextCarName, {
        transactionCancelled: true,
        pendingTransactionType: pending.transactionType,
      });
    },
    [sendMessage]
  );

  useEffect(() => {
    let isMounted = true;

    aiConsultantService
      .getInitialMessages()
      .then((data) => {
        if (isMounted) {
          setMessages(data);
          setIsLoading(false);
        }
      })
      .catch((err: unknown) => {
        if (isMounted) {
          const msg = err instanceof Error ? err.message : 'Không thể kết nối đến Trợ lý ảo AI';
          setError(msg);
          setIsLoading(false);
        }
      });

    return () => {
      isMounted = false;
    };
  }, []);

  return {
    messages,
    isLoading,
    isSending,
    error,
    sendMessage,
    confirmPendingTransaction,
    cancelPendingTransaction,
    refetch: fetchHistory,
  };
};

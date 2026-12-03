import { useState, useEffect, useCallback } from 'react';
import { useCartStore } from '@/store/useCartStore';
import type { AiChatMessage } from '@/types/ai.types';
import { aiConsultantService } from '../services/ai-consultant.service';

export interface UseAiConsultantResult {
  messages: AiChatMessage[];
  isLoading: boolean;
  isSending: boolean;
  error: string | null;
  sendMessage: (promptText: string, contextCarId?: number, contextCarName?: string) => Promise<void>;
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
    async (promptText: string, contextCarId?: number, contextCarName?: string) => {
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
    refetch: fetchHistory,
  };
};

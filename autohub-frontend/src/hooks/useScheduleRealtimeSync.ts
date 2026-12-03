import { useEffect, useRef } from 'react';
import { API_CONFIG } from '@/config/api.config';
import { useAuthStore } from '@/store/useAuthStore';

const CHANNEL_NAME = 'autohub-schedule-sync';

export function notifyLocalScheduleSync() {
  if (typeof BroadcastChannel !== 'undefined') {
    try {
      const ch = new BroadcastChannel(CHANNEL_NAME);
      ch.postMessage({ type: 'SCHEDULE_UPDATED', ts: Date.now() });
      ch.close();
    } catch {
      // Ignore if BroadcastChannel unavailable
    }
  }
}

/**
 * Keeps Staff & Admin shift schedules synchronized in real time via:
 * 1. Authenticated Server-Sent Events (SSE) stream (/staff/schedules/stream)
 * 2. Cross-tab BroadcastChannel + window focus/visibility refresh
 * 3. Lightweight 10s fallback background poll
 */
export function useScheduleRealtimeSync(onSync: () => void, enabled = true) {
  const onSyncRef = useRef(onSync);
  onSyncRef.current = onSync;

  useEffect(() => {
    if (!enabled) return;

    let cancelled = false;
    let abortCtrl: AbortController | null = null;
    let reconnectTimer: ReturnType<typeof setTimeout> | null = null;

    const connectSse = async () => {
      if (cancelled) return;
      const token = useAuthStore.getState().accessToken;
      if (!token) return;

      abortCtrl = new AbortController();
      try {
        const res = await fetch(`${API_CONFIG.BASE_URL}/staff/schedules/stream`, {
          method: 'GET',
          headers: {
            Authorization: `Bearer ${token}`,
            Accept: 'text/event-stream',
          },
          credentials: 'include',
          signal: abortCtrl.signal,
        });

        if (!res.ok || !res.body) {
          throw new Error(`SSE HTTP ${res.status}`);
        }

        const reader = res.body.getReader();
        const decoder = new TextDecoder('utf-8');
        let buffer = '';

        while (!cancelled) {
          const { value, done } = await reader.read();
          if (done) break;
          buffer += decoder.decode(value, { stream: true });

          const frames = buffer.split('\n\n');
          buffer = frames.pop() || '';
          for (const frame of frames) {
            if (frame.includes('event:schedule-updated') || frame.includes('event: schedule-updated')) {
              onSyncRef.current();
            }
          }
        }
      } catch {
        // Reconnect silently on network drop unless unmounted
      }

      if (!cancelled) {
        reconnectTimer = setTimeout(connectSse, 5000);
      }
    };

    connectSse();

    let channel: BroadcastChannel | null = null;
    if (typeof BroadcastChannel !== 'undefined') {
      try {
        channel = new BroadcastChannel(CHANNEL_NAME);
        channel.onmessage = () => onSyncRef.current();
      } catch {
        channel = null;
      }
    }

    const handleVisibleOrFocus = () => {
      if (document.visibilityState === 'visible') {
        onSyncRef.current();
      }
    };
    window.addEventListener('focus', handleVisibleOrFocus);
    document.addEventListener('visibilitychange', handleVisibleOrFocus);

    const pollInterval = setInterval(() => {
      if (document.visibilityState === 'visible') {
        onSyncRef.current();
      }
    }, 10000);

    return () => {
      cancelled = true;
      abortCtrl?.abort();
      if (reconnectTimer) clearTimeout(reconnectTimer);
      channel?.close();
      window.removeEventListener('focus', handleVisibleOrFocus);
      document.removeEventListener('visibilitychange', handleVisibleOrFocus);
      clearInterval(pollInterval);
    };
  }, [enabled]);
}

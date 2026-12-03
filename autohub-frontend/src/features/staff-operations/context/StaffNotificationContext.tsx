import React, { useState, useEffect, useRef, useCallback } from 'react';
import { BellRing, X } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { StaffNotificationContext } from '@/features/staff-operations/hooks/useStaffNotifications';
import { staffService } from '@/features/staff-operations/services/staff.service';
import type { StaffNotificationItem, StaffNotificationsResponse } from '@/types/staff.types';

const SEEN_STORAGE_KEY = 'autohub_staff_seen_notifications_v1';
const POLL_INTERVAL_MS = 40_000;

const loadSeenIdsFromStorage = (): Set<string> => {
  try {
    const raw = window.localStorage.getItem(SEEN_STORAGE_KEY);
    if (!raw) return new Set();
    const parsed: unknown = JSON.parse(raw);
    if (!Array.isArray(parsed)) return new Set();
    return new Set(parsed.filter((item): item is string => typeof item === 'string'));
  } catch {
    return new Set();
  }
};

const saveSeenIdsToStorage = (ids: Set<string>) => {
  try {
    const trimmed = Array.from(ids).slice(-200);
    window.localStorage.setItem(SEEN_STORAGE_KEY, JSON.stringify(trimmed));
  } catch {
    // Ignore storage quota errors
  }
};

export const StaffNotificationProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const navigate = useNavigate();
  const [notifications, setNotifications] = useState<StaffNotificationsResponse | null>(null);
  const [seenIds, setSeenIds] = useState<Set<string>>(() => loadSeenIdsFromStorage());
  const [hasNewAlert, setHasNewAlert] = useState(false);
  const [toastItem, setToastItem] = useState<StaffNotificationItem | null>(null);

  const etagRef = useRef<string | null>(null);
  const knownIdsRef = useRef<Set<string> | null>(null);
  const seenIdsRef = useRef<Set<string>>(seenIds);
  const abortControllerRef = useRef<AbortController | null>(null);

  useEffect(() => {
    seenIdsRef.current = seenIds;
  }, [seenIds]);

  const fetchLatest = useCallback(async (isInitial = false) => {
    if (document.visibilityState === 'hidden') return;

    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;

    try {
      const result = await staffService.getWorkspaceNotifications(etagRef.current, controller.signal);
      if (result.notModified || !result.data) {
        return;
      }

      const payload = result.data;
      if (payload.etag) {
        etagRef.current = payload.etag;
      }
      setNotifications(payload);

      const currentIds = new Set(payload.items.map((item) => item.id));
      if (!isInitial && knownIdsRef.current !== null) {
        const newlyArrived = payload.items.find(
          (item) => !knownIdsRef.current?.has(item.id) && !seenIdsRef.current.has(item.id)
        );
        if (newlyArrived) {
          setHasNewAlert(true);
          setToastItem(newlyArrived);
        }
      }
      knownIdsRef.current = currentIds;
    } catch {
      // Keep previous notifications silently when network temporarily drops
    }
  }, []);

  useEffect(() => {
    void fetchLatest(true);

    let intervalId: number | null = null;
    const startPolling = () => {
      if (intervalId !== null) window.clearInterval(intervalId);
      if (document.visibilityState === 'visible') {
        intervalId = window.setInterval(() => {
          void fetchLatest(false);
        }, POLL_INTERVAL_MS);
      }
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState === 'visible') {
        void fetchLatest(false);
        startPolling();
      } else if (intervalId !== null) {
        window.clearInterval(intervalId);
        intervalId = null;
      }
    };

    startPolling();
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      if (intervalId !== null) window.clearInterval(intervalId);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
      abortControllerRef.current?.abort();
    };
  }, [fetchLatest]);

  useEffect(() => {
    if (!toastItem) return;
    const timer = window.setTimeout(() => {
      setToastItem(null);
    }, 6000);
    return () => window.clearTimeout(timer);
  }, [toastItem]);

  const markSeen = useCallback((id: string) => {
    setSeenIds((prev) => {
      if (prev.has(id)) return prev;
      const next = new Set(prev);
      next.add(id);
      saveSeenIdsToStorage(next);
      return next;
    });
    setHasNewAlert(false);
  }, []);

  const markAllSeen = useCallback(() => {
    setHasNewAlert(false);
    setToastItem(null);
    if (!notifications?.items?.length) return;
    setSeenIds((prev) => {
      const next = new Set(prev);
      for (const item of notifications.items) {
        next.add(item.id);
      }
      saveSeenIdsToStorage(next);
      return next;
    });
  }, [notifications]);

  const refreshNotifications = useCallback(async () => {
    etagRef.current = null;
    await fetchLatest(false);
  }, [fetchLatest]);

  return (
    <StaffNotificationContext.Provider
      value={{
        notifications,
        seenIds,
        hasNewAlert,
        markSeen,
        markAllSeen,
        refreshNotifications,
      }}
    >
      {children}
      {toastItem && (
        <div className="fixed bottom-5 right-5 z-50 max-w-sm bg-[var(--surface)] border border-[var(--accent)]/50 rounded-[var(--radius)] shadow-xl p-3.5 flex items-start gap-3 animate-fadeIn">
          <div className="w-8 h-8 rounded-[var(--radius-sm)] bg-[var(--accent-soft)] text-[var(--accent)] flex items-center justify-center shrink-0">
            <BellRing className="w-4 h-4" />
          </div>
          <button
            type="button"
            onClick={() => {
              markSeen(toastItem.id);
              setToastItem(null);
              navigate(toastItem.targetPath);
            }}
            className="flex-1 text-left min-w-0 cursor-pointer"
          >
            <div className="text-[11px] font-semibold text-[var(--accent)] uppercase tracking-wide">
              Nhiệm vụ mới • {toastItem.badgeLabel}
            </div>
            <div className="text-[13px] font-semibold text-[var(--text)] truncate mt-0.5">
              {toastItem.title}
            </div>
            <div className="text-[12px] text-[var(--text-muted)] truncate">
              {toastItem.subtitle}
            </div>
          </button>
          <button
            type="button"
            onClick={() => setToastItem(null)}
            className="text-[var(--text-muted)] hover:text-[var(--text)] cursor-pointer p-0.5"
            aria-label="Đóng thông báo mới"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}
    </StaffNotificationContext.Provider>
  );
};


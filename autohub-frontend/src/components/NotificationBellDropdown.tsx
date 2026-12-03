import React, { useState, useEffect, useRef } from 'react';
import { Link } from 'react-router-dom';
import { Bell, CheckCheck, Clock, ArrowRight } from 'lucide-react';
import { cn } from '@/lib/utils';

export interface SharedNotificationItem {
  id: string;
  title: string;
  subtitle: string;
  badgeLabel: string;
  priorityGroup: 'RED' | 'NORMAL';
  targetPath: string;
  dueAt?: string | null;
  overdue?: boolean;
}

export interface NotificationBellDropdownProps {
  title: string;
  count: number;
  countSuffix?: string;
  remainingCount?: number;
  items: SharedNotificationItem[];
  seenIds: Set<string>;
  hasNewAlert?: boolean;
  isOpen: boolean;
  onToggle: () => void;
  onClose: () => void;
  onSelectItem: (item: SharedNotificationItem) => void;
  onMarkAllSeen: () => void;
  emptyText?: string;
  footerLink?: {
    to: string;
    label: string;
  };
  ariaLabel?: string;
}

const formatRelativeDue = (dueAt: string | null | undefined, nowMs: number): string | null => {
  if (!dueAt) return null;
  const targetMs = Date.parse(dueAt);
  if (Number.isNaN(targetMs)) return null;

  const diffSeconds = Math.floor((targetMs - nowMs) / 1000);
  if (diffSeconds <= 0) {
    const absMinutes = Math.floor(Math.abs(diffSeconds) / 60);
    if (absMinutes < 60) {
      return absMinutes <= 1 ? 'Vừa quá hạn' : `Quá hạn ${absMinutes}p`;
    }
    const absHours = Math.floor(absMinutes / 60);
    if (absHours < 24) {
      return `Quá hạn ${absHours}g ${absMinutes % 60}p`;
    }
    return `Quá hạn ${Math.floor(absHours / 24)} ngày`;
  }

  const totalMinutes = Math.floor(diffSeconds / 60);
  if (totalMinutes < 60) {
    return `Còn ${Math.max(1, totalMinutes)}p`;
  }
  const hours = Math.floor(totalMinutes / 60);
  const mins = totalMinutes % 60;
  if (hours < 72) {
    return `Còn ${String(hours).padStart(2, '0')}g ${String(mins).padStart(2, '0')}p`;
  }
  const days = Math.floor(hours / 24);
  return `Còn ${days} ngày`;
};

export const NotificationBellDropdown: React.FC<NotificationBellDropdownProps> = ({
  title,
  count,
  countSuffix = 'mục',
  remainingCount = 0,
  items,
  seenIds,
  hasNewAlert = false,
  isOpen,
  onToggle,
  onClose,
  onSelectItem,
  onMarkAllSeen,
  emptyText = 'Không có nhiệm vụ nào cần xử lý.',
  footerLink,
  ariaLabel = 'Thông báo nhiệm vụ',
}) => {
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const containerRef = useRef<HTMLDivElement | null>(null);
  const onCloseRef = useRef(onClose);

  useEffect(() => {
    onCloseRef.current = onClose;
  }, [onClose]);

  useEffect(() => {
    if (!isOpen) return;

    const handleOutsidePointerDown = (event: PointerEvent) => {
      const target = event.target;
      if (containerRef.current && target instanceof Node && !containerRef.current.contains(target)) {
        onCloseRef.current();
      }
    };

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onCloseRef.current();
      }
    };

    document.addEventListener('pointerdown', handleOutsidePointerDown, true);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('pointerdown', handleOutsidePointerDown, true);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen]);

  useEffect(() => {
    if (items.length === 0) return;
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 60_000);
    return () => window.clearInterval(timer);
  }, [items.length]);

  const unreadCount = items.reduce(
    (total, item) => (seenIds.has(item.id) ? total : total + 1),
    0
  );
  const hasUnseenItems = unreadCount > 0;

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={onToggle}
        className={cn(
          'relative w-9 h-9 rounded-[var(--radius-sm)] border border-[var(--line)] bg-[var(--surface)] hover:bg-[var(--surface-subtle)] text-[var(--text-secondary)] flex items-center justify-center transition-colors cursor-pointer',
          hasNewAlert && 'ring-2 ring-[var(--accent)]/40'
        )}
        title={title}
        aria-label={ariaLabel}
        aria-expanded={isOpen}
      >
        <Bell className={cn('w-4 h-4', hasNewAlert && 'animate-bounce text-[var(--accent)]')} />
        {unreadCount > 0 && (
          <span className="absolute -top-1 -right-1 min-w-[18px] h-[18px] px-1 rounded-full bg-[var(--status-danger)] text-white text-[11px] font-semibold flex items-center justify-center tabular-nums">
            {unreadCount}
          </span>
        )}
      </button>

      {isOpen && (
        <div className="absolute right-0 mt-2 w-96 max-w-[calc(100vw-2rem)] bg-[var(--surface)] border border-[var(--line)] rounded-[var(--radius)] shadow-lg p-4 space-y-3 z-50 text-[13px] animate-fadeIn">
          <div className="flex items-center justify-between gap-2 pb-2 border-b border-[var(--line)]">
            <div className="flex items-center gap-2 min-w-0">
              <span className="font-semibold text-[var(--text)] truncate">{title}</span>
              <span className="text-[11px] font-semibold px-1.5 py-0.5 rounded bg-[var(--surface-subtle)] border border-[var(--line)] text-[var(--text-secondary)] tabular-nums shrink-0">
                {count} {countSuffix}
              </span>
            </div>

            {items.length > 0 && (
              <button
                type="button"
                onClick={onMarkAllSeen}
                disabled={!hasUnseenItems}
                className="inline-flex items-center gap-1 text-[11px] font-medium text-[var(--accent)] hover:underline disabled:opacity-40 disabled:no-underline cursor-pointer disabled:cursor-default shrink-0"
                title="Đánh dấu tất cả thông báo là đã xem"
              >
                <CheckCheck className="w-3.5 h-3.5" />
                <span>Đã xem</span>
              </button>
            )}
          </div>

          <div className="space-y-2 max-h-80 overflow-y-auto pr-0.5">
            {items.length > 0 ? (
              items.map((item) => {
                const isSeen = seenIds.has(item.id);
                const isRed = item.priorityGroup === 'RED';
                const dueLabel = formatRelativeDue(item.dueAt, nowMs);

                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => {
                      onSelectItem(item);
                      onClose();
                    }}
                    className={cn(
                      'w-full text-left p-2.5 rounded-[var(--radius-sm)] border transition-colors cursor-pointer block space-y-1',
                      isRed
                        ? 'bg-[var(--status-danger-bg)]/50 border-[var(--status-danger)]/35 hover:border-[var(--status-danger)]/70'
                        : 'bg-[var(--surface-subtle)] border-[var(--line)] hover:border-[var(--accent)]/60'
                    )}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-1.5 min-w-0">
                        {!isSeen && (
                          <span
                            className="w-2 h-2 rounded-full bg-[var(--accent)] shrink-0"
                            title="Mới"
                          />
                        )}
                        <span
                          className={cn(
                            'text-[11px] font-semibold px-1.5 py-0.5 rounded truncate',
                            isRed
                              ? 'bg-[var(--status-danger)] text-white'
                              : 'bg-[var(--accent-soft)] text-[var(--accent)]'
                          )}
                        >
                          {item.badgeLabel}
                        </span>
                      </div>

                      {dueLabel && (
                        <span
                          className={cn(
                            'inline-flex items-center gap-1 text-[11px] font-medium tabular-nums shrink-0',
                            item.overdue || isRed
                              ? 'text-[var(--status-danger)]'
                              : 'text-[var(--text-muted)]'
                          )}
                        >
                          <Clock className="w-3 h-3" />
                          {dueLabel}
                        </span>
                      )}
                    </div>

                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-[var(--text)] truncate">{item.title}</span>
                      <ArrowRight className="w-3.5 h-3.5 text-[var(--text-muted)] shrink-0" />
                    </div>

                    <div className="text-[12px] text-[var(--text-muted)] truncate">{item.subtitle}</div>
                  </button>
                );
              })
            ) : (
              <div className="text-[13px] text-[var(--text-muted)] text-center py-4">
                {emptyText}
              </div>
            )}
          </div>

          {(remainingCount > 0 || footerLink) && (
            <div className="pt-2 border-t border-[var(--line)] flex items-center justify-between gap-2 text-[12px]">
              {remainingCount > 0 ? (
                <span className="text-[var(--text-muted)] tabular-nums">
                  +{remainingCount} việc khác đang chờ xử lý
                </span>
              ) : (
                <span />
              )}
              {footerLink && (
                <Link
                  to={footerLink.to}
                  onClick={onClose}
                  className="font-medium text-[var(--accent)] hover:underline shrink-0"
                >
                  {footerLink.label}
                </Link>
              )}
            </div>
          )}
        </div>
      )}
    </div>
  );
};


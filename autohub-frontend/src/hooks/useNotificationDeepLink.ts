import { useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';

interface UseNotificationDeepLinkOptions<T> {
  onBeforeHighlight?: (item: T) => void;
  onOpen?: (item: T) => void;
  getElementId?: (id: string) => string;
}

/**
 * Handles ?open=<id>&highlight=<id> query params from notification clicks:
 * switches tab/filter if needed, opens detail modal once, scrolls row into view,
 * and clears query parameters so closing modals does not re-trigger.
 */
export function useNotificationDeepLink<T extends { id: string }>(
  items: T[],
  options: UseNotificationDeepLinkOptions<T>
): string | null {
  const [searchParams, setSearchParams] = useSearchParams();
  const [highlightedId, setHighlightedId] = useState<string | null>(null);
  const handledKeyRef = useRef<string | null>(null);
  const optionsRef = useRef(options);

  useEffect(() => {
    optionsRef.current = options;
  });

  const openId = searchParams.get('open');
  const highlightId = searchParams.get('highlight');
  const targetId = openId || highlightId;

  useEffect(() => {
    if (!targetId) {
      handledKeyRef.current = null;
      return;
    }
    if (items.length === 0) return;

    const paramKey = `${openId ?? ''}|${highlightId ?? ''}`;
    if (handledKeyRef.current === paramKey) return;

    const match = items.find((item) => String(item.id) === targetId);
    if (!match) return;

    handledKeyRef.current = paramKey;
    const elementId = optionsRef.current.getElementId
      ? optionsRef.current.getElementId(String(match.id))
      : `notif-target-${match.id}`;

    const matchedId = String(match.id);
    const nextParams = new URLSearchParams(searchParams);
    nextParams.delete('open');
    nextParams.delete('highlight');
    nextParams.delete('tab');

    const scrollTimer = window.setTimeout(() => {
      optionsRef.current.onBeforeHighlight?.(match);
      if (openId) {
        optionsRef.current.onOpen?.(match);
      }
      setHighlightedId(matchedId);
      setSearchParams(nextParams, { replace: true });
      window.requestAnimationFrame(() => {
        document.getElementById(elementId)?.scrollIntoView({
          behavior: 'smooth',
          block: 'center',
        });
      });
    }, 30);

    return () => {
      window.clearTimeout(scrollTimer);
    };
  }, [targetId, openId, highlightId, items, searchParams, setSearchParams]);

  useEffect(() => {
    if (!highlightedId) return;
    const clearHighlightTimer = window.setTimeout(() => {
      setHighlightedId(null);
    }, 4500);
    return () => {
      window.clearTimeout(clearHighlightTimer);
    };
  }, [highlightedId]);

  return highlightedId;
}

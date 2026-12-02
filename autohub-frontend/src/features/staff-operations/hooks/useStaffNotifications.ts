import { createContext, useContext } from 'react';
import type { StaffNotificationsResponse } from '@/types/staff.types';

export interface StaffNotificationContextValue {
  notifications: StaffNotificationsResponse | null;
  seenIds: Set<string>;
  hasNewAlert: boolean;
  markSeen: (id: string) => void;
  markAllSeen: () => void;
  refreshNotifications: () => Promise<void>;
}

export const StaffNotificationContext = createContext<StaffNotificationContextValue | null>(null);

export const useStaffNotifications = (): StaffNotificationContextValue => {
  const ctx = useContext(StaffNotificationContext);
  if (!ctx) {
    throw new Error('useStaffNotifications must be used inside StaffNotificationProvider');
  }
  return ctx;
};


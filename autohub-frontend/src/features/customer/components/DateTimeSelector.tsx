import React, { useMemo, useEffect } from 'react';
import { Clock, Info, Check } from 'lucide-react';
import {
  BASE_TIME_SLOTS,
  generateUpcomingDates,
  isSlotAvailable24h,
  isSlotWithinShowroomHours,
} from '@/features/customer/utils/testDriveSchedule';

interface DateTimeSelectorProps {
  selectedDate: string;
  onSelectDate: (date: string) => void;
  selectedSlot: string;
  onSelectSlot: (slot: string) => void;
  bookedSlots?: string[];
  openTime?: string;
  closeTime?: string;
  isLoadingSlots?: boolean;
}

export const DateTimeSelector: React.FC<DateTimeSelectorProps> = ({
  selectedDate,
  onSelectDate,
  selectedSlot,
  onSelectSlot,
  bookedSlots = [],
  openTime = '08:00',
  closeTime = '18:00',
  isLoadingSlots = false,
}) => {
  const availableDates = useMemo(() => generateUpcomingDates(), []);

  const timeSlots = useMemo(() => {
    return BASE_TIME_SLOTS.map((slotRange) => {
      const isBooked = bookedSlots.includes(slotRange);
      const isUnder24h = !isSlotAvailable24h(selectedDate, slotRange);
      const isOutsideHours = !isSlotWithinShowroomHours(slotRange, openTime, closeTime);
      return {
        id: slotRange,
        timeRange: slotRange,
        isBooked,
        isUnder24h,
        isOutsideHours,
      };
    });
  }, [bookedSlots, selectedDate, openTime, closeTime]);

  useEffect(() => {
    const currentSlotObj = timeSlots.find((s) => s.id === selectedSlot);
    if (
      !currentSlotObj ||
      currentSlotObj.isBooked ||
      currentSlotObj.isUnder24h ||
      currentSlotObj.isOutsideHours
    ) {
      const firstValid = timeSlots.find(
        (s) => !s.isBooked && !s.isUnder24h && !s.isOutsideHours
      );
      if (firstValid && firstValid.id !== selectedSlot) {
        onSelectSlot(firstValid.id);
      }
    }
  }, [selectedDate, timeSlots, selectedSlot, onSelectSlot]);

  return (
    <div className="p-4 sm:p-5 rounded bg-surface-container/60 border border-surface-highlight space-y-4">
      {/* Notice Header Banner */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 p-3 rounded bg-canvas-deep/70 border border-surface-highlight/70 text-xs">
        <div className="flex items-center gap-2 text-text-muted">
          <Info className="w-4 h-4 text-accent-primary shrink-0" />
          <span>
            <strong className="text-text-primary">Quy định đặt lịch:</strong> Bắt buộc đặt trước tối thiểu 24 giờ để kiểm tra kỹ thuật & sạc pin 100%.
          </span>
        </div>

        <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded bg-accent-action/15 border border-accent-primary/30 text-accent-primary font-mono text-[10px] font-bold shrink-0 self-start sm:self-auto">
          <Clock className="w-3.5 h-3.5" />
          <span>THỜI GIAN LÁI THỬ: 60 PHÚT/LƯỢT</span>
        </div>
      </div>

      {/* 1. Date Selector Tabs */}
      <div className="space-y-2">
        <span className="text-[10px] font-mono font-bold uppercase tracking-wider text-text-muted block">
          CHỌN NGÀY TRẢI NGHIỆM
        </span>

        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2">
          {availableDates.map((date) => {
            const isSelected = selectedDate === date.id;
            return (
              <button
                key={date.id}
                type="button"
                onClick={() => onSelectDate(date.id)}
                className={`p-3 rounded-lg text-center border transition-colors cursor-pointer relative flex flex-col items-center justify-center gap-1 ${
                  isSelected
                    ? 'bg-[var(--accent)] text-white border-[var(--accent)] font-bold'
                    : 'bg-[var(--surface)] text-text-secondary border-surface-highlight hover:border-[var(--accent)]/40 hover:text-text-primary'
                }`}
              >
                <span className={`text-xs font-semibold ${
                  isSelected ? 'text-white/90' : 'text-text-muted'
                }`}>
                  {date.dayLabel}
                </span>

                <span className="text-base font-bold tabular-nums tracking-tight">
                  {date.dateStr}
                </span>

                {date.badge && (
                  <span className={`text-xs px-1.5 py-0.5 rounded ${
                    isSelected
                      ? 'bg-white/20 text-white font-semibold'
                      : date.badgeVariant === 'emerald'
                      ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                      : 'bg-accent-primary/10 text-accent-primary border border-accent-primary/30'
                  }`}>
                    {date.badge}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      </div>

      {/* 2. Time Slots Grid */}
      <div className="space-y-2 pt-1">
        <div className="flex items-center justify-between gap-2">
          <span className="text-[10px] font-mono font-bold uppercase tracking-wider text-text-muted block">
            CHỌN KHUNG GIỜ LÁI THỬ (GIỜ SHOWROOM: {openTime} - {closeTime})
          </span>
          {isLoadingSlots && (
            <span className="text-[10px] font-mono text-accent-primary">
              Đang kiểm tra lịch trống...
            </span>
          )}
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-2.5">
          {timeSlots.map((slot) => {
            const isSelected = selectedSlot === slot.id;
            const isDisabled = slot.isBooked || slot.isUnder24h || slot.isOutsideHours || isLoadingSlots;

            if (isDisabled) {
              const label = isLoadingSlots
                ? 'KIỂM TRA'
                : slot.isBooked
                ? 'ĐÃ KÍN'
                : slot.isOutsideHours
                ? 'NGOÀI GIỜ'
                : '< 24H';
              const tooltip = isLoadingSlots
                ? 'Đang kiểm tra khung giờ trống'
                : slot.isBooked
                ? 'Khung giờ này đã kín suất tại Showroom hoặc bạn đã có lịch trùng'
                : slot.isOutsideHours
                ? `Ngoài giờ hoạt động của Showroom (${openTime} - ${closeTime})`
                : 'Cần đặt trước ít nhất 24 giờ';
              return (
                <div
                  key={slot.id}
                  title={tooltip}
                  className="p-3 rounded bg-canvas-deep/50 border border-surface-highlight/40 opacity-50 flex items-center justify-between text-xs cursor-not-allowed select-none"
                >
                  <span className="font-mono text-text-muted line-through">{slot.timeRange}</span>
                  <span className="text-[9px] font-mono px-1.5 py-0.5 rounded bg-surface-elevated text-text-muted border border-surface-highlight">
                    {label}
                  </span>
                </div>
              );
            }

            return (
              <button
                key={slot.id}
                type="button"
                onClick={() => onSelectSlot(slot.id)}
                className={`p-3 rounded-lg border text-xs tabular-nums transition-colors cursor-pointer flex items-center justify-between gap-1.5 ${
                  isSelected
                    ? 'bg-[var(--accent)] text-white border-[var(--accent)] font-semibold'
                    : 'bg-[var(--surface)] text-text-primary border-surface-highlight hover:border-[var(--accent)]/50'
                }`}
              >
                <span>{slot.timeRange}</span>
                {isSelected ? (
                  <Check className="w-3.5 h-3.5 text-white stroke-[2.5]" />
                ) : (
                  <span className="w-2 h-2 rounded-full bg-[var(--accent)]" />
                )}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
};

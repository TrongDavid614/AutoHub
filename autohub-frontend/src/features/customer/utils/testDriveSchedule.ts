export interface DateItem {
  id: string; // YYYY-MM-DD
  dayLabel: string;
  dateStr: string;
  badge?: string;
  badgeVariant?: 'primary' | 'emerald' | 'amber';
}

export interface TimeSlotItem {
  id: string;
  timeRange: string;
  isBooked?: boolean;
  isUnder24h?: boolean;
  isOutsideHours?: boolean;
}

export const BASE_TIME_SLOTS: string[] = [
  '08:30 - 09:30',
  '10:00 - 11:00',
  '11:30 - 12:30',
  '13:30 - 14:30',
  '15:00 - 16:00',
  '16:30 - 17:30',
];

function parseMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number);
  if (!Number.isFinite(h) || !Number.isFinite(m)) return 0;
  return h * 60 + m;
}

export function isSlotWithinShowroomHours(
  slotStr: string,
  openTime = '08:00',
  closeTime = '18:00'
): boolean {
  const [startStr, endStr] = slotStr.split(' - ');
  if (!startStr || !endStr) return false;
  const startMin = parseMinutes(startStr.trim());
  const endMin = parseMinutes(endStr.trim());
  const openMin = parseMinutes(openTime);
  const closeMin = parseMinutes(closeTime);
  return startMin >= openMin && endMin <= closeMin;
}

export function isSlotAvailable24h(dateStr: string, slotStr: string): boolean {
  try {
    const startTime = slotStr.split(' - ')[0] || '08:30';
    const slotDate = new Date(`${dateStr}T${startTime}:00`);
    const now = new Date();
    // Enforce minimum 24h + 5m advance notice per CK_lh_24h
    return slotDate.getTime() >= now.getTime() + 24 * 60 * 60 * 1000 + 5 * 60 * 1000;
  } catch {
    return false;
  }
}

export function generateUpcomingDates(): DateItem[] {
  const dates: DateItem[] = [];
  const dayNames = ['CHỦ NHẬT', 'THỨ HAI', 'THỨ BA', 'THỨ TƯ', 'THỨ NĂM', 'THỨ SÁU', 'THỨ BẢY'];

  const now = new Date();
  const tomorrowLatest = new Date(now);
  tomorrowLatest.setDate(tomorrowLatest.getDate() + 1);
  tomorrowLatest.setHours(16, 30, 0, 0);

  const startOffset = tomorrowLatest.getTime() >= now.getTime() + 24 * 60 * 60 * 1000 ? 1 : 2;

  for (let i = 0; i < 6; i++) {
    const offset = startOffset + i;
    const d = new Date(now);
    d.setDate(d.getDate() + offset);

    const year = d.getFullYear();
    const month = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    const isoDate = `${year}-${month}-${day}`;
    const dateStr = `${day}/${month}`;
    const dayLabel =
      offset === 1
        ? 'NGÀY MAI'
        : offset === 2
        ? startOffset === 2
          ? 'GẦN NHẤT (>=24H)'
          : dayNames[d.getDay()]
        : dayNames[d.getDay()];

    dates.push({
      id: isoDate,
      dayLabel,
      dateStr,
      badge: i === 0 ? 'Khuyên dùng' : i === 1 ? 'Còn chỗ' : undefined,
      badgeVariant: i === 0 ? 'primary' : 'emerald',
    });
  }
  return dates;
}

export function getFirstValidBookingDateAndSlot(
  bookedSlots: string[] = [],
  openTime = '08:00',
  closeTime = '18:00'
): { date: string; slot: string } {
  const dates = generateUpcomingDates();
  for (const d of dates) {
    for (const slot of BASE_TIME_SLOTS) {
      if (
        isSlotAvailable24h(d.id, slot) &&
        isSlotWithinShowroomHours(slot, openTime, closeTime) &&
        !bookedSlots.includes(slot)
      ) {
        return { date: d.id, slot };
      }
    }
  }
  return { date: dates[0]?.id || '2026-11-12', slot: BASE_TIME_SLOTS[0] };
}

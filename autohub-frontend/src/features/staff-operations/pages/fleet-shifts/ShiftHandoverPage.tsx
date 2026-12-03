import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  CheckCircle2,
  Clock,
  Lock,
  Building2,
  Phone,
  Mail,
  BadgeCheck,
  X,
  RefreshCw,
  Loader2,
  Calendar,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  LogIn,
  LogOut,
  AlertTriangle,
  Users,
  Timer,
  FileText,
  ArrowRightLeft,
} from 'lucide-react';
import { useAdminTheme } from '@/context/AdminThemeContext';
import { staffService } from '@/features/staff-operations/services/staff.service';
import {
  useScheduleRealtimeSync,
  notifyLocalScheduleSync,
} from '@/hooks/useScheduleRealtimeSync';
import type {
  ShiftAttendanceStatus,
  StaffProfile,
  StaffSwapOptionsResponse,
  StaffWeeklyScheduleResponse,
} from '@/types/staff.types';
import { cn } from '@/lib/utils';

// ==================== HELPERS ====================
function parseIsoDate(iso: string): Date {
  const [y, m, d] = iso.split('-').map(Number);
  return new Date(y, (m || 1) - 1, d || 1, 0, 0, 0, 0);
}

function formatIsoDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function formatDDMMYYYY(d: Date): string {
  const day = String(d.getDate()).padStart(2, '0');
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const year = d.getFullYear();
  return `${day}/${month}/${year}`;
}

function addDaysIso(iso: string, deltaDays: number): string {
  const d = parseIsoDate(iso);
  d.setDate(d.getDate() + deltaDays);
  return formatIsoDate(d);
}

function getWeekNumber(d: Date): number {
  const date = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()));
  const dayNum = date.getUTCDay() || 7;
  date.setUTCDate(date.getUTCDate() + 4 - dayNum);
  const yearStart = new Date(Date.UTC(date.getUTCFullYear(), 0, 1));
  return Math.ceil(((date.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);
}

function formatDurationHMS(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds));
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
}

function formatWorkMinutes(mins: number | null | undefined): string {
  if (mins == null) return '-';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${h} giờ ${m} phút`;
}

function getStatusBadge(status: ShiftAttendanceStatus, lateMinutes: number, isDarkMode: boolean) {
  switch (status) {
    case 'DANG_TRUC':
      return {
        label: lateMinutes > 0 ? `Đang trực (Trễ ${lateMinutes}p)` : 'Đang trực',
        cls: isDarkMode
          ? 'bg-cyan-500/15 text-cyan-300 border-cyan-500/40'
          : 'bg-cyan-50 text-cyan-700 border-cyan-200',
        dot: 'bg-cyan-500',
      };
    case 'HOAN_THANH':
      return {
        label: 'Hoàn thành',
        cls: isDarkMode
          ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/40'
          : 'bg-emerald-50 text-emerald-700 border-emerald-200',
        dot: 'bg-emerald-500',
      };
    case 'HOAN_THANH_TRE':
      return {
        label: `Hoàn thành_trễ (${lateMinutes} phút)`,
        cls: isDarkMode
          ? 'bg-amber-500/15 text-amber-300 border-amber-500/40'
          : 'bg-amber-50 text-amber-700 border-amber-200',
        dot: 'bg-amber-500',
      };
    case 'VANG_MAT':
      return {
        label: 'Vắng mặt',
        cls: isDarkMode
          ? 'bg-rose-500/15 text-rose-300 border-rose-500/40'
          : 'bg-rose-50 text-rose-700 border-rose-200',
        dot: 'bg-rose-500',
      };
    default:
      return {
        label: 'Chưa nhận ca',
        cls: isDarkMode
          ? 'bg-slate-500/15 text-slate-300 border-slate-500/40'
          : 'bg-slate-100 text-slate-700 border-slate-300',
        dot: 'bg-slate-400',
      };
  }
}

const DAY_LABELS = ['Thứ Hai', 'Thứ Ba', 'Thứ Tư', 'Thứ Năm', 'Thứ Sáu', 'Thứ Bảy', 'Chủ Nhật'];

export const ShiftHandoverPage: React.FC = () => {
  const { isDarkMode } = useAdminTheme();
  const [profile, setProfile] = useState<StaffProfile | null>(null);
  const [weeklyData, setWeeklyData] = useState<StaffWeeklyScheduleResponse | null>(null);
  const [selectedWeekStart, setSelectedWeekStart] = useState<string | undefined>(undefined);
  const [scopeFilter, setScopeFilter] = useState<'ALL' | 'MINE'>('ALL');

  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Server clock sync so countdown stays accurate even if client clock drifts
  const [serverOffsetMs, setServerOffsetMs] = useState<number>(0);
  const [nowMs, setNowMs] = useState<number>(() => Date.now());

  // Attendance action states
  const [isCheckingIn, setIsCheckingIn] = useState(false);
  const [isCheckingOut, setIsCheckingOut] = useState(false);
  const [checkoutNote, setCheckoutNote] = useState('');

  // Password modal states
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [isChangingPassword, setIsChangingPassword] = useState(false);
  const [showPasswordModal, setShowPasswordModal] = useState(false);

  // Shift swap modal states (same showroom only, CA_HANH_CHINH from tomorrow onward)
  const [swapOptions, setSwapOptions] = useState<StaffSwapOptionsResponse | null>(null);
  const [showSwapModal, setShowSwapModal] = useState(false);
  const [loadingSwapOptions, setLoadingSwapOptions] = useState(false);
  const [isSubmittingSwap, setIsSubmittingSwap] = useState(false);
  const [swapMyScheduleId, setSwapMyScheduleId] = useState<number | ''>('');
  const [swapTargetStaffId, setSwapTargetStaffId] = useState<number | ''>('');
  const [swapTargetScheduleId, setSwapTargetScheduleId] = useState<string>('');
  const [swapReason, setSwapReason] = useState('');
  const [swapModalError, setSwapModalError] = useState<string | null>(null);

  const [toast, setToast] = useState<{ type: 'success' | 'error'; message: string } | null>(null);

  const showToast = (message: string, type: 'success' | 'error' = 'success') => {
    setToast({ type, message });
    setTimeout(() => setToast(null), 4000);
  };

  useEffect(() => {
    const timer = setInterval(() => {
      setNowMs(Date.now() + serverOffsetMs);
    }, 1000);
    return () => clearInterval(timer);
  }, [serverOffsetMs]);

  const fetchAllData = useCallback(async (targetWeekStart?: string, silent = false) => {
    if (!silent) {
      setIsLoading(true);
    }
    setError(null);
    try {
      const weekArg = targetWeekStart ?? selectedWeekStart;
      const [profileData, scheduleData, swapOptData] = await Promise.all([
        staffService.getStaffProfile(),
        staffService.getWeeklySchedules(weekArg),
        staffService.getSwapOptions().catch(() => null),
      ]);
      setProfile(profileData);
      setWeeklyData(scheduleData);
      if (swapOptData) {
        setSwapOptions(swapOptData);
      }
      if (scheduleData?.selectedWeekStart) {
        setSelectedWeekStart(scheduleData.selectedWeekStart);
      }
      if (scheduleData?.serverNow) {
        const parsedServerMs = new Date(scheduleData.serverNow).getTime();
        if (!Number.isNaN(parsedServerMs)) {
          const offset = parsedServerMs - Date.now();
          setServerOffsetMs(offset);
          setNowMs(Date.now() + offset);
        }
      }
    } catch (err) {
      console.error('Lỗi tải hồ sơ & lịch trực nhân viên:', err);
      if (!silent) {
        setError('Không thể tải dữ liệu hồ sơ và lịch phân công ca trực. Vui lòng thử lại.');
      }
    } finally {
      if (!silent) {
        setIsLoading(false);
      }
    }
  }, [selectedWeekStart]);

  useEffect(() => {
    fetchAllData();
  }, [fetchAllData]);

  // Đồng bộ real-time khi Admin tạo/xóa ca hoặc đồng nghiệp Check-in/Check-out
  useScheduleRealtimeSync(
    useCallback(() => {
      fetchAllData(selectedWeekStart, true);
    }, [fetchAllData, selectedWeekStart])
  );

  const syncedNowDate = useMemo(() => new Date(nowMs), [nowMs]);

  const currentTimeDisplay = useMemo(
    () => syncedNowDate.toLocaleTimeString('vi-VN', { hour12: false }),
    [syncedNowDate]
  );

  // Live countdown / lateness / real-time 07:00 open & 17:30 end gates
  const attendanceTimerState = useMemo(() => {
    const todayShift = weeklyData?.todayShift;
    if (!todayShift) return null;

    const nowDate = syncedNowDate;
    const baseIso = weeklyData?.todayIso || formatIsoDate(nowDate);

    const openTarget = parseIsoDate(baseIso);
    openTarget.setHours(7, 0, 0, 0);

    const startTarget = parseIsoDate(baseIso);
    startTarget.setHours(8, 0, 0, 0);

    const endTarget = parseIsoDate(baseIso);
    endTarget.setHours(17, 30, 0, 0);

    const diffToOpenSec = Math.floor((openTarget.getTime() - nowMs) / 1000);
    const diffToStartSec = Math.floor((startTarget.getTime() - nowMs) / 1000);
    const diffToEndSec = Math.floor((endTarget.getTime() - nowMs) / 1000);

    const isBeforeOpen = diffToOpenSec > 0;
    const isAfterStart = diffToStartSec < 0;
    const isEndReached = diffToEndSec <= 0;
    const lateSeconds = isAfterStart ? Math.abs(diffToStartSec) : 0;
    const liveLateMinutes = isAfterStart ? Math.max(1, Math.ceil(lateSeconds / 60)) : 0;

    // Live effective status transitions immediately when crossing 17:30 without F5
    const liveStatus: ShiftAttendanceStatus =
      todayShift.status === 'CHUA_NHAN_CA' && isEndReached ? 'VANG_MAT' : todayShift.status;
    const canCheckInLive = liveStatus === 'CHUA_NHAN_CA' && !isBeforeOpen && !isEndReached;
    const canCheckOutLive = liveStatus === 'DANG_TRUC' && isEndReached;

    return {
      todayShift,
      liveStatus,
      diffToOpenSec,
      diffToStartSec,
      diffToEndSec,
      isBeforeOpen,
      isAfterStart,
      isEndReached,
      lateSeconds,
      liveLateMinutes,
      canCheckInLive,
      canCheckOutLive,
    };
  }, [weeklyData, syncedNowDate, nowMs]);

  // Smart Week Navigation (past weeks without schedules are skipped/blocked)
  const weekMeta = useMemo(() => {
    const activeStart = weeklyData?.selectedWeekStart || formatIsoDate(new Date());
    const currentWeekStart = weeklyData?.currentWeekStart || activeStart;
    const pastWeeks = (weeklyData?.availablePastWeekStarts || []).slice().sort(); // ascending

    const mondayDate = parseIsoDate(activeStart);
    const sundayDate = new Date(mondayDate);
    sundayDate.setDate(mondayDate.getDate() + 6);

    const weekNumber = getWeekNumber(mondayDate);
    const prevCandidate = addDaysIso(activeStart, -7);

    // Determine previous target if clicking '<'
    let prevTarget: string | null = null;
    if (activeStart > currentWeekStart) {
      prevTarget = prevCandidate;
    } else {
      // Looking for any past week strictly before activeStart that has schedules
      const olderPast = pastWeeks.filter((w) => w < activeStart);
      if (olderPast.length > 0) {
        prevTarget = olderPast[olderPast.length - 1];
      }
    }

    const nextTarget = addDaysIso(activeStart, 7);

    const days = Array.from({ length: 7 }, (_, i) => {
      const d = new Date(mondayDate);
      d.setDate(mondayDate.getDate() + i);
      const iso = formatIsoDate(d);
      return {
        index: i,
        label: DAY_LABELS[i],
        isoDate: iso,
        dateStr: formatDDMMYYYY(d),
        isToday: iso === weeklyData?.todayIso,
        isPast: weeklyData?.todayIso ? iso < weeklyData.todayIso : false,
      };
    });

    return {
      activeStart,
      currentWeekStart,
      weekNumber,
      rangeLabel: `${formatDDMMYYYY(mondayDate)} - ${formatDDMMYYYY(sundayDate)}`,
      prevTarget,
      nextTarget,
      pastWeeks,
      days,
    };
  }, [weeklyData]);

  const filteredWeekShifts = useMemo(() => {
    const list = weeklyData?.weekShifts || [];
    return scopeFilter === 'MINE' ? list.filter((s) => s.isMine) : list;
  }, [weeklyData, scopeFilter]);

  const filteredHistoryShifts = useMemo(() => {
    const list = weeklyData?.shiftHistory || [];
    return scopeFilter === 'MINE' ? list.filter((s) => s.isMine) : list;
  }, [weeklyData, scopeFilter]);

  const initials = useMemo(() => {
    if (!profile?.fullName) return 'NV';
    return profile.fullName
      .trim()
      .split(/\s+/)
      .slice(-3)
      .map((w) => w[0]?.toUpperCase() || '')
      .join('');
  }, [profile]);

  const handleNavigateWeek = (targetIso: string | null) => {
    if (!targetIso) return;
    setSelectedWeekStart(targetIso);
  };

  const handleCheckIn = async () => {
    const shift = weeklyData?.todayShift;
    if (!shift || isCheckingIn) return;
    setIsCheckingIn(true);
    try {
      const res = await staffService.checkInShift(shift.id);
      showToast(res.message || 'Check-in vào ca thành công!');
      notifyLocalScheduleSync();
      await fetchAllData(selectedWeekStart, true);
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err instanceof Error ? err.message : 'Không thể Check-in vào ca.');
      showToast(msg, 'error');
    } finally {
      setIsCheckingIn(false);
    }
  };

  const handleCheckOut = async () => {
    const shift = weeklyData?.todayShift;
    if (!shift || isCheckingOut) return;
    setIsCheckingOut(true);
    try {
      const res = await staffService.checkOutShift(shift.id, checkoutNote);
      setCheckoutNote('');
      showToast(res.message || 'Check-out hoàn thành ca trực thành công!');
      notifyLocalScheduleSync();
      await fetchAllData(selectedWeekStart, true);
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } }; message?: string })?.response?.data?.message ||
        (err instanceof Error ? err.message : 'Không thể Check-out kết ca.');
      showToast(msg, 'error');
    } finally {
      setIsCheckingOut(false);
    }
  };

  const handleChangePassword = async () => {
    if (isChangingPassword) return;
    if (!currentPassword || !newPassword) {
      showToast('Vui lòng nhập đầy đủ mật khẩu hiện tại và mật khẩu mới.', 'error');
      return;
    }
    if (newPassword.length < 6) {
      showToast('Mật khẩu mới phải có ít nhất 6 ký tự.', 'error');
      return;
    }
    if (newPassword !== confirmPassword) {
      showToast('Mật khẩu xác nhận không khớp.', 'error');
      return;
    }

    setIsChangingPassword(true);
    try {
      await staffService.changeStaffPassword(currentPassword, newPassword);
      setShowPasswordModal(false);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      showToast('Đã đổi mật khẩu nhân viên thành công!');
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Không thể đổi mật khẩu. Kiểm tra lại mật khẩu hiện tại.';
      showToast(msg, 'error');
    } finally {
      setIsChangingPassword(false);
    }
  };

  const handleOpenSwapModal = async () => {
    setShowSwapModal(true);
    setSwapModalError(null);
    setSwapReason('');
    setLoadingSwapOptions(true);
    try {
      const data = await staffService.getSwapOptions();
      setSwapOptions(data);
      const firstMyShift = data.mySwappableShifts?.[0];
      const firstColleague = data.colleagues?.[0];
      setSwapMyScheduleId(firstMyShift ? firstMyShift.id : '');
      setSwapTargetStaffId(firstColleague ? firstColleague.id : '');
      setSwapTargetScheduleId('');
    } catch {
      setSwapModalError('Không thể tải dữ liệu đổi ca của showroom.');
    } finally {
      setLoadingSwapOptions(false);
    }
  };

  const selectedMySwapShift = useMemo(() => {
    if (!swapMyScheduleId) return null;
    return swapOptions?.mySwappableShifts.find((s) => s.id === Number(swapMyScheduleId)) || null;
  }, [swapOptions, swapMyScheduleId]);

  const selectedSwapColleague = useMemo(() => {
    if (!swapTargetStaffId) return null;
    return swapOptions?.colleagues.find((c) => c.id === Number(swapTargetStaffId)) || null;
  }, [swapOptions, swapTargetStaffId]);

  const colleagueFreeOnSelectedDate = useMemo(() => {
    if (!selectedMySwapShift || !selectedSwapColleague) return false;
    return !selectedSwapColleague.occupiedDates.includes(selectedMySwapShift.ngayTruc);
  }, [selectedMySwapShift, selectedSwapColleague]);

  const evaluatedColleagueShifts = useMemo(() => {
    if (!selectedSwapColleague) return [];
    const myOccupied = swapOptions?.myOccupiedDates || [];
    return selectedSwapColleague.swappableShifts.map((shift) => {
      let conflictReason: string | null = null;
      if (selectedMySwapShift) {
        if (shift.ngayTruc === selectedMySwapShift.ngayTruc) {
          conflictReason = 'Trùng ngày trực hiện tại của bạn';
        } else if (myOccupied.includes(shift.ngayTruc)) {
          conflictReason = 'Bạn đã có Ca Hành Chính vào ngày này';
        } else if (!colleagueFreeOnSelectedDate) {
          conflictReason = `${selectedSwapColleague.fullName} đã có ca ngày ${selectedMySwapShift.dateString}`;
        }
      }
      return { shift, conflictReason };
    });
  }, [selectedSwapColleague, selectedMySwapShift, colleagueFreeOnSelectedDate, swapOptions?.myOccupiedDates]);

  const pendingMySwapCount = useMemo(
    () => (swapOptions?.mySwapRequests || []).filter((r) => r.status === 'PENDING').length,
    [swapOptions]
  );

  const handleSubmitSwapRequest = async (e: React.FormEvent) => {
    e.preventDefault();
    setSwapModalError(null);

    if (!swapMyScheduleId) {
      setSwapModalError('Bạn chưa có ca trực nào từ ngày mai trở đi để yêu cầu đổi ca.');
      return;
    }
    if (!swapTargetStaffId) {
      setSwapModalError('Vui lòng chọn nhân viên thuộc cùng showroom để đổi ca.');
      return;
    }
    if (!swapTargetScheduleId && !colleagueFreeOnSelectedDate) {
      setSwapModalError(
        `${selectedSwapColleague?.fullName || 'Đồng nghiệp'} đã có ca trực vào ngày ${selectedMySwapShift?.dateString || ''}. Vui lòng chọn một ca khác ngày của đồng nghiệp để hoán đổi chéo hoặc chọn đồng nghiệp khác đang trống lịch.`
      );
      return;
    }
    if (!swapReason.trim()) {
      setSwapModalError('Vui lòng nhập lý do xin đổi ca.');
      return;
    }

    setIsSubmittingSwap(true);
    try {
      const res = await staffService.createSwapRequest({
        requesterScheduleId: Number(swapMyScheduleId),
        targetStaffId: Number(swapTargetStaffId),
        targetScheduleId: swapTargetScheduleId ? Number(swapTargetScheduleId) : null,
        reason: swapReason.trim(),
      });
      showToast(res.message || 'Đã gửi yêu cầu đổi ca tới Admin chi nhánh!');
      notifyLocalScheduleSync();
      setSwapReason('');
      setSwapTargetScheduleId('');
      const refreshed = await staffService.getSwapOptions();
      setSwapOptions(refreshed);
      setShowSwapModal(false);
    } catch (err: unknown) {
      const serverMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      const msg = serverMsg || (err instanceof Error ? err.message : 'Không thể gửi yêu cầu đổi ca.');
      setSwapModalError(msg);
      showToast(msg, 'error');
    } finally {
      setIsSubmittingSwap(false);
    }
  };

  const renderCheckInOutCard = () => {
    const shift = attendanceTimerState?.todayShift;
    return (
      <div
        className={cn(
          'p-5 rounded-2xl border shadow-sm space-y-4 transition-colors',
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
        )}
      >
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <Timer className="w-4 h-4 text-indigo-500" />
            <h3 className="text-xs font-bold uppercase tracking-wider text-indigo-500">
              Chấm Công Ca Hành Chính Hôm Nay
            </h3>
          </div>
          <span
            className={cn(
              'text-[11px] font-mono px-2 py-0.5 rounded border',
              isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-[#89CEFF]' : 'bg-slate-100 border-slate-200 text-slate-700'
            )}
          >
            08:00 - 17:30
          </span>
        </div>

        {!shift ? (
          <div
            className={cn(
              'p-4 rounded-xl border text-center text-xs space-y-1',
              isDarkMode ? 'bg-[#171F33]/60 border-[#3E4850]/40 text-slate-400' : 'bg-slate-50 border-slate-200 text-slate-500'
            )}
          >
            <p className="font-semibold">Hôm nay ({formatDDMMYYYY(syncedNowDate)}) bạn chưa có lịch trực.</p>
            <p className="text-[11px]">Lịch trực do Admin phân công tại showroom sẽ hiển thị ở bảng bên cạnh.</p>
          </div>
        ) : (
          <div className="space-y-3">
            {/* Status + Task Summary */}
            <div
              className={cn(
                'p-3 rounded-xl border space-y-1.5 text-xs',
                isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-slate-50 border-slate-200'
              )}
            >
              <div className="flex items-center justify-between">
                <span className="text-slate-400 text-[11px]">Trạng thái hiện tại:</span>
                {(() => {
                  const statusToDisplay = attendanceTimerState?.liveStatus || shift.status;
                  const badge = getStatusBadge(statusToDisplay, shift.lateMinutes, isDarkMode);
                  return (
                    <span className={cn('px-2 py-0.5 rounded-full text-[11px] font-bold border inline-flex items-center gap-1.5', badge.cls)}>
                      <span className={cn('w-1.5 h-1.5 rounded-full', badge.dot)} />
                      {badge.label}
                    </span>
                  );
                })()}
              </div>
              <p className={cn('text-[11px] leading-relaxed', isDarkMode ? 'text-slate-300' : 'text-slate-700')}>
                <strong className="text-indigo-500">Nhiệm vụ:</strong> {shift.specificTask}
              </p>
            </div>

            {/* CHƯA NHẬN CA -> Countdown + Check-in (chỉ mở từ 07:00) */}
            {attendanceTimerState && attendanceTimerState.liveStatus === 'CHUA_NHAN_CA' && (
              <div className="space-y-3">
                <div
                  className={cn(
                    'p-3.5 rounded-xl border text-center space-y-1',
                    attendanceTimerState.isAfterStart
                      ? isDarkMode
                        ? 'bg-rose-950/30 border-rose-500/40 text-rose-300'
                        : 'bg-rose-50 border-rose-200 text-rose-700'
                      : attendanceTimerState.isBeforeOpen
                      ? isDarkMode
                        ? 'bg-slate-900/70 border-slate-600/50 text-slate-300'
                        : 'bg-slate-100 border-slate-300 text-slate-700'
                      : isDarkMode
                      ? 'bg-emerald-950/30 border-emerald-500/40 text-emerald-300'
                      : 'bg-emerald-50 border-emerald-200 text-emerald-700'
                  )}
                >
                  <div className="text-[11px] font-semibold uppercase tracking-wide">
                    {attendanceTimerState.isAfterStart
                      ? 'Đã quá giờ vào ca 08:00 (Đang tính đi trễ)'
                      : attendanceTimerState.isBeforeOpen
                      ? 'Chưa đến giờ vào ca (Cổng Check-in mở lúc 07:00)'
                      : 'Cổng Check-in đang mở (Trước 08:00 hợp lệ)'}
                  </div>
                  <div className="text-2xl font-black font-mono tracking-wider">
                    {attendanceTimerState.isAfterStart
                      ? `+${formatDurationHMS(attendanceTimerState.lateSeconds)}`
                      : attendanceTimerState.isBeforeOpen
                      ? formatDurationHMS(attendanceTimerState.diffToOpenSec)
                      : formatDurationHMS(attendanceTimerState.diffToStartSec)}
                  </div>
                  <div className="text-[11px]">
                    {attendanceTimerState.isAfterStart
                      ? `Nếu Check-in bây giờ sẽ ghi nhận trễ ${attendanceTimerState.liveLateMinutes} phút`
                      : attendanceTimerState.isBeforeOpen
                      ? `Còn ${formatDurationHMS(attendanceTimerState.diffToStartSec)} đến giờ vào ca chuẩn 08:00`
                      : 'Ấn Check-in trước 08:00 để được tính đúng giờ'}
                  </div>
                </div>

                <button
                  type="button"
                  onClick={handleCheckIn}
                  disabled={!attendanceTimerState.canCheckInLive || isCheckingIn}
                  className={cn(
                    'w-full py-2.5 px-4 rounded-xl text-xs font-bold text-white shadow-md transition-all flex items-center justify-center gap-2 cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed',
                    attendanceTimerState.isBeforeOpen
                      ? 'bg-slate-600'
                      : attendanceTimerState.isAfterStart
                      ? 'bg-amber-600 hover:bg-amber-500'
                      : 'bg-emerald-600 hover:bg-emerald-500'
                  )}
                >
                  {isCheckingIn ? (
                    <Loader2 className="w-4 h-4 animate-spin" />
                  ) : (
                    <LogIn className="w-4 h-4" />
                  )}
                  <span>
                    {attendanceTimerState.isBeforeOpen
                      ? 'Chưa đến giờ vào ca (Mở Check-in lúc 07:00)'
                      : attendanceTimerState.isAfterStart
                      ? `Check-in Vào Ca (Trễ ${attendanceTimerState.liveLateMinutes} phút)`
                      : 'Check-in Vào Ca (Hợp Lệ)'}
                  </span>
                </button>
              </div>
            )}

            {/* ĐANG TRỰC -> Check-in timestamp + Countdown to 17:30 + Check-out */}
            {attendanceTimerState && attendanceTimerState.liveStatus === 'DANG_TRUC' && (
              <div className="space-y-3">
                <div
                  className={cn(
                    'p-3 rounded-xl border text-xs flex items-center justify-between',
                    isDarkMode ? 'bg-[#171F33] border-[#3E4850]/60' : 'bg-blue-50/70 border-blue-200'
                  )}
                >
                  <span>Giờ Check-in thực tế:</span>
                  <strong className="font-mono">
                    {shift.checkInTime}{' '}
                    {shift.lateMinutes > 0 ? (
                      <span className="text-amber-500">(Trễ {shift.lateMinutes}p)</span>
                    ) : (
                      <span className="text-emerald-500">(Đúng giờ)</span>
                    )}
                  </strong>
                </div>

                <div
                  className={cn(
                    'p-3.5 rounded-xl border text-center space-y-1',
                    attendanceTimerState.isEndReached
                      ? isDarkMode
                        ? 'bg-emerald-950/30 border-emerald-500/40 text-emerald-300'
                        : 'bg-emerald-50 border-emerald-200 text-emerald-700'
                      : isDarkMode
                      ? 'bg-cyan-950/30 border-cyan-500/40 text-cyan-300'
                      : 'bg-cyan-50 border-cyan-200 text-cyan-700'
                  )}
                >
                  <div className="text-[11px] font-semibold uppercase tracking-wide">
                    {attendanceTimerState.isEndReached
                      ? 'Đã đến giờ hoàn thành ca (17:30)'
                      : 'Thời gian còn lại đến giờ tan ca (17:30)'}
                  </div>
                  <div className="text-2xl font-black font-mono tracking-wider">
                    {attendanceTimerState.isEndReached
                      ? '00:00:00'
                      : formatDurationHMS(attendanceTimerState.diffToEndSec)}
                  </div>
                </div>

                <div>
                  <label className="block text-[11px] font-semibold mb-1 text-slate-400">
                    Ghi chú kết quả công việc trong ca (gửi Admin khi Check-out):
                  </label>
                  <textarea
                    rows={2}
                    value={checkoutNote}
                    onChange={(e) => setCheckoutNote(e.target.value)}
                    placeholder="VD: Đã tiếp 4 khách xem xe, hoàn tất 2 hồ sơ lái thử..."
                    className={cn(
                      'w-full px-3 py-2 rounded-xl border text-xs resize-none focus:outline-none',
                      isDarkMode
                        ? 'bg-[#171F33] border-[#3E4850] text-white placeholder:text-slate-500'
                        : 'bg-slate-50 border-slate-200 text-slate-900 placeholder:text-slate-400'
                    )}
                  />
                </div>

                <button
                  type="button"
                  onClick={handleCheckOut}
                  disabled={!attendanceTimerState.isEndReached || isCheckingOut}
                  className="w-full py-2.5 px-4 rounded-xl text-xs font-bold bg-indigo-600 hover:bg-indigo-500 text-white shadow-md transition-all flex items-center justify-center gap-2 cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  {isCheckingOut ? (
                    <Loader2 className="w-4 h-4 animate-spin" />
                  ) : (
                    <LogOut className="w-4 h-4" />
                  )}
                  <span>
                    {attendanceTimerState.isEndReached
                      ? 'Check-out & Hoàn Tất Ca Trực'
                      : `Mở Check-out lúc 17:30 (Còn ${formatDurationHMS(attendanceTimerState.diffToEndSec)})`}
                  </span>
                </button>
              </div>
            )}

            {/* HOAN_THANH / HOAN_THANH_TRE */}
            {(shift.status === 'HOAN_THANH' || shift.status === 'HOAN_THANH_TRE') && (
              <div
                className={cn(
                  'p-3.5 rounded-xl border space-y-2 text-xs',
                  shift.status === 'HOAN_THANH_TRE'
                    ? isDarkMode
                      ? 'bg-amber-950/25 border-amber-500/40'
                      : 'bg-amber-50 border-amber-200'
                    : isDarkMode
                    ? 'bg-emerald-950/25 border-emerald-500/40'
                    : 'bg-emerald-50 border-emerald-200'
                )}
              >
                <div className="flex items-center justify-between">
                  <span>Check-in:</span>
                  <strong className="font-mono">
                    {shift.checkInTime || '-'}
                    {shift.lateMinutes > 0 && ` (Trễ ${shift.lateMinutes} phút)`}
                  </strong>
                </div>
                <div className="flex items-center justify-between">
                  <span>Check-out:</span>
                  <strong className="font-mono">{shift.checkOutTime || '-'}</strong>
                </div>
                <div className="flex items-center justify-between">
                  <span>Tổng thời gian trực:</span>
                  <strong className="font-mono">{formatWorkMinutes(shift.actualWorkMinutes)}</strong>
                </div>
                {shift.checkoutNote && (
                  <div className="pt-1.5 border-t border-slate-500/20 text-[11px] opacity-90">
                    <strong>Báo cáo cuối ca:</strong> {shift.checkoutNote}
                  </div>
                )}
              </div>
            )}

            {/* VANG_MAT */}
            {attendanceTimerState && attendanceTimerState.liveStatus === 'VANG_MAT' && (
              <div
                className={cn(
                  'p-3 rounded-xl border text-xs flex items-center gap-2',
                  isDarkMode ? 'bg-rose-950/30 border-rose-500/40 text-rose-300' : 'bg-rose-50 border-rose-200 text-rose-700'
                )}
              >
                <AlertTriangle className="w-4 h-4 flex-shrink-0" />
                <span>Đã hết khung giờ Ca Hành Chính (17:30) mà chưa Check-in. Trạng thái ghi nhận: Vắng mặt.</span>
              </div>
            )}
          </div>
        )}
      </div>
    );
  };

  return (
    <div className={cn('space-y-6 transition-colors duration-300', isDarkMode ? 'text-[#DAE2FD]' : 'text-slate-800')}>
      {/* Toast Notification */}
      {toast && (
        <div
          className={cn(
            'fixed top-20 right-8 z-50 flex items-center gap-3 px-4 py-3 text-white text-sm font-medium rounded-xl shadow-xl border animate-in fade-in slide-in-from-top-4 duration-300',
            toast.type === 'success' ? 'bg-emerald-600 border-emerald-500' : 'bg-rose-600 border-rose-500'
          )}
        >
          <CheckCircle2 className="w-5 h-5 flex-shrink-0" />
          <span>{toast.message}</span>
        </div>
      )}

      {/* Header Bar */}
      <div
        className={cn(
          'flex flex-col md:flex-row md:items-center justify-between gap-4 p-5 rounded-2xl border transition-colors shadow-sm',
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
        )}
      >
        <div>
          <h1 className={cn('text-xl md:text-2xl font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
            Hồ Sơ Nhân Sự & Lịch Phân Công Ca Trực
          </h1>
          <p className={cn('text-sm mt-0.5', isDarkMode ? 'text-[#88929B]' : 'text-slate-500')}>
            Theo dõi lịch trực Ca Hành Chính (08:00 - 17:30) tại showroom, đếm ngược giờ vào ca và chấm công Check-in / Check-out.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div
            className={cn(
              'flex items-center gap-1.5 text-[11px] font-mono font-bold px-2.5 py-2 rounded-xl border',
              isDarkMode ? 'bg-emerald-500/10 border-emerald-500/30 text-emerald-400' : 'bg-emerald-50 border-emerald-200 text-emerald-700'
            )}
            title="Tự động đồng bộ lịch trực & trạng thái real-time"
          >
            <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
            <span>Real-time</span>
          </div>

          <div
            className={cn(
              'flex items-center gap-2 text-xs font-mono px-3 py-2 rounded-xl border transition-colors',
              isDarkMode ? 'bg-[#171F33] border-[#3E4850]/50 text-[#89CEFF]' : 'bg-slate-100 border-slate-200 text-slate-700'
            )}
          >
            <Clock className="w-4 h-4 text-indigo-500" />
            <span>Giờ hệ thống: {currentTimeDisplay}</span>
          </div>

          <button
            type="button"
            onClick={() => fetchAllData(selectedWeekStart)}
            className={cn(
              'px-3.5 py-2 rounded-xl border text-xs font-medium flex items-center gap-1.5 cursor-pointer transition-colors',
              isDarkMode
                ? 'bg-[#131B2E] border-[#3E4850]/50 hover:bg-[#1C2640] text-slate-200'
                : 'bg-slate-50 border-slate-200 hover:bg-slate-100 text-slate-700'
            )}
          >
            <RefreshCw className={cn('w-3.5 h-3.5', isLoading && 'animate-spin')} />
            Làm mới
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="flex flex-col items-center justify-center p-16 space-y-3">
          <Loader2 className="w-8 h-8 animate-spin text-indigo-500" />
          <p className="text-xs font-mono text-slate-400">Đang tải hồ sơ nhân sự và lịch trực Ca Hành Chính...</p>
        </div>
      ) : error ? (
        <div
          className={cn(
            'p-10 text-center rounded-2xl border space-y-3',
            isDarkMode ? 'bg-[#0B1326] border-red-900/50 text-red-300' : 'bg-red-50 border-red-200 text-red-700'
          )}
        >
          <p className="text-sm font-semibold">{error}</p>
          <button
            type="button"
            onClick={() => fetchAllData()}
            className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-bold cursor-pointer inline-flex items-center gap-1.5"
          >
            <RefreshCw className="w-3.5 h-3.5" /> Thử lại
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
          {/* LEFT COLUMN (4 COLS): CHECK-IN TIMER + PROFILE */}
          <div className="lg:col-span-4 space-y-6">
            {/* Bộ đếm ngược & Check-in / Check-out */}
            {renderCheckInOutCard()}

            {/* Staff Profile Card */}
            <div
              className={cn(
                'p-6 rounded-2xl border shadow-sm relative overflow-hidden transition-colors',
                isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
              )}
            >
              <div className="flex flex-col items-center text-center">
                <div className="relative">
                  <div className="w-20 h-20 rounded-full bg-gradient-to-tr from-indigo-600 to-blue-500 p-0.5 shadow-lg">
                    <div
                      className={cn(
                        'w-full h-full rounded-full flex items-center justify-center font-bold text-2xl',
                        isDarkMode ? 'bg-[#0B1326] text-indigo-400' : 'bg-white text-indigo-600'
                      )}
                    >
                      {initials}
                    </div>
                  </div>
                </div>

                <h2 className={cn('text-lg font-bold mt-3', isDarkMode ? 'text-white' : 'text-slate-900')}>
                  {profile?.fullName || '-'}
                </h2>
                <div className="flex items-center gap-1.5 mt-0.5">
                  <span
                    className={cn(
                      'text-xs font-mono font-semibold px-2 py-0.5 rounded border',
                      isDarkMode
                        ? 'bg-indigo-500/10 text-indigo-400 border-indigo-500/30'
                        : 'bg-indigo-50 text-indigo-700 border-indigo-200'
                    )}
                  >
                    {profile?.staffCode || '-'}
                  </span>
                  <span className={cn('text-xs', isDarkMode ? 'text-[#88929B]' : 'text-slate-500')}>
                    {profile?.roleLabel || 'Tư Vấn Bán Hàng'}
                  </span>
                </div>
              </div>

              <div
                className={cn(
                  'mt-5 pt-4 border-t space-y-2.5 text-xs transition-colors',
                  isDarkMode ? 'border-[#3E4850]/40' : 'border-slate-200'
                )}
              >
                <div className={cn('flex items-center justify-between gap-2', isDarkMode ? 'text-[#BEC8D2]' : 'text-slate-600')}>
                  <span className="flex items-center gap-2 flex-shrink-0">
                    <Building2 className="w-3.5 h-3.5 text-slate-400" />
                    Showroom:
                  </span>
                  <span className={cn('font-semibold text-right', isDarkMode ? 'text-white' : 'text-slate-900')}>
                    {profile?.showroomName || '-'}
                  </span>
                </div>
                <div className={cn('flex items-center justify-between gap-2', isDarkMode ? 'text-[#BEC8D2]' : 'text-slate-600')}>
                  <span className="flex items-center gap-2 flex-shrink-0">
                    <Mail className="w-3.5 h-3.5 text-slate-400" />
                    Email:
                  </span>
                  <span className={cn('font-mono truncate', isDarkMode ? 'text-white' : 'text-slate-900')}>
                    {profile?.email || '-'}
                  </span>
                </div>
                <div className={cn('flex items-center justify-between gap-2', isDarkMode ? 'text-[#BEC8D2]' : 'text-slate-600')}>
                  <span className="flex items-center gap-2 flex-shrink-0">
                    <Phone className="w-3.5 h-3.5 text-slate-400" />
                    Số điện thoại:
                  </span>
                  <span className={cn('font-mono', isDarkMode ? 'text-white' : 'text-slate-900')}>
                    {profile?.phone || '-'}
                  </span>
                </div>
                <div className={cn('flex items-center justify-between gap-2', isDarkMode ? 'text-[#BEC8D2]' : 'text-slate-600')}>
                  <span className="flex items-center gap-2 flex-shrink-0">
                    <BadgeCheck className="w-3.5 h-3.5 text-emerald-500" />
                    Trạng thái:
                  </span>
                  <span className="font-semibold text-emerald-500">
                    {profile?.accountStatus === 'HOAT_DONG' ? 'Đang hoạt động' : profile?.accountStatus || '-'}
                  </span>
                </div>
              </div>

              <div className={cn('mt-5 pt-4 border-t space-y-2.5', isDarkMode ? 'border-[#3E4850]/40' : 'border-slate-200')}>
                <button
                  type="button"
                  onClick={() => setShowPasswordModal(true)}
                  className={cn(
                    'w-full flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold rounded-xl border transition-colors cursor-pointer',
                    isDarkMode
                      ? 'bg-[#171F33] text-[#DAE2FD] border-[#3E4850]/60 hover:bg-[#222A3D]'
                      : 'bg-slate-100 text-slate-700 border-slate-200 hover:bg-slate-200'
                  )}
                >
                  <Lock className="w-3.5 h-3.5" />
                  <span>Đổi Mật Khẩu Đăng Nhập</span>
                </button>

                <button
                  type="button"
                  onClick={handleOpenSwapModal}
                  className={cn(
                    'w-full flex items-center justify-center gap-2 px-3 py-2 text-xs font-semibold rounded-xl border transition-colors cursor-pointer relative',
                    isDarkMode
                      ? 'bg-indigo-500/15 text-indigo-300 border-indigo-500/40 hover:bg-indigo-500/25'
                      : 'bg-indigo-50 text-indigo-700 border-indigo-200 hover:bg-indigo-100'
                  )}
                >
                  <ArrowRightLeft className="w-3.5 h-3.5" />
                  <span>Yêu Cầu Đổi Ca</span>
                  {pendingMySwapCount > 0 && (
                    <span className="px-1.5 py-0.2 rounded-full text-[10px] font-mono font-bold bg-amber-500 text-white">
                      {pendingMySwapCount}
                    </span>
                  )}
                </button>
              </div>
            </div>
          </div>

          {/* RIGHT COLUMN (8 COLS): WEEKLY SCHEDULE MATRIX + UPCOMING LIST (REPLACING HANDOVER FORM) */}
          <div className="lg:col-span-8 space-y-6">
            {/* Weekly Calendar Section */}
            <div
              className={cn(
                'p-5 rounded-2xl border shadow-sm space-y-4 transition-colors',
                isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
              )}
            >
              <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 pb-3 border-b border-slate-500/20">
                <div>
                  <div className="flex items-center gap-2">
                    <Calendar className="w-5 h-5 text-indigo-500" />
                    <h3 className={cn('font-bold text-base', isDarkMode ? 'text-white' : 'text-slate-900')}>
                      Lịch Phân Công Ca Trực Showroom
                    </h3>
                  </div>
                  <p className="text-xs text-slate-400 mt-0.5">
                    Chi nhánh: <strong className={isDarkMode ? 'text-[#89CEFF]' : 'text-indigo-600'}>{weeklyData?.showroomName || profile?.showroomName}</strong> • Chỉ áp dụng Ca Hành Chính (08:00 - 17:30)
                  </p>
                </div>

                {/* Scope Filter */}
                <div
                  className={cn(
                    'flex items-center p-1 rounded-xl border text-xs self-start md:self-auto',
                    isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/60' : 'bg-slate-100 border-slate-200'
                  )}
                >
                  <button
                    type="button"
                    onClick={() => setScopeFilter('ALL')}
                    className={cn(
                      'px-3 py-1.5 rounded-lg font-semibold transition-all cursor-pointer',
                      scopeFilter === 'ALL'
                        ? 'bg-indigo-600 text-white shadow-xs'
                        : isDarkMode
                        ? 'text-slate-400 hover:text-white'
                        : 'text-slate-600 hover:text-slate-900'
                    )}
                  >
                    Cả Showroom
                  </button>
                  <button
                    type="button"
                    onClick={() => setScopeFilter('MINE')}
                    className={cn(
                      'px-3 py-1.5 rounded-lg font-semibold transition-all cursor-pointer',
                      scopeFilter === 'MINE'
                        ? 'bg-indigo-600 text-white shadow-xs'
                        : isDarkMode
                        ? 'text-slate-400 hover:text-white'
                        : 'text-slate-600 hover:text-slate-900'
                    )}
                  >
                    Chỉ Ca Của Tôi
                  </button>
                </div>
              </div>

              {/* Week Navigator Bar (Hình 3 style, hiding empty past weeks) */}
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    onClick={() => handleNavigateWeek(weekMeta.prevTarget)}
                    disabled={!weekMeta.prevTarget}
                    title={
                      weekMeta.prevTarget
                        ? 'Xem tuần trước có lịch trực'
                        : 'Không có lịch trực ở các tuần trước'
                    }
                    className={cn(
                      'p-2 rounded-lg border transition-colors cursor-pointer disabled:opacity-35 disabled:cursor-not-allowed',
                      isDarkMode
                        ? 'border-[#3E4850] bg-[#131B2E] text-slate-300 hover:text-white'
                        : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                    )}
                  >
                    <ChevronLeft className="w-4 h-4" />
                  </button>

                  <div
                    className={cn(
                      'flex items-center gap-2 px-3.5 py-2 rounded-lg border text-xs font-mono font-bold',
                      isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200 text-slate-900'
                    )}
                  >
                    <Clock className="w-3.5 h-3.5 text-blue-500" />
                    <span>
                      Tuần {weekMeta.weekNumber} ({weekMeta.rangeLabel})
                    </span>
                  </div>

                  <button
                    type="button"
                    onClick={() => handleNavigateWeek(weekMeta.nextTarget)}
                    title="Xem tuần tiếp theo"
                    className={cn(
                      'p-2 rounded-lg border transition-colors cursor-pointer',
                      isDarkMode
                        ? 'border-[#3E4850] bg-[#131B2E] text-slate-300 hover:text-white'
                        : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                    )}
                  >
                    <ChevronRight className="w-4 h-4" />
                  </button>

                  <button
                    type="button"
                    onClick={() => handleNavigateWeek(weekMeta.currentWeekStart)}
                    className={cn(
                      'px-3 py-2 rounded-lg border text-xs font-semibold cursor-pointer transition-colors',
                      isDarkMode
                        ? 'border-[#3E4850] text-[#89CEFF] hover:bg-[#171F33]'
                        : 'border-slate-300 text-blue-600 hover:bg-slate-50'
                    )}
                  >
                    Hôm nay
                  </button>
                </div>

                {weekMeta.pastWeeks.length > 0 && (
                  <div className="flex items-center gap-2 text-[11px]">
                    <span className="text-slate-400">Tuần trước có lịch:</span>
                    <select
                      value={
                        weekMeta.pastWeeks.includes(weekMeta.activeStart) ? weekMeta.activeStart : ''
                      }
                      onChange={(e) => {
                        if (e.target.value) handleNavigateWeek(e.target.value);
                      }}
                      className={cn(
                        'px-2 py-1 rounded-lg border text-[11px] font-mono cursor-pointer',
                        isDarkMode ? 'bg-[#131B2E] border-[#3E4850] text-slate-200' : 'bg-slate-50 border-slate-300 text-slate-700'
                      )}
                    >
                      <option value="">-- Chọn tuần cũ có dữ liệu --</option>
                      {weekMeta.pastWeeks
                        .slice()
                        .reverse()
                        .map((wIso) => {
                          const d = parseIsoDate(wIso);
                          return (
                            <option key={wIso} value={wIso}>
                              Tuần {getWeekNumber(d)} (từ {formatDDMMYYYY(d)})
                            </option>
                          );
                        })}
                    </select>
                  </div>
                )}
              </div>

              {/* 7-Day Schedule Cards Grid */}
              <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
                {weekMeta.days.map((day) => {
                  const dayShifts = filteredWeekShifts.filter((s) => s.ngayTruc === day.isoDate);
                  return (
                    <div
                      key={day.isoDate}
                      className={cn(
                        'rounded-xl border p-3 space-y-2.5 transition-colors',
                        day.isToday
                          ? isDarkMode
                            ? 'bg-[#131F38] border-indigo-500/70 ring-1 ring-indigo-500/30'
                            : 'bg-indigo-50/50 border-indigo-400'
                          : isDarkMode
                          ? 'bg-[#131B2E]/70 border-[#3E4850]/50'
                          : 'bg-slate-50/70 border-slate-200'
                      )}
                    >
                      <div className="flex items-center justify-between pb-2 border-b border-slate-500/20">
                        <div>
                          <div className="flex items-center gap-1.5">
                            <span className={cn('text-xs font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
                              {day.label}
                            </span>
                            {day.isToday && (
                              <span className="px-1.5 py-0.5 rounded bg-indigo-600 text-white text-[9px] font-mono font-bold">
                                HÔM NAY
                              </span>
                            )}
                          </div>
                          <span className="text-[11px] font-mono text-slate-400">{day.dateStr}</span>
                        </div>
                        <span className="text-[10px] font-mono text-slate-400">{dayShifts.length} ca</span>
                      </div>

                      {dayShifts.length === 0 ? (
                        <div className="py-4 text-center text-[11px] text-slate-400">
                          Chưa có phân công ca
                        </div>
                      ) : (
                        <div className="space-y-2">
                          {dayShifts.map((shift) => {
                            const badge = getStatusBadge(shift.status, shift.lateMinutes, isDarkMode);
                            return (
                              <div
                                key={shift.id}
                                className={cn(
                                  'p-2.5 rounded-lg border text-xs space-y-1.5',
                                  shift.isMine
                                    ? isDarkMode
                                      ? 'bg-[#0B1326] border-blue-500/50'
                                      : 'bg-white border-blue-400 shadow-2xs'
                                    : isDarkMode
                                    ? 'bg-[#0B1326]/70 border-[#3E4850]/40'
                                    : 'bg-white border-slate-200'
                                )}
                              >
                                <div className="flex items-center justify-between gap-1">
                                  <span className="px-1.5 py-0.5 rounded text-[10px] font-mono font-bold bg-purple-500/15 text-purple-400 border border-purple-500/30">
                                    HÀNH CHÍNH (08:00-17:30)
                                  </span>
                                  {shift.isMine && (
                                    <span className="px-1.5 py-0.5 rounded text-[9px] font-bold bg-blue-600 text-white">
                                      Ca của tôi
                                    </span>
                                  )}
                                </div>

                                <div className="flex items-center justify-between gap-2">
                                  <div className="font-bold truncate">{shift.staffName}</div>
                                  <span className="text-[10px] font-mono text-slate-400">{shift.staffCode}</span>
                                </div>

                                <p className="text-[11px] text-slate-400 line-clamp-2 leading-snug">
                                  {shift.specificTask}
                                </p>

                                <div className="flex items-center justify-between pt-1 border-t border-slate-500/15 text-[10px]">
                                  <span className={cn('px-1.5 py-0.5 rounded border font-semibold inline-flex items-center gap-1', badge.cls)}>
                                    <span className={cn('w-1.5 h-1.5 rounded-full', badge.dot)} />
                                    {badge.label}
                                  </span>
                                  {shift.checkInTime && (
                                    <span className="font-mono text-slate-400">
                                      Vào: {shift.checkInTime.slice(0, 5)}
                                      {shift.checkOutTime ? ` • Ra: ${shift.checkOutTime.slice(0, 5)}` : ''}
                                    </span>
                                  )}
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Shift History (Lịch Sử Ca Trực) */}
            <div
              className={cn(
                'p-5 rounded-2xl border shadow-sm space-y-3 transition-colors',
                isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
              )}
            >
              <div className="flex items-center justify-between pb-2.5 border-b border-slate-500/20">
                <div className="flex items-center gap-2">
                  <CalendarDays className="w-5 h-5 text-blue-500" />
                  <div>
                    <h3 className={cn('font-bold text-sm', isDarkMode ? 'text-white' : 'text-slate-900')}>
                      Lịch Sử Ca Trực ({filteredHistoryShifts.length})
                    </h3>
                    <p className="text-[11px] text-slate-400">
                      Theo dõi các ca trực đã thực hiện, thời gian Check-in / Check-out và kết quả hoàn thành tại showroom của bạn.
                    </p>
                  </div>
                </div>
                <Users className="w-4 h-4 text-slate-400" />
              </div>

              {filteredHistoryShifts.length === 0 ? (
                <div className="p-6 text-center text-xs text-slate-400">
                  Chưa có lịch sử ca trực nào được ghi nhận.
                </div>
              ) : (
                <div className="space-y-2 max-h-80 overflow-y-auto pr-1">
                  {filteredHistoryShifts.map((item) => {
                    const badge = getStatusBadge(item.status, item.lateMinutes, isDarkMode);
                    return (
                      <div
                        key={`up-${item.id}`}
                        className={cn(
                          'p-3 rounded-xl border flex flex-col sm:flex-row sm:items-center justify-between gap-3 text-xs',
                          item.isToday
                            ? isDarkMode
                              ? 'bg-[#17233B] border-indigo-500/60'
                              : 'bg-indigo-50/70 border-indigo-300'
                            : isDarkMode
                            ? 'bg-[#131B2E] border-[#3E4850]/50'
                            : 'bg-slate-50 border-slate-200'
                        )}
                      >
                        <div className="space-y-1 min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-mono font-bold text-indigo-500">
                              {item.dayLabel}, {item.dateString}
                            </span>
                            {item.isToday && (
                              <span className="px-1.5 py-0.5 rounded bg-indigo-600 text-white text-[10px] font-bold">
                                HÔM NAY
                              </span>
                            )}
                            <span className="px-2 py-0.5 rounded bg-purple-500/15 text-purple-400 border border-purple-500/30 font-mono text-[10px] font-bold">
                              Ca Hành Chính (08:00 - 17:30)
                            </span>
                            {item.isMine && (
                              <span className="px-1.5 py-0.5 rounded bg-blue-600 text-white text-[10px] font-bold">
                                Ca của tôi
                              </span>
                            )}
                          </div>
                          <div className="flex items-center gap-2">
                            <strong>{item.staffName}</strong>
                            <span className="font-mono text-[11px] text-slate-400">({item.staffCode})</span>
                          </div>
                          <p className="text-[11px] text-slate-400 flex items-start gap-1.5">
                            <FileText className="w-3.5 h-3.5 flex-shrink-0 mt-0.5 text-slate-400" />
                            <span>{item.specificTask}</span>
                          </p>
                        </div>

                        <div className="flex sm:flex-col items-center sm:items-end justify-between gap-1 flex-shrink-0">
                          <span className={cn('px-2.5 py-1 rounded-full text-[11px] font-bold border inline-flex items-center gap-1.5', badge.cls)}>
                            <span className={cn('w-1.5 h-1.5 rounded-full', badge.dot)} />
                            {badge.label}
                          </span>
                          {item.checkInTime && (
                            <span className="text-[10px] font-mono text-slate-400">
                              Vào: {item.checkInTime}
                              {item.checkOutTime ? ` • Ra: ${item.checkOutTime}` : ''}
                            </span>
                          )}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        </div>
      )}

      {/* MODAL CHANGE PASSWORD */}
      {showPasswordModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs">
          <div
            className={cn(
              'w-full max-w-md rounded-2xl border p-6 shadow-2xl space-y-4',
              isDarkMode ? 'bg-[#0B1326] border-[#3E4850] text-white' : 'bg-white border-slate-200 text-slate-900'
            )}
          >
            <div className="flex items-center justify-between pb-3 border-b border-slate-500/20">
              <div className="flex items-center gap-2">
                <Lock className="w-5 h-5 text-indigo-500" />
                <h3 className="font-bold text-base">Đổi Mật Khẩu Tài Khoản Nhân Sự</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowPasswordModal(false)}
                className="p-1 text-slate-400 hover:text-white cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="space-y-3 text-xs">
              <div>
                <label className="block font-semibold mb-1">Mật khẩu hiện tại:</label>
                <input
                  type="password"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  className={cn(
                    'w-full px-3 py-2 rounded-xl border focus:outline-none',
                    isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200'
                  )}
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Mật khẩu mới (tối thiểu 6 ký tự):</label>
                <input
                  type="password"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  className={cn(
                    'w-full px-3 py-2 rounded-xl border focus:outline-none',
                    isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200'
                  )}
                />
              </div>
              <div>
                <label className="block font-semibold mb-1">Xác nhận mật khẩu mới:</label>
                <input
                  type="password"
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  className={cn(
                    'w-full px-3 py-2 rounded-xl border focus:outline-none',
                    isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200'
                  )}
                />
              </div>
            </div>

            <div className="flex items-center justify-end gap-2 pt-3 border-t border-slate-500/20">
              <button
                type="button"
                onClick={() => setShowPasswordModal(false)}
                className="px-4 py-2 rounded-xl border border-slate-500/30 text-xs font-semibold cursor-pointer"
              >
                Hủy bỏ
              </button>
              <button
                type="button"
                onClick={handleChangePassword}
                disabled={isChangingPassword}
                className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-bold cursor-pointer disabled:opacity-50"
              >
                {isChangingPassword ? 'Đang cập nhật...' : 'Lưu Mật Khẩu Mới'}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* MODAL SHIFT SWAP REQUEST (SAME SHOWROOM ONLY) */}
      {showSwapModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50 backdrop-blur-xs">
          <div
            className={cn(
              'w-full max-w-xl rounded-2xl border p-6 shadow-2xl space-y-4 max-h-[90vh] overflow-y-auto',
              isDarkMode ? 'bg-[#0B1326] border-[#3E4850] text-white' : 'bg-white border-slate-200 text-slate-900'
            )}
          >
            <div className="flex items-center justify-between pb-3 border-b border-slate-500/20">
              <div className="flex items-center gap-2.5">
                <div className="p-2 rounded-lg bg-indigo-500/15 text-indigo-500">
                  <ArrowRightLeft className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="font-bold text-base">Yêu Cầu Đổi Ca Trực Showroom</h3>
                  <p className="text-[11px] text-slate-400">
                    Chi nhánh: <strong className="text-indigo-400">{swapOptions?.showroomName || profile?.showroomName || '-'}</strong> • Ca Hành Chính (08:00 - 17:30)
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setShowSwapModal(false)}
                className="p-1 text-slate-400 hover:text-white cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {loadingSwapOptions ? (
              <div className="py-10 flex flex-col items-center justify-center gap-2 text-xs text-slate-400">
                <Loader2 className="w-6 h-6 animate-spin text-indigo-500" />
                <span>Đang tải danh sách nhân viên và lịch trực cùng showroom...</span>
              </div>
            ) : (
              <form onSubmit={handleSubmitSwapRequest} className="space-y-4 text-xs">
                {swapModalError && (
                  <div className="p-3 rounded-xl bg-rose-500/10 border border-rose-500/30 text-rose-500 text-xs">
                    {swapModalError}
                  </div>
                )}

                <div
                  className={cn(
                    'p-3 rounded-xl border text-[11px] flex items-center justify-between',
                    isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/60 text-slate-300' : 'bg-indigo-50/70 border-indigo-200 text-indigo-800'
                  )}
                >
                  <span>Phạm vi áp dụng: <strong>Nhân viên thuộc {swapOptions?.showroomName || profile?.showroomName}</strong></span>
                  <span className="font-mono font-bold">Từ ngày mai trở đi</span>
                </div>

                {/* 1. My shift to swap */}
                <div>
                  <label className="block font-semibold mb-1">
                    1. Ca Hành Chính hiện tại của bạn muốn đổi: <span className="text-rose-500">*</span>
                  </label>
                  <select
                    value={swapMyScheduleId}
                    onChange={(e) => {
                      setSwapMyScheduleId(e.target.value ? Number(e.target.value) : '');
                      setSwapTargetScheduleId('');
                    }}
                    disabled={!swapOptions?.mySwappableShifts?.length}
                    className={cn(
                      'w-full px-3 py-2.5 rounded-xl border focus:outline-none cursor-pointer disabled:opacity-60',
                      isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200 text-slate-900'
                    )}
                  >
                    {!swapOptions?.mySwappableShifts?.length ? (
                      <option value="">Bạn chưa có ca trực nào từ ngày mai trở đi</option>
                    ) : (
                      swapOptions.mySwappableShifts.map((s) => (
                        <option key={s.id} value={s.id}>
                          {s.dayLabel}, {s.dateString} — Ca Hành Chính (08:00 - 17:30)
                        </option>
                      ))
                    )}
                  </select>
                </div>

                {/* 2. Target colleague in same showroom */}
                <div>
                  <label className="block font-semibold mb-1">
                    2. Chọn đồng nghiệp cùng showroom ({swapOptions?.showroomName || profile?.showroomName}): <span className="text-rose-500">*</span>
                  </label>
                  <select
                    value={swapTargetStaffId}
                    onChange={(e) => {
                      setSwapTargetStaffId(e.target.value ? Number(e.target.value) : '');
                      setSwapTargetScheduleId('');
                    }}
                    disabled={!swapOptions?.colleagues?.length}
                    className={cn(
                      'w-full px-3 py-2.5 rounded-xl border focus:outline-none cursor-pointer disabled:opacity-60',
                      isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200 text-slate-900'
                    )}
                  >
                    {!swapOptions?.colleagues?.length ? (
                      <option value="">Showroom này hiện chưa có nhân viên khác</option>
                    ) : (
                      swapOptions.colleagues.map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.fullName} ({c.staffCode}) — {c.swappableShifts.length} ca sắp tới
                        </option>
                      ))
                    )}
                  </select>
                </div>

                {/* 3. Target colleague's shift OR one-way handover */}
                <div>
                  <label className="block font-semibold mb-1">
                    3. Chọn ca của đồng nghiệp muốn hoán đổi (hoặc nhờ trực thay):
                  </label>
                  <select
                    value={swapTargetScheduleId}
                    onChange={(e) => setSwapTargetScheduleId(e.target.value)}
                    disabled={!selectedSwapColleague}
                    className={cn(
                      'w-full px-3 py-2.5 rounded-xl border focus:outline-none cursor-pointer disabled:opacity-60',
                      isDarkMode ? 'bg-[#171F33] border-[#3E4850] text-white' : 'bg-slate-50 border-slate-200 text-slate-900'
                    )}
                  >
                    <option value="" disabled={!colleagueFreeOnSelectedDate}>
                      {colleagueFreeOnSelectedDate
                        ? `Nhờ trực thay trực tiếp ngày ${selectedMySwapShift?.dateString || ''} (Không đổi bù ca khác)`
                        : `Đồng nghiệp đã có ca ngày ${selectedMySwapShift?.dateString || ''} (Vui lòng chọn ca bên dưới để đổi chéo)`}
                    </option>
                    {evaluatedColleagueShifts.map(({ shift, conflictReason }) => (
                      <option key={shift.id} value={String(shift.id)} disabled={!!conflictReason}>
                        Đổi sang {shift.dayLabel}, {shift.dateString} — Ca Hành Chính (08:00 - 17:30)
                        {conflictReason ? ` [Không hợp lệ: ${conflictReason}]` : ''}
                      </option>
                    ))}
                  </select>
                </div>

                {/* 4. Reason */}
                <div>
                  <label className="block font-semibold mb-1">
                    4. Ghi chú lý do xin đổi ca: <span className="text-rose-500">*</span>
                  </label>
                  <textarea
                    rows={3}
                    value={swapReason}
                    onChange={(e) => setSwapReason(e.target.value)}
                    placeholder="VD: Gia đình có việc đột xuất cần về quê, đã trao đổi với đồng nghiệp hỗ trợ trực thay..."
                    className={cn(
                      'w-full px-3 py-2 rounded-xl border resize-none focus:outline-none',
                      isDarkMode
                        ? 'bg-[#171F33] border-[#3E4850] text-white placeholder:text-slate-500'
                        : 'bg-slate-50 border-slate-200 text-slate-900 placeholder:text-slate-400'
                    )}
                  />
                </div>

                <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-500/20">
                  <button
                    type="button"
                    onClick={() => setShowSwapModal(false)}
                    className="px-4 py-2 rounded-xl border border-slate-500/30 text-xs font-semibold cursor-pointer"
                  >
                    Hủy bỏ
                  </button>
                  <button
                    type="submit"
                    disabled={isSubmittingSwap || !swapOptions?.mySwappableShifts?.length || !swapOptions?.colleagues?.length}
                    className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-bold cursor-pointer disabled:opacity-50"
                  >
                    {isSubmittingSwap ? 'Đang gửi...' : 'Gửi Yêu Cầu Đổi Ca'}
                  </button>
                </div>

                {/* My recent swap requests inside same showroom */}
                {swapOptions && swapOptions.mySwapRequests.length > 0 && (
                  <div className="pt-3 border-t border-slate-500/20 space-y-2">
                    <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">
                      Yêu cầu đổi ca gần đây tại showroom ({swapOptions.mySwapRequests.length})
                    </div>
                    <div className="space-y-2 max-h-40 overflow-y-auto pr-1">
                      {swapOptions.mySwapRequests.map((req) => (
                        <div
                          key={req.id}
                          className={cn(
                            'p-2.5 rounded-xl border text-[11px] space-y-1',
                            isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-slate-50 border-slate-200'
                          )}
                        >
                          <div className="flex items-center justify-between gap-2">
                            <span className="font-mono font-bold text-indigo-400">
                              {req.id} • {req.requesterName} → {req.targetStaffName}
                            </span>
                            <span
                              className={cn(
                                'px-2 py-0.5 rounded font-mono font-bold text-[10px]',
                                req.status === 'APPROVED'
                                  ? 'bg-emerald-500/15 text-emerald-500'
                                  : req.status === 'REJECTED'
                                  ? 'bg-rose-500/15 text-rose-500'
                                  : 'bg-amber-500/15 text-amber-500'
                              )}
                            >
                              {req.status === 'APPROVED'
                                ? 'ĐÃ DUYỆT'
                                : req.status === 'REJECTED'
                                ? 'TỪ CHỐI'
                                : 'CHỜ DUYỆT'}
                            </span>
                          </div>
                          <div className="text-slate-400">
                            {req.currentDate} ({req.currentShift}) ↔ {req.targetDate} ({req.targetShift})
                          </div>
                          <div className="text-slate-400 italic">Lý do: {req.reason}</div>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
};

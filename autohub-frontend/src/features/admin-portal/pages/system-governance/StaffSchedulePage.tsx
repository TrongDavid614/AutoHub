import React, { useState, useMemo, useEffect, useCallback } from 'react';
import {
  CalendarDays,
  Clock,
  Users,
  Plus,
  Search,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  ArrowRightLeft,
  FileSpreadsheet,
  X,
  Trash2,
  Phone,
  RefreshCw,
  AlertCircle,
  Loader2,
  LogIn,
  LogOut,
  FileText,
} from 'lucide-react';
import { useAdminTheme } from '@/context/AdminThemeContext';
import { cn } from '@/lib/utils';
import { adminStaffScheduleService } from '@/features/admin-portal/services/admin-staff-schedule.service';
import { adminShowroomService } from '@/features/admin-portal/services/admin-showroom.service';
import {
  useScheduleRealtimeSync,
  notifyLocalScheduleSync,
} from '@/hooks/useScheduleRealtimeSync';
import type {
  AdminShiftWorkSummary,
  ShiftStatus,
  ShiftType,
  StaffMember,
  ShiftAssignment,
  SwapRequest,
  StaffScheduleStats,
} from '@/types/staff-schedule.types';

function formatWorkDuration(mins: number | null | undefined): string {
  if (mins == null) return '-';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${h} giờ ${m} phút`;
}

function getAdminStatusBadgeConfig(status: ShiftStatus, lateMinutes = 0) {
  switch (status) {
    case 'DANG_TRUC':
      return {
        label: lateMinutes > 0 ? `Đang trực (Trễ ${lateMinutes}p)` : 'Đang trực',
        modalLabel:
          lateMinutes > 0
            ? `Đang trực tại Showroom (Check-in trễ ${lateMinutes} phút)`
            : 'Đang trực tại Showroom (Đúng giờ)',
        cls: 'text-cyan-600 dark:text-cyan-400',
        dotCls: 'bg-cyan-600 dark:bg-cyan-400',
      };
    case 'HOAN_THANH':
      return {
        label: 'Hoàn thành',
        modalLabel: 'Hoàn thành ca (Đúng giờ)',
        cls: 'text-emerald-600 dark:text-emerald-400',
        dotCls: 'bg-emerald-500',
      };
    case 'HOAN_THANH_TRE':
      return {
        label: `Hoàn thành_trễ (${lateMinutes} phút)`,
        modalLabel: `Hoàn thành_trễ (${lateMinutes} phút so với mốc 08:00)`,
        cls: 'text-amber-600 dark:text-amber-400',
        dotCls: 'bg-amber-500',
      };
    case 'VANG_MAT':
      return {
        label: 'Vắng mặt',
        modalLabel: 'Vắng mặt (Không Check-in trong ca)',
        cls: 'text-rose-600 dark:text-rose-400',
        dotCls: 'bg-rose-500',
      };
    default:
      return {
        label: 'Chưa nhận ca',
        modalLabel: 'Chưa nhận ca (Chờ nhân viên Check-in)',
        cls: 'text-slate-500 dark:text-slate-300',
        dotCls: 'bg-slate-400',
      };
  }
}

// ==================== DATE HELPER FUNCTIONS ====================
function getMonday(d: Date): Date {
  const date = new Date(d);
  const day = date.getDay();
  const diff = date.getDate() - day + (day === 0 ? -6 : 1);
  const monday = new Date(date.setDate(diff));
  monday.setHours(0, 0, 0, 0);
  return monday;
}

function getWeekNumber(d: Date): number {
  const date = new Date(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()));
  const dayNum = date.getUTCDay() || 7;
  date.setUTCDate(date.getUTCDate() + 4 - dayNum);
  const yearStart = new Date(Date.UTC(date.getUTCFullYear(), 0, 1));
  return Math.ceil(((date.getTime() - yearStart.getTime()) / 86400000 + 1) / 7);
}

function formatDDMMYYYY(d: Date): string {
  const day = String(d.getDate()).padStart(2, '0');
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const year = d.getFullYear();
  return `${day}/${month}/${year}`;
}

function formatYYYYMMDD(d: Date): string {
  const day = String(d.getDate()).padStart(2, '0');
  const month = String(d.getMonth() + 1).padStart(2, '0');
  const year = d.getFullYear();
  return `${year}-${month}-${day}`;
}

function getDayAssignability(isoDate: string, nowDate: Date): {
  assignable: boolean;
  isUrgentToday: boolean;
  reason: string;
} {
  const todayIso = formatYYYYMMDD(nowDate);
  if (isoDate < todayIso) {
    return {
      assignable: false,
      isUrgentToday: false,
      reason: 'Không thể thêm nhân viên trực vào ngày trong quá khứ',
    };
  }
  if (isoDate === todayIso) {
    const mins = nowDate.getHours() * 60 + nowDate.getMinutes();
    if (mins >= 17 * 60 + 30) {
      return {
        assignable: false,
        isUrgentToday: false,
        reason: 'Đã qua 17:30 (hết Ca Hành Chính hôm nay), không thể thêm ca hôm nay',
      };
    }
    return {
      assignable: true,
      isUrgentToday: true,
      reason: 'Đang trong Ca Hành Chính hôm nay (trước 17:30) — Cho phép phân công bổ sung gấp',
    };
  }
  return {
    assignable: true,
    isUrgentToday: false,
    reason: '',
  };
}

const DAY_LABELS = [
  'Thứ Hai',
  'Thứ Ba',
  'Thứ Tư',
  'Thứ Năm',
  'Thứ Sáu',
  'Thứ Bảy',
  'Chủ Nhật',
];

const DEFAULT_SHOWROOMS = [
  { id: 'ALL', numericId: 0, name: 'Toàn Hệ Thống Showroom' },
];

export const StaffSchedulePage: React.FC = () => {
  const { isDarkMode } = useAdminTheme();

  // Week Reference State (tracks actual Monday of the active week)
  const [currentMonday, setCurrentMonday] = useState<Date>(() => getMonday(new Date()));
  const [nowDate, setNowDate] = useState<Date>(() => new Date());

  useEffect(() => {
    const timer = setInterval(() => {
      setNowDate(new Date());
    }, 15000);
    return () => clearInterval(timer);
  }, []);

  // Active dates in the week
  const weekDays = useMemo(() => {
    const todayIso = formatYYYYMMDD(nowDate);
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(currentMonday);
      d.setDate(currentMonday.getDate() + i);
      const isoDate = formatYYYYMMDD(d);
      const isToday = isoDate === todayIso;
      const assignCheck = getDayAssignability(isoDate, nowDate);
      return {
        index: i,
        label: DAY_LABELS[i],
        dateStr: formatDDMMYYYY(d),
        isoDate,
        isToday,
        assignable: assignCheck.assignable,
        isUrgentToday: assignCheck.isUrgentToday,
        assignDisabledReason: assignCheck.reason,
      };
    });
  }, [currentMonday, nowDate]);

  const currentWeekNumber = useMemo(() => getWeekNumber(currentMonday), [currentMonday]);

  // Main Data States
  const [shifts, setShifts] = useState<ShiftAssignment[]>([]);
  const [swapRequests, setSwapRequests] = useState<SwapRequest[]>([]);
  const [staffList, setStaffList] = useState<StaffMember[]>([]);
  const [showrooms, setShowrooms] = useState<{ id: string; numericId: number; name: string }[]>(DEFAULT_SHOWROOMS);
  const [stats, setStats] = useState<StaffScheduleStats>({
    totalShiftsThisWeek: 0,
    testDriveShifts: 0,
    warehouseShifts: 0,
    salesShifts: 0,
    supervisorShifts: 0,
    pendingSwapRequests: 0,
    coverageRate: '100% Đạt chỉ tiêu',
    activeStaffCount: 0,
  });

  // Loading & Filter States
  const [loading, setLoading] = useState<boolean>(true);
  const [selectedShowroom, setSelectedShowroom] = useState<string>('ALL');
  const [selectedShiftTypeFilter, setSelectedShiftTypeFilter] = useState<string>('ALL');
  const [selectedRoleFilter, setSelectedRoleFilter] = useState<string>('ALL');
  const [searchKeyword, setSearchKeyword] = useState<string>('');
  const [activeTab, setActiveTab] = useState<'WEEK_MATRIX' | 'SWAP_REQUESTS'>('WEEK_MATRIX');

  // Toast feedback state
  const [toastMessage, setToastMessage] = useState<string | null>(null);
  const [toastType, setToastType] = useState<'SUCCESS' | 'ERROR'>('SUCCESS');

  const showToast = (msg: string, type: 'SUCCESS' | 'ERROR' = 'SUCCESS') => {
    setToastMessage(msg);
    setToastType(type);
    setTimeout(() => setToastMessage(null), 4000);
  };

  // Modals
  const [selectedShiftDetail, setSelectedShiftDetail] = useState<ShiftAssignment | null>(null);
  const [shiftWorkSummary, setShiftWorkSummary] = useState<AdminShiftWorkSummary | null>(null);
  const [loadingWorkSummary, setLoadingWorkSummary] = useState<boolean>(false);
  const [showAssignModal, setShowAssignModal] = useState<boolean>(false);
  const [modalTargetDay, setModalTargetDay] = useState<number>(0);
  const [selectedStaffForAssign, setSelectedStaffForAssign] = useState<string>('');
  const [selectedShowroomForAssign, setSelectedShowroomForAssign] = useState<number>(1);
  const [taskNoteForAssign, setTaskNoteForAssign] = useState<string>('');

  useEffect(() => {
    const scheduleNumericId = selectedShiftDetail?.numericId;
    if (!scheduleNumericId) {
      setShiftWorkSummary(null);
      return;
    }
    let active = true;
    setLoadingWorkSummary(true);
    adminStaffScheduleService
      .getShiftWorkSummary(scheduleNumericId)
      .then((res) => {
        if (active) setShiftWorkSummary(res);
      })
      .catch(() => {
        if (active) setShiftWorkSummary(null);
      })
      .finally(() => {
        if (active) setLoadingWorkSummary(false);
      });
    return () => {
      active = false;
    };
  }, [selectedShiftDetail?.numericId]);

  // Lọc nhân viên theo chi nhánh showroom đang chọn trong modal phân ca
  const filteredStaffForAssign = useMemo(() => {
    const targetSrId = `SR-${selectedShowroomForAssign}`;
    return staffList.filter((s) => s.showroomId === targetSrId);
  }, [staffList, selectedShowroomForAssign]);

  useEffect(() => {
    const isCurrentValid = filteredStaffForAssign.some((s) => s.id === selectedStaffForAssign);
    if (!isCurrentValid) {
      setSelectedStaffForAssign(filteredStaffForAssign[0]?.id || '');
    }
  }, [filteredStaffForAssign, selectedStaffForAssign]);

  // Load Showrooms & Staff Roster from real DB (re-callable on reconnect/modal open)
  const loadMeta = useCallback(async () => {
    try {
      const [srList, stList] = await Promise.allSettled([
        adminShowroomService.getShowrooms({ size: 100 }),
        adminStaffScheduleService.getStaffOptions(),
      ]);

      if (srList.status === 'fulfilled') {
        const showroomItems = srList.value.items || srList.value.content || [];
        if (showroomItems.length > 0) {
          const mapped = [
            { id: 'ALL', numericId: 0, name: 'Toàn Hệ Thống Showroom' },
            ...showroomItems.map((s) => ({
              id: `SR-${s.id}`,
              numericId: s.id,
              name: s.name,
            })),
          ];
          setShowrooms(mapped);
          setSelectedShowroomForAssign((prev) =>
            showroomItems.some((s) => s.id === prev) ? prev : showroomItems[0].id
          );
        }
      }

      if (stList.status === 'fulfilled') {
        setStaffList(stList.value);
      }
    } catch (err) {
      console.warn('Could not load showroom and staff metadata:', err);
    }
  }, []);

  useEffect(() => {
    loadMeta();
  }, [loadMeta]);

  // Fetch Schedules, Stats & Swap Requests for Current Week
  const loadWeekData = useCallback(async (silent = false) => {
    if (!silent) {
      setLoading(true);
    }
    const startDateStr = formatYYYYMMDD(currentMonday);
    const endDateStr = formatYYYYMMDD(new Date(currentMonday.getTime() + 6 * 86400000));

    const selectedShowroomObj = showrooms.find((s) => s.id === selectedShowroom);
    const showroomIdParam = selectedShowroomObj && selectedShowroomObj.numericId > 0 ? selectedShowroomObj.numericId : null;

    try {
      const [schedRes, statsRes, swapsRes] = await Promise.allSettled([
        adminStaffScheduleService.getSchedules({
          showroomId: showroomIdParam,
          startDate: startDateStr,
          endDate: endDateStr,
          shiftType: selectedShiftTypeFilter !== 'ALL' ? selectedShiftTypeFilter : undefined,
          role: selectedRoleFilter !== 'ALL' ? selectedRoleFilter : undefined,
          keyword: searchKeyword.trim() || undefined,
        }),
        adminStaffScheduleService.getStats({
          showroomId: showroomIdParam,
          startDate: startDateStr,
          endDate: endDateStr,
        }),
        adminStaffScheduleService.getSwapRequests(showroomIdParam),
      ]);

      if (schedRes.status === 'fulfilled') {
        setShifts(schedRes.value);
        setSelectedShiftDetail((prev) => {
          if (!prev) return null;
          const updated = schedRes.value.find((item) => item.id === prev.id);
          return updated || prev;
        });
      }
      if (statsRes.status === 'fulfilled') {
        setStats(statsRes.value);
      }
      if (swapsRes.status === 'fulfilled') {
        setSwapRequests(swapsRes.value);
      }
    } catch (err) {
      console.error('Error fetching weekly staff schedule:', err);
      if (!silent) {
        showToast('Không thể kết nối đến máy chủ. Đang hiển thị bản nháp tạm.', 'ERROR');
      }
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [currentMonday, selectedShowroom, selectedShiftTypeFilter, selectedRoleFilter, searchKeyword, showrooms]);

  useEffect(() => {
    loadWeekData();
  }, [loadWeekData]);

  // Đồng bộ real-time khi Staff Check-in / Check-out hoặc Admin khác cập nhật lịch
  const activeDetailId = selectedShiftDetail?.numericId;
  useScheduleRealtimeSync(
    useCallback(() => {
      loadWeekData(true);
      if (staffList.length === 0 || showrooms.length <= 1) {
        loadMeta();
      }
      if (activeDetailId) {
        adminStaffScheduleService
          .getShiftWorkSummary(activeDetailId)
          .then((res) => setShiftWorkSummary(res))
          .catch(() => {});
      }
    }, [loadWeekData, loadMeta, staffList.length, showrooms.length, activeDetailId])
  );

  // Filtered shifts in UI
  const filteredShifts = useMemo(() => {
    return shifts.filter((item) => {
      if (selectedShowroom !== 'ALL' && item.showroomId !== selectedShowroom) {
        return false;
      }
      if (selectedShiftTypeFilter !== 'ALL' && item.shiftType !== selectedShiftTypeFilter) {
        return false;
      }
      if (selectedRoleFilter !== 'ALL' && item.role !== selectedRoleFilter) {
        return false;
      }
      if (searchKeyword.trim()) {
        const query = searchKeyword.toLowerCase();
        const matchName = item.staffName.toLowerCase().includes(query);
        const matchCode = item.staffCode.toLowerCase().includes(query);
        const matchTask = item.specificTask.toLowerCase().includes(query);
        if (!matchName && !matchCode && !matchTask) return false;
      }
      return true;
    });
  }, [shifts, selectedShowroom, selectedShiftTypeFilter, selectedRoleFilter, searchKeyword]);

  const filteredSwapRequests = useMemo(() => {
    return swapRequests.filter((req) => {
      if (selectedShowroom !== 'ALL') {
        const expectedSrId = Number(selectedShowroom.replace(/\D/g, ''));
        if (expectedSrId > 0 && req.showroomId && req.showroomId !== expectedSrId) {
          return false;
        }
      }
      if (searchKeyword.trim()) {
        const q = searchKeyword.trim().toLowerCase();
        const match =
          req.id.toLowerCase().includes(q) ||
          req.requesterName.toLowerCase().includes(q) ||
          req.requesterCode.toLowerCase().includes(q) ||
          req.targetStaffName.toLowerCase().includes(q) ||
          req.targetStaffCode.toLowerCase().includes(q) ||
          req.reason.toLowerCase().includes(q);
        if (!match) return false;
      }
      return true;
    });
  }, [swapRequests, selectedShowroom, searchKeyword]);

  // Shifts of staff in week for detail view
  const staffWeekShifts = useMemo(() => {
    if (!selectedShiftDetail) return [];
    return shifts.filter(
      (s) =>
        s.staffId === selectedShiftDetail.staffId ||
        (s.staffNumericId && s.staffNumericId === selectedShiftDetail.staffNumericId)
    );
  }, [shifts, selectedShiftDetail]);

  const staffInfo = useMemo(() => {
    if (!selectedShiftDetail) return null;
    return (
      staffList.find(
        (s) =>
          s.id === selectedShiftDetail.staffId ||
          (s.numericId && s.numericId === selectedShiftDetail.staffNumericId)
      ) || null
    );
  }, [selectedShiftDetail, staffList]);

  // Navigate Weeks
  const handlePrevWeek = () => {
    setCurrentMonday((prev) => new Date(prev.getTime() - 7 * 86400000));
  };

  const handleNextWeek = () => {
    setCurrentMonday((prev) => new Date(prev.getTime() + 7 * 86400000));
  };

  const handleResetToCurrentWeek = () => {
    setCurrentMonday(getMonday(new Date()));
  };

  // Open Quick Add Modal
  const handleOpenAssignModal = (dayIndex: number, _defaultShift: ShiftType = 'FULL_DAY') => {
    const dayObj = weekDays[dayIndex];
    if (!dayObj || !dayObj.assignable) {
      showToast(
        dayObj?.assignDisabledReason || 'Không thể phân công ca vào ngày đã qua hoặc sau 17:30 hôm nay.',
        'ERROR'
      );
      return;
    }
    setModalTargetDay(dayIndex);
    setTaskNoteForAssign('');
    const currentSrObj = showrooms.find((s) => s.id === selectedShowroom);
    if (currentSrObj && currentSrObj.numericId > 0) {
      setSelectedShowroomForAssign(currentSrObj.numericId);
    }
    loadMeta();
    setShowAssignModal(true);
  };

  // Submit Shift Assignment
  const handleSaveAssignment = async (e: React.FormEvent) => {
    e.preventDefault();
    const targetDayInfo = weekDays[modalTargetDay];
    if (!targetDayInfo || !targetDayInfo.assignable) {
      showToast(
        targetDayInfo?.assignDisabledReason || 'Không thể phân công ca vào ngày không hợp lệ.',
        'ERROR'
      );
      return;
    }

    const staff = filteredStaffForAssign.find((s) => s.id === selectedStaffForAssign);
    if (!staff) {
      showToast('Vui lòng chọn nhân viên thuộc chi nhánh này!', 'ERROR');
      return;
    }

    try {
      const created = await adminStaffScheduleService.createSchedule({
        staffId: staff.numericId,
        showroomId: selectedShowroomForAssign,
        ngayTruc: targetDayInfo.isoDate,
        caTruc: 'CA_HANH_CHINH',
        ghiChu: taskNoteForAssign.trim() || undefined,
      });

      setShifts((prev) => [...prev, created]);
      setShowAssignModal(false);
      notifyLocalScheduleSync();
      showToast(
        `Đã phân công thành công ${staff.name} (${staff.id}) vào ${targetDayInfo.label} (${targetDayInfo.dateStr})!`
      );
      loadWeekData(true);
    } catch (err: unknown) {
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Không thể lưu ca trực. Vui lòng kiểm tra trùng ca.';
      showToast(errorMsg, 'ERROR');
    }
  };

  // Delete shift
  const handleDeleteShift = async (shiftId: string, staffName: string) => {
    if (!window.confirm(`Xác nhận xóa ca làm việc của ${staffName}?`)) return;

    const numericId = parseInt(shiftId.replace(/\D/g, ''), 10);
    try {
      if (numericId > 0) {
        await adminStaffScheduleService.deleteSchedule(numericId);
      }
      setShifts((prev) => prev.filter((s) => s.id !== shiftId));
      notifyLocalScheduleSync();
      showToast(`Đã xóa ca trực của ${staffName}.`);
      loadWeekData(true);
    } catch (err) {
      console.error('Error deleting shift:', err);
      showToast('Lỗi khi xóa ca trực trên hệ thống.', 'ERROR');
    }
  };

  // Handle Swap Request Approval
  const handleApproveSwap = async (id: string, req: SwapRequest) => {
    try {
      const updated = await adminStaffScheduleService.approveSwapRequest(id);
      setSwapRequests((prev) =>
        prev.map((r) => (r.id === id ? updated : r))
      );
      notifyLocalScheduleSync();
      showToast(`Đã phê duyệt đổi ca giữa ${req.requesterName} và ${req.targetStaffName}!`);
      loadWeekData(true);
    } catch (err: unknown) {
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Phê duyệt đổi ca thất bại.';
      showToast(errorMsg, 'ERROR');
    }
  };

  const handleRejectSwap = async (id: string, req: SwapRequest) => {
    try {
      const updated = await adminStaffScheduleService.rejectSwapRequest(id);
      setSwapRequests((prev) =>
        prev.map((r) => (r.id === id ? updated : r))
      );
      notifyLocalScheduleSync();
      showToast(`Đã từ chối yêu cầu đổi ca của ${req.requesterName}.`);
      loadWeekData(true);
    } catch (err: unknown) {
      const errorMsg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        'Từ chối đổi ca thất bại.';
      showToast(errorMsg, 'ERROR');
    }
  };

  // Export CSV/Excel
  const handleExportCsv = async () => {
    try {
      showToast('Đang tạo và tải về bảng lịch trực tuần (.csv UTF-8 cho Excel)...');
      const selectedShowroomObj = showrooms.find((s) => s.id === selectedShowroom);
      const showroomIdParam = selectedShowroomObj && selectedShowroomObj.numericId > 0 ? selectedShowroomObj.numericId : null;

      const blob = await adminStaffScheduleService.exportCsv({
        showroomId: showroomIdParam,
        startDate: formatYYYYMMDD(currentMonday),
        endDate: formatYYYYMMDD(new Date(currentMonday.getTime() + 6 * 86400000)),
      });

      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `lich_truc_showroom_tuan_${currentWeekNumber}_${formatYYYYMMDD(currentMonday)}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.URL.revokeObjectURL(url);
    } catch (err) {
      console.warn('Fallback frontend CSV export:', err);
      // Fallback frontend CSV generation
      let csvContent = '\uFEFFMã Ca,Chi Nhánh Showroom,Thứ,Ngày Trực,Ca Làm Việc,Khung Giờ,Mã NV,Họ Và Tên,Vị Trí Phụ Trách,Nhiệm Vụ Phân Công,Trạng Thái\n';
      filteredShifts.forEach((s) => {
        csvContent += `"${s.id}","${s.showroomName}","${DAY_LABELS[s.dayOfWeek]}","${s.dateString}","${s.shiftType}","${s.shiftHours}","${s.staffCode}","${s.staffName}","${s.roleLabel}","${s.specificTask.replace(/"/g, '""')}","${s.status}"\n`;
      });
      const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
      const url = window.URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `lich_truc_showroom_tuan_${currentWeekNumber}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
    }
  };

  return (
    <div
      className={cn(
        'space-y-6 antialiased transition-colors duration-300',
        isDarkMode ? 'text-[#DAE2FD]' : 'text-slate-800'
      )}
    >
      {/* Toast Feedback */}
      {toastMessage && (
        <div
          className={cn(
            'fixed top-20 right-8 z-50 flex items-center gap-3 px-4 py-3 text-white text-sm font-medium rounded-xl shadow-2xl border',
            toastType === 'SUCCESS'
              ? 'bg-emerald-600 border-emerald-500'
              : 'bg-rose-600 border-rose-500'
          )}
        >
          {toastType === 'SUCCESS' ? (
            <CheckCircle2 className="w-5 h-5 flex-shrink-0" />
          ) : (
            <AlertCircle className="w-5 h-5 flex-shrink-0" />
          )}
          <span>{toastMessage}</span>
        </div>
      )}

      {/* Top Header Card */}
      <div
        className={cn(
          'flex flex-col lg:flex-row lg:items-center justify-between gap-4 p-6 rounded-2xl border transition-colors shadow-sm',
          isDarkMode
            ? 'bg-gradient-to-r from-[#0B1326] via-[#111A2E] to-[#0E1726] border-[#3E4850]/50'
            : 'bg-gradient-to-r from-white via-sky-50/40 to-slate-50 border-slate-200'
        )}
      >
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <span className="px-2 py-0.5 rounded-md bg-emerald-500/15 text-emerald-500 text-[10px] font-mono font-bold flex items-center gap-1">
              <CheckCircle2 className="w-3 h-3" />
              {stats.coverageRate || '100% ĐỘ PHỦ CA'}
            </span>
            <span className="px-2 py-0.5 rounded-md bg-blue-500/15 text-blue-400 text-[10px] font-mono font-bold">
              {stats.activeStaffCount || staffList.length} NHÂN SỰ VẬN HÀNH
            </span>
          </div>
          <h1 className={cn('text-xl md:text-2xl font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
            Phân Công Lịch Trực & Ca Làm Việc Nhân Viên
          </h1>
          <p className={cn('text-sm mt-0.5 max-w-2xl', isDarkMode ? 'text-[#88929B]' : 'text-slate-500')}>
            Quản lý phân công Ca Hành Chính (08:00 - 17:30) tại showroom và theo dõi trạng thái Check-in / Check-out real-time.
          </p>
        </div>

        {/* Action Buttons */}
        <div className="flex flex-wrap items-center gap-2.5">
          <div
            className={cn(
              'h-[38px] flex items-center gap-1.5 px-3 rounded-lg text-[11px] font-mono font-bold border',
              isDarkMode
                ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                : 'bg-emerald-50 text-emerald-700 border-emerald-200'
            )}
            title="Tự động đồng bộ trạng thái Check-in / Check-out real-time từ Staff"
          >
            <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse" />
            <span>Đồng Bộ Real-time</span>
          </div>

          <button
            type="button"
            onClick={() => loadWeekData()}
            disabled={loading}
            className={cn(
              'h-[38px] flex items-center gap-1.5 px-3 rounded-lg text-xs font-semibold border transition-all cursor-pointer',
              isDarkMode
                ? 'bg-[#0B1326] text-slate-300 border-[#3E4850] hover:text-white'
                : 'bg-white text-slate-700 border-slate-300 hover:bg-slate-50'
            )}
            title="Tải lại dữ liệu tuần"
          >
            <RefreshCw className={cn('w-3.5 h-3.5', loading && 'animate-spin')} />
            <span className="hidden sm:inline">Làm Mới</span>
          </button>

          <button
            type="button"
            onClick={handleExportCsv}
            className={cn(
              'h-[38px] flex items-center gap-2 px-3.5 rounded-lg text-xs font-medium border transition-all cursor-pointer',
              isDarkMode
                ? 'bg-[#0B1326] text-[#DAE2FD] hover:text-white border-[#3E4850]/70'
                : 'bg-white text-slate-700 hover:text-slate-900 border-slate-300'
            )}
            title="Xuất bảng phân công ra định dạng Excel / CSV"
          >
            <FileSpreadsheet className="w-4 h-4 text-emerald-500" />
            <span className="hidden sm:inline">Xuất Excel (.csv)</span>
          </button>
        </div>
      </div>

      {/* KPI Cards Matrix */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        {/* Metric 1 */}
        <div
          className={cn(
            'p-4 rounded-xl border flex flex-col justify-between transition-colors shadow-xs',
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
          )}
        >
          <div className="flex items-center justify-between text-slate-400">
            <span className="text-xs font-medium">Tổng Ca Trực Tuần Này</span>
            <CalendarDays className="w-4 h-4 text-blue-500" />
          </div>
          <div className="mt-2 flex items-baseline gap-2">
            <span className={cn('text-2xl font-black font-mono', isDarkMode ? 'text-white' : 'text-slate-900')}>
              {stats.totalShiftsThisWeek || filteredShifts.length}
            </span>
            <span className="text-[11px] font-mono text-emerald-500 font-bold">{stats.coverageRate}</span>
          </div>
        </div>

        {/* Metric 2 */}
        <div
          className={cn(
            'p-4 rounded-xl border flex flex-col justify-between transition-colors shadow-xs cursor-pointer hover:border-amber-500/50',
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
          )}
          onClick={() => setActiveTab('SWAP_REQUESTS')}
        >
          <div className="flex items-center justify-between text-slate-400">
            <span className="text-xs font-medium">Đổi Ca Chờ Duyệt</span>
            <ArrowRightLeft className="w-4 h-4 text-rose-500" />
          </div>
          <div className="mt-2 flex items-baseline gap-2">
            <span className="text-2xl font-black font-mono text-rose-500">
              {filteredSwapRequests.filter((r) => r.status === 'PENDING').length}
            </span>
            <span className="text-[11px] font-mono text-rose-400 underline font-medium">Xem duyệt ngay</span>
          </div>
        </div>
      </div>

      {/* Tabs & Filter Bar */}
      <div
        className={cn(
          'p-4 rounded-xl border space-y-3 transition-colors',
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
        )}
      >
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3 pb-3 border-b border-surface-highlight/40">
          {/* Main Tab Switches */}
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => setActiveTab('WEEK_MATRIX')}
              className={cn(
                'px-4 py-2 rounded-lg text-xs font-bold transition-all cursor-pointer flex items-center gap-2',
                activeTab === 'WEEK_MATRIX'
                  ? 'bg-blue-600 text-white shadow-sm'
                  : isDarkMode
                  ? 'bg-[#131B2E] text-slate-400 hover:text-white'
                  : 'bg-slate-100 text-slate-600 hover:text-slate-900'
              )}
            >
              <CalendarDays className="w-3.5 h-3.5" />
              <span>Ma Trận Lịch Trực Tuần</span>
            </button>

            <button
              type="button"
              onClick={() => setActiveTab('SWAP_REQUESTS')}
              className={cn(
                'px-4 py-2 rounded-lg text-xs font-bold transition-all cursor-pointer flex items-center gap-2 relative',
                activeTab === 'SWAP_REQUESTS'
                  ? 'bg-blue-600 text-white shadow-sm'
                  : isDarkMode
                  ? 'bg-[#131B2E] text-slate-400 hover:text-white'
                  : 'bg-slate-100 text-slate-600 hover:text-slate-900'
              )}
            >
              <ArrowRightLeft className="w-3.5 h-3.5" />
              <span>Yêu Cầu Đổi Ca</span>
              {filteredSwapRequests.filter((r) => r.status === 'PENDING').length > 0 && (
                <span className="w-2 h-2 rounded-full bg-rose-500 absolute -top-0.5 -right-0.5" />
              )}
            </button>
          </div>

          {/* Dynamic Week Navigator */}
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={handlePrevWeek}
              className={cn(
                'p-1.5 rounded-md border text-xs cursor-pointer transition-colors',
                isDarkMode ? 'border-[#3E4850] hover:bg-[#171F33]' : 'border-slate-300 hover:bg-slate-100'
              )}
              title="Tuần trước"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>

            <div
              className={cn(
                'px-3 py-1.5 rounded-md border text-xs font-mono font-bold flex items-center gap-2',
                isDarkMode ? 'bg-[#131B2E] border-[#3E4850]' : 'bg-slate-100 border-slate-300 text-slate-800'
              )}
            >
              <Clock className="w-3.5 h-3.5 text-blue-500" />
              <span>
                Tuần {currentWeekNumber} ({weekDays[0]?.dateStr} - {weekDays[6]?.dateStr})
              </span>
            </div>

            <button
              type="button"
              onClick={handleNextWeek}
              className={cn(
                'p-1.5 rounded-md border text-xs cursor-pointer transition-colors',
                isDarkMode ? 'border-[#3E4850] hover:bg-[#171F33]' : 'border-slate-300 hover:bg-slate-100'
              )}
              title="Tuần tới"
            >
              <ChevronRight className="w-4 h-4" />
            </button>

            <button
              type="button"
              onClick={handleResetToCurrentWeek}
              className={cn(
                'px-2.5 py-1.5 rounded-md text-[11px] font-semibold border cursor-pointer transition-colors',
                isDarkMode
                  ? 'border-[#3E4850] text-[#89CEFF] hover:bg-[#171F33]'
                  : 'border-slate-300 text-blue-600 hover:bg-slate-50'
              )}
            >
              Hôm nay
            </button>
          </div>
        </div>

        {/* Filters Controls */}
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3 pt-1">
          {/* Showroom filter */}
          <div>
            <label className="block text-[11px] font-mono text-slate-400 mb-1">Chi Nhánh Showroom:</label>
            <select
              value={selectedShowroom}
              onChange={(e) => setSelectedShowroom(e.target.value)}
              className={cn(
                'w-full px-3 py-2 text-xs border rounded-lg focus:outline-none transition-colors cursor-pointer',
                isDarkMode
                  ? 'bg-[#131B2E] border-[#3E4850] text-white focus:border-[#89CEFF]'
                  : 'bg-slate-50 border-slate-300 text-slate-900 focus:border-blue-500'
              )}
            >
              {showrooms.map((sr) => (
                <option key={sr.id} value={sr.id}>
                  {sr.name}
                </option>
              ))}
            </select>
          </div>

          {/* Shift Type filter */}
          <div>
            <label className="block text-[11px] font-mono text-slate-400 mb-1">Ca Làm Việc:</label>
            <select
              value={selectedShiftTypeFilter}
              onChange={(e) => setSelectedShiftTypeFilter(e.target.value)}
              className={cn(
                'w-full px-3 py-2 text-xs border rounded-lg focus:outline-none transition-colors cursor-pointer',
                isDarkMode
                  ? 'bg-[#131B2E] border-[#3E4850] text-white focus:border-[#89CEFF]'
                  : 'bg-slate-50 border-slate-300 text-slate-900 focus:border-blue-500'
              )}
            >
              <option value="ALL">Tất Cả Các Ca</option>
              <option value="FULL_DAY">Ca Hành Chính (08:00 - 17:30)</option>
            </select>
          </div>

          {/* Role filter */}
          <div>
            <label className="block text-[11px] font-mono text-slate-400 mb-1">Vị Trí Phụ Trách:</label>
            <select
              value={selectedRoleFilter}
              onChange={(e) => setSelectedRoleFilter(e.target.value)}
              className={cn(
                'w-full px-3 py-2 text-xs border rounded-lg focus:outline-none transition-colors cursor-pointer',
                isDarkMode
                  ? 'bg-[#131B2E] border-[#3E4850] text-white focus:border-[#89CEFF]'
                  : 'bg-slate-50 border-slate-300 text-slate-900 focus:border-blue-500'
              )}
            >
              <option value="ALL">Tất Cả Vị Trí</option>
              <option value="SALES">Tư Vấn Bán Hàng</option>
            </select>
          </div>

          {/* Search box */}
          <div>
            <label className="block text-[11px] font-mono text-slate-400 mb-1">Tìm Nhân Viên / Nhiệm Vụ:</label>
            <div className="relative">
              <Search
                className={cn('w-4 h-4 absolute left-3 top-2.5', isDarkMode ? 'text-slate-400' : 'text-slate-500')}
              />
              <input
                type="text"
                value={searchKeyword}
                onChange={(e) => setSearchKeyword(e.target.value)}
                placeholder="Tên nhân viên, STF-001..."
                className={cn(
                  'w-full pl-9 pr-3 py-2 text-xs border rounded-lg focus:outline-none transition-colors',
                  isDarkMode
                    ? 'bg-[#131B2E] border-[#3E4850] text-white placeholder-slate-500 focus:border-[#89CEFF]'
                    : 'bg-slate-50 border-slate-300 text-slate-900 placeholder-slate-400 focus:border-blue-500'
                )}
              />
            </div>
          </div>
        </div>
      </div>

      {/* Main Content Area */}
      {activeTab === 'WEEK_MATRIX' ? (
        /* 1. WEEKLY MATRIX BOARD */
        <div className="overflow-x-auto pb-4 -mx-2 px-2">
          <div className="min-w-[1200px] grid grid-cols-7 gap-3">
            {weekDays.map((day) => {
              const dayShifts = filteredShifts.filter(
                (s) => s.dayOfWeek === day.index || (s.isoDate && s.isoDate === day.isoDate)
              );

              return (
                <div
                  key={day.index}
                  className={cn(
                    'rounded-xl border flex flex-col transition-all duration-200',
                    isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-2xs',
                    day.isToday &&
                      (isDarkMode
                        ? 'ring-2 ring-[#89CEFF]/60 border-[#89CEFF]'
                        : 'ring-2 ring-blue-500/40 border-blue-400')
                  )}
                >
                  {/* Day Column Header */}
                  <div
                    className={cn(
                      'p-3 border-b flex items-center justify-between',
                      isDarkMode ? 'border-[#3E4850]/40 bg-[#131B2E]/60' : 'border-slate-100 bg-slate-50/80',
                      day.isToday &&
                        (isDarkMode ? 'bg-blue-950/40 text-[#89CEFF]' : 'bg-blue-50/80 text-blue-700')
                    )}
                  >
                    <div>
                      <div className="flex items-center gap-1.5">
                        <span className="font-bold text-xs">{day.label}</span>
                        {day.isToday && (
                          <span className="px-1.5 py-0.2 text-[9px] font-mono uppercase bg-blue-500 text-white rounded font-black">
                            Hôm nay
                          </span>
                        )}
                      </div>
                      <div className="text-[10px] font-mono text-slate-400 mt-0.5">{day.dateStr}</div>
                    </div>

                    <button
                      type="button"
                      onClick={() => handleOpenAssignModal(day.index, 'FULL_DAY')}
                      disabled={!day.assignable}
                      className={cn(
                        'w-6 h-6 rounded-md flex items-center justify-center text-xs transition-colors',
                        !day.assignable
                          ? 'opacity-30 cursor-not-allowed bg-slate-500/20 text-slate-400'
                          : isDarkMode
                          ? 'cursor-pointer bg-[#171F33] text-[#89CEFF] hover:bg-[#89CEFF] hover:text-black'
                          : 'cursor-pointer bg-white border border-slate-200 text-blue-600 hover:bg-blue-600 hover:text-white'
                      )}
                      title={day.assignable ? `Thêm ca trực cho ${day.label}` : day.assignDisabledReason}
                    >
                      <Plus className="w-3.5 h-3.5" />
                    </button>
                  </div>

                  {/* Shifts List for Day */}
                  <div className="p-2.5 space-y-2.5 flex-1 min-h-[360px] flex flex-col justify-start">
                    {dayShifts.length === 0 ? (
                      <div className="h-32 flex flex-col items-center justify-center text-center text-slate-400 text-xs font-mono border border-dashed rounded-lg border-surface-highlight/40 px-2">
                        <span>Chưa xếp ca</span>
                        {day.assignable ? (
                          <button
                            type="button"
                            onClick={() => handleOpenAssignModal(day.index, 'FULL_DAY')}
                            className="mt-1 text-[11px] text-blue-500 hover:underline flex items-center gap-1 cursor-pointer"
                          >
                            <Plus className="w-3 h-3" />
                            <span>Gán nhân viên</span>
                          </button>
                        ) : (
                          <span className="mt-1 text-[10px] text-slate-500 leading-tight">
                            {day.isToday ? 'Đã hết giờ phân ca (>17:30)' : 'Ngày đã qua'}
                          </span>
                        )}
                      </div>
                    ) : (
                      dayShifts.map((shift) => {
                        const shiftBadgeColor = isDarkMode
                          ? 'bg-purple-500/15 text-purple-400 border-purple-500/30'
                          : 'bg-purple-50 text-purple-700 border-purple-200';
                        const statusCfg = getAdminStatusBadgeConfig(shift.status, shift.lateMinutes || 0);
                        const roleIcon = <Users className="w-3 h-3 text-blue-400" />;

                        return (
                          <div
                            key={shift.id}
                            onClick={() => setSelectedShiftDetail(shift)}
                            className={cn(
                              'p-2.5 rounded-lg border text-xs space-y-2 transition-all hover:shadow-md relative group cursor-pointer',
                              isDarkMode
                                ? 'bg-[#131B2E] border-[#3E4850]/50 hover:border-[#89CEFF]/60'
                                : 'bg-slate-50 border-slate-200 hover:border-blue-400'
                            )}
                          >
                            {/* Shift Header & Delete Quick Action */}
                            <div className="flex items-center justify-between gap-1">
                              <span
                                className={cn(
                                  'px-1.5 py-0.5 rounded text-[10px] font-mono font-bold border',
                                  shiftBadgeColor
                                )}
                              >
                                HÀNH CHÍNH (08:00-17:30)
                              </span>

                              <div className="flex items-center gap-1 opacity-0 group-hover:opacity-100 transition-opacity">
                                <button
                                  type="button"
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    handleDeleteShift(shift.id, shift.staffName);
                                  }}
                                  className="text-slate-400 hover:text-rose-500 transition-colors p-0.5"
                                  title="Xóa ca này"
                                >
                                  <Trash2 className="w-3 h-3" />
                                </button>
                              </div>
                            </div>

                            {/* Staff Info */}
                            <div className="flex items-start gap-2">
                              <div className="w-6 h-6 rounded-full bg-blue-600 text-white flex items-center justify-center text-[10px] font-bold flex-shrink-0 mt-0.5">
                                {shift.staffName.split(' ').slice(-1)[0][0]}
                              </div>
                              <div className="min-w-0 flex-1">
                                <div
                                  className={cn(
                                    'font-bold truncate text-[11px]',
                                    isDarkMode ? 'text-white' : 'text-slate-900'
                                  )}
                                >
                                  {shift.staffName}
                                </div>
                                <div className="text-[10px] font-mono text-slate-400">
                                  <span>{shift.staffCode}</span>
                                </div>
                              </div>
                            </div>

                            {/* Specific Task */}
                            <div
                              className={cn(
                                'p-1.5 rounded text-[10px] leading-tight flex items-start gap-1.5 border',
                                isDarkMode
                                  ? 'bg-[#0B1326]/70 border-[#3E4850]/40 text-slate-300'
                                  : 'bg-white border-slate-200 text-slate-700'
                              )}
                            >
                              <div className="mt-0.5 flex-shrink-0">{roleIcon}</div>
                              <p className="line-clamp-2">{shift.specificTask}</p>
                            </div>

                            {/* Shift Status */}
                            <div className="flex items-center justify-between gap-1 text-[10px] font-mono pt-1 border-t border-surface-highlight/30">
                              <span className="text-slate-400 truncate">{shift.roleLabel}</span>
                              <span className={cn('font-bold flex items-center gap-1 flex-shrink-0', statusCfg.cls)}>
                                <span className={cn('w-1.5 h-1.5 rounded-full', statusCfg.dotCls)} />
                                {statusCfg.label}
                              </span>
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      ) : (
        /* 2. SWAP REQUESTS & LEAVE APPROVAL TAB */
        <div
          className={cn(
            'p-6 rounded-xl border space-y-4 transition-colors',
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-sm'
          )}
        >
          <div className="flex items-center justify-between pb-3 border-b border-surface-highlight/40">
            <div>
              <h2 className={cn('text-base font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
                Danh Sách Yêu Cầu Đổi Ca Của Nhân Viên Showroom
              </h2>
              <p className={cn('text-sm mt-0.5', isDarkMode ? 'text-slate-400' : 'text-slate-500')}>
                Cán bộ quản trị xem xét lý do và phê duyệt đổi Ca Hành Chính (08:00 - 17:30) theo từng chi nhánh showroom, bảo đảm không gián đoạn vận hành.
              </p>
            </div>
            <span className="px-2.5 py-1 rounded-full text-xs font-mono font-bold bg-amber-500/15 text-amber-500 border border-amber-500/30">
              {filteredSwapRequests.filter((r) => r.status === 'PENDING').length} ĐANG CHỜ DUYỆT
            </span>
          </div>

          <div className="space-y-3">
            {filteredSwapRequests.length === 0 ? (
              <div className="p-8 text-center text-slate-400 text-xs font-mono">
                {selectedShowroom === 'ALL'
                  ? 'Hiện tại không có yêu cầu đổi ca nào.'
                  : 'Chi nhánh showroom đang chọn chưa có yêu cầu đổi ca nào.'}
              </div>
            ) : (
              filteredSwapRequests.map((req) => (
                <div
                  key={req.id}
                  className={cn(
                    'p-4 rounded-xl border flex flex-col md:flex-row md:items-center justify-between gap-4 transition-all',
                    isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/60' : 'bg-slate-50 border-slate-200 shadow-2xs'
                  )}
                >
                  <div className="space-y-2 flex-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold bg-blue-500/20 text-blue-400 border border-blue-500/30">
                        {req.id}
                      </span>
                      {req.showroomName && (
                        <span className="px-2 py-0.5 rounded text-[10px] font-semibold bg-indigo-500/15 text-indigo-400 border border-indigo-500/30">
                          {req.showroomName}
                        </span>
                      )}
                      <strong className={cn('text-sm', isDarkMode ? 'text-white' : 'text-slate-900')}>
                        {req.requesterName} ({req.requesterCode})
                      </strong>
                      <ArrowRightLeft className="w-3.5 h-3.5 text-slate-400" />
                      <strong className={cn('text-sm', isDarkMode ? 'text-white' : 'text-slate-900')}>
                        {req.targetStaffName} ({req.targetStaffCode})
                      </strong>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs font-mono text-slate-400">
                      <div className="flex items-center gap-1.5">
                        <Clock className="w-3.5 h-3.5 text-blue-400" />
                        <span>
                          Ca hiện tại: <strong>{req.currentDate} ({req.currentShift})</strong>
                        </span>
                      </div>
                      <div className="flex items-center gap-1.5">
                        <Clock className="w-3.5 h-3.5 text-emerald-400" />
                        <span>
                          Đổi sang: <strong>{req.targetDate} ({req.targetShift})</strong>
                        </span>
                      </div>
                    </div>

                    <div
                      className={cn(
                        'p-2 rounded text-xs border leading-relaxed',
                        isDarkMode
                          ? 'bg-[#0B1326] border-[#3E4850]/40 text-slate-300'
                          : 'bg-white border-slate-200 text-slate-700'
                      )}
                    >
                      <strong>Lý do xin đổi:</strong> {req.reason}
                    </div>
                  </div>

                  {/* Approval actions */}
                  <div className="flex items-center gap-2 flex-shrink-0">
                    {req.status === 'PENDING' ? (
                      <>
                        <button
                          type="button"
                          onClick={() => handleRejectSwap(req.id, req)}
                          className={cn(
                            'px-3 py-2 rounded-lg text-xs font-semibold border transition-colors cursor-pointer',
                            isDarkMode
                              ? 'border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
                              : 'border-rose-200 text-rose-600 hover:bg-rose-50'
                          )}
                        >
                          Từ Chối
                        </button>
                        <button
                          type="button"
                          onClick={() => handleApproveSwap(req.id, req)}
                          className="px-4 py-2 rounded-lg text-xs font-bold bg-emerald-600 hover:bg-emerald-700 text-white shadow-sm transition-colors cursor-pointer"
                        >
                          Duyệt Đổi Ca
                        </button>
                      </>
                    ) : req.status === 'APPROVED' ? (
                      <span className="px-3 py-1.5 rounded-lg text-xs font-bold font-mono bg-emerald-500/15 text-emerald-400 border border-emerald-500/30 flex items-center gap-1.5">
                        <CheckCircle2 className="w-4 h-4" />
                        ĐÃ PHÊ DUYỆT
                      </span>
                    ) : (
                      <span className="px-3 py-1.5 rounded-lg text-xs font-bold font-mono bg-rose-500/15 text-rose-400 border border-rose-500/30 flex items-center gap-1.5">
                        <X className="w-4 h-4" />
                        ĐÃ TỪ CHỐI
                      </span>
                    )}
                  </div>
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {/* ==================== MODAL: ASSIGN / EDIT SHIFT ==================== */}
      {showAssignModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50">
          <div
            className={cn(
              'w-full max-w-lg rounded-2xl border p-6 shadow-2xl space-y-5 relative',
              isDarkMode ? 'bg-[#131B2E] border-[#3E4850] text-white' : 'bg-white border-slate-200 text-slate-900'
            )}
          >
            {/* Modal Header */}
            <div className="flex items-center justify-between pb-3 border-b border-surface-highlight/40">
              <div className="flex items-center gap-2">
                <CalendarDays className="w-5 h-5 text-blue-500" />
                <h3 className="text-base font-bold">
                  Phân Công Ca Trực - {weekDays[modalTargetDay]?.label} ({weekDays[modalTargetDay]?.dateStr})
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setShowAssignModal(false)}
                className="text-slate-400 hover:text-white transition-colors cursor-pointer p-1"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Modal Form */}
            <form onSubmit={handleSaveAssignment} className="space-y-4 text-xs">
              {weekDays[modalTargetDay]?.isUrgentToday && weekDays[modalTargetDay]?.assignable && (
                <div className="p-3 rounded-lg border bg-amber-500/10 border-amber-500/40 text-amber-500 text-[11px] flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{weekDays[modalTargetDay]?.assignDisabledReason}</span>
                </div>
              )}
              {weekDays[modalTargetDay] && !weekDays[modalTargetDay].assignable && (
                <div className="p-3 rounded-lg border bg-rose-500/10 border-rose-500/40 text-rose-500 text-[11px] flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 flex-shrink-0" />
                  <span>{weekDays[modalTargetDay].assignDisabledReason}</span>
                </div>
              )}

              {/* Select Showroom Branch */}
              <div>
                <label className="block text-[11px] font-mono text-slate-400 mb-1 font-semibold">
                  Chi Nhánh Showroom Trực:
                </label>
                <select
                  value={selectedShowroomForAssign}
                  onChange={(e) => setSelectedShowroomForAssign(Number(e.target.value))}
                  className={cn(
                    'w-full px-3 py-2.5 text-xs border rounded-lg focus:outline-none transition-colors cursor-pointer',
                    isDarkMode
                      ? 'bg-[#0B1326] border-[#3E4850] text-white focus:border-[#89CEFF]'
                      : 'bg-slate-50 border-slate-300 text-slate-900 focus:border-blue-500'
                  )}
                >
                  {showrooms
                    .filter((sr) => sr.numericId > 0)
                    .map((sr) => (
                      <option key={sr.id} value={sr.numericId}>
                        {sr.name}
                      </option>
                    ))}
                </select>
              </div>

              {/* Select Staff (filtered by selected showroom) */}
              <div>
                <label className="block text-[11px] font-mono text-slate-400 mb-1 font-semibold">
                  Chọn Nhân Viên Showroom:
                </label>
                <select
                  value={selectedStaffForAssign}
                  onChange={(e) => setSelectedStaffForAssign(e.target.value)}
                  disabled={filteredStaffForAssign.length === 0}
                  className={cn(
                    'w-full px-3 py-2.5 text-xs border rounded-lg focus:outline-none transition-colors cursor-pointer disabled:opacity-60',
                    isDarkMode
                      ? 'bg-[#0B1326] border-[#3E4850] text-white focus:border-[#89CEFF]'
                      : 'bg-slate-50 border-slate-300 text-slate-900 focus:border-blue-500'
                  )}
                >
                  {filteredStaffForAssign.length === 0 ? (
                    <option value="">Chưa có nhân viên thuộc chi nhánh này</option>
                  ) : (
                    filteredStaffForAssign.map((staff) => (
                      <option key={staff.id} value={staff.id}>
                        {staff.name} ({staff.id}) - {staff.roleLabel}
                      </option>
                    ))
                  )}
                </select>
              </div>

              {/* Fixed Standard Shift Type */}
              <div>
                <label className="block text-[11px] font-mono text-slate-400 mb-1 font-semibold">
                  Ca Làm Việc Áp Dụng Toàn Hệ Thống:
                </label>
                <div className="p-3 rounded-lg border bg-purple-600/15 border-purple-500/50 flex items-center justify-between">
                  <div>
                    <div className="font-bold text-xs text-purple-400">Ca Hành Chính</div>
                    <div className="text-[11px] text-slate-400 mt-0.5">
                      Vào ca chuẩn trước 08:00 • Tan ca & Check-out từ 17:30
                    </div>
                  </div>
                  <span className="px-2.5 py-1 rounded bg-purple-600 text-white font-mono text-[11px] font-bold">
                    08:00 - 17:30
                  </span>
                </div>
              </div>

              {/* Specific Task & Notes */}
              <div>
                <label className="block text-[11px] font-mono text-slate-400 mb-1 font-semibold">
                  Nhiệm Vụ Cụ Thể Trong Ca:
                </label>
                <textarea
                  value={taskNoteForAssign}
                  onChange={(e) => setTaskNoteForAssign(e.target.value)}
                  rows={3}
                  placeholder="Ví dụ: Tiếp đón khách đoàn VIP, phụ trách kiểm tra nạp sạc 800V SiC và hướng dẫn lái thử xe GT-e..."
                  className={cn(
                    'w-full p-3 text-xs border rounded-lg focus:outline-none transition-colors resize-none',
                    isDarkMode
                      ? 'bg-[#0B1326] border-[#3E4850] text-white placeholder-slate-500 focus:border-[#89CEFF]'
                      : 'bg-slate-50 border-slate-300 text-slate-900 placeholder-slate-400 focus:border-blue-500'
                  )}
                />
              </div>

              {/* Buttons */}
              <div className="flex items-center justify-end gap-3 pt-3 border-t border-surface-highlight/30">
                <button
                  type="button"
                  onClick={() => setShowAssignModal(false)}
                  className={cn(
                    'px-4 py-2.5 rounded-lg text-xs font-medium border transition-colors cursor-pointer',
                    isDarkMode
                      ? 'border-[#3E4850] text-slate-300 hover:bg-[#0B1326]'
                      : 'border-slate-300 text-slate-700 hover:bg-slate-100'
                  )}
                >
                  Hủy Bỏ
                </button>
                <button
                  type="submit"
                  disabled={!weekDays[modalTargetDay]?.assignable || filteredStaffForAssign.length === 0}
                  className="px-5 py-2.5 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 text-white shadow-md transition-colors cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed"
                >
                  Lưu & Phân Công Ca
                </button>
              </div>
            </form>
          </div>
        </div>
      )}

      {/* ==================== MODAL: STAFF SHIFT & SCHEDULE DETAIL ==================== */}
      {selectedShiftDetail && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50">
          <div
            className={cn(
              'w-full max-w-2xl rounded-2xl border p-6 shadow-2xl space-y-5 relative max-h-[90vh] overflow-y-auto',
              isDarkMode ? 'bg-[#131B2E] border-[#3E4850] text-white' : 'bg-white border-slate-200 text-slate-900'
            )}
          >
            {/* Header */}
            <div className="flex items-center justify-between pb-3 border-b border-surface-highlight/40">
              <div className="flex items-center gap-2.5">
                <div className="w-9 h-9 rounded-full bg-blue-600 text-white flex items-center justify-center text-xs font-black shadow-sm">
                  {selectedShiftDetail.staffName.split(' ').slice(-1)[0][0]}
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <h3 className="text-base font-bold">{selectedShiftDetail.staffName}</h3>
                    <span className="px-2 py-0.5 rounded font-mono text-[11px] font-bold bg-blue-500/20 text-[#89CEFF] border border-blue-500/40">
                      {selectedShiftDetail.staffCode}
                    </span>
                  </div>
                  <div className="text-[11px] text-slate-400 flex items-center gap-2 mt-0.5">
                    <span>{selectedShiftDetail.roleLabel}</span>
                    <span>•</span>
                    <span>{selectedShiftDetail.showroomName}</span>
                    {staffInfo?.phone && (
                      <>
                        <span>•</span>
                        <span className="flex items-center gap-1 font-mono text-emerald-400 font-semibold">
                          <Phone className="w-3 h-3" />
                          {staffInfo.phone}
                        </span>
                      </>
                    )}
                  </div>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setSelectedShiftDetail(null)}
                className="text-slate-400 hover:text-white transition-colors cursor-pointer p-1"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Chi Tiết Ca Trực Đang Chọn & Chấm Công + Hiệu Suất */}
            {(() => {
              const detailStatusCfg = getAdminStatusBadgeConfig(
                shiftWorkSummary?.status || selectedShiftDetail.status,
                shiftWorkSummary?.lateMinutes ?? selectedShiftDetail.lateMinutes ?? 0
              );
              const checkInVal = shiftWorkSummary?.checkInTime ?? selectedShiftDetail.checkInTime;
              const checkOutVal = shiftWorkSummary?.checkOutTime ?? selectedShiftDetail.checkOutTime;
              const lateMins = shiftWorkSummary?.lateMinutes ?? selectedShiftDetail.lateMinutes ?? 0;
              const workMins = shiftWorkSummary?.actualWorkMinutes ?? selectedShiftDetail.actualWorkMinutes;
              const noteVal = shiftWorkSummary?.checkoutNote ?? selectedShiftDetail.checkoutNote;

              return (
                <>
                  <div
                    className={cn(
                      'p-4 rounded-xl border space-y-3.5',
                      isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/60' : 'bg-slate-50 border-slate-200'
                    )}
                  >
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-mono font-bold uppercase tracking-wider text-[#89CEFF]">
                        1. Chấm Công & Kỷ Luật Ca Trực
                      </span>
                      <span className="px-2.5 py-0.5 rounded text-[10px] font-mono font-bold border bg-purple-500/15 text-purple-400 border-purple-500/30">
                        CA HÀNH CHÍNH (08:00 - 17:30)
                      </span>
                    </div>

                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                      <div>
                        <span className="text-slate-400 text-[11px] block">Ngày làm việc:</span>
                        <div className="font-bold flex items-center gap-1.5 mt-0.5">
                          <CalendarDays className="w-3.5 h-3.5 text-blue-400" />
                          <span>
                            {DAY_LABELS[selectedShiftDetail.dayOfWeek]}, {selectedShiftDetail.dateString}
                          </span>
                        </div>
                      </div>

                      <div>
                        <span className="text-slate-400 text-[11px] block">Trạng thái ca trực:</span>
                        <div className={cn('font-bold flex items-center gap-1.5 mt-0.5', detailStatusCfg.cls)}>
                          <span className={cn('w-2 h-2 rounded-full', detailStatusCfg.dotCls)} />
                          <span>{detailStatusCfg.modalLabel}</span>
                        </div>
                      </div>
                    </div>

                    {/* Check-in / Check-out / Duration Grid */}
                    <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5 text-xs pt-1">
                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400 flex items-center gap-1">
                          <LogIn className="w-3 h-3 text-emerald-500" />
                          <span>Giờ Check-in</span>
                        </div>
                        <div className="font-mono font-bold mt-1">
                          {checkInVal || 'Chưa Check-in'}
                        </div>
                        {checkInVal && (
                          <div className={cn('text-[10px] font-semibold mt-0.5', lateMins > 0 ? 'text-amber-500' : 'text-emerald-500')}>
                            {lateMins > 0 ? `Đi trễ ${lateMins} phút` : 'Đúng giờ (≤ 08:00)'}
                          </div>
                        )}
                      </div>

                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400 flex items-center gap-1">
                          <LogOut className="w-3 h-3 text-indigo-500" />
                          <span>Giờ Check-out</span>
                        </div>
                        <div className="font-mono font-bold mt-1">
                          {checkOutVal || 'Chưa Check-out'}
                        </div>
                        <div className="text-[10px] text-slate-400 mt-0.5">
                          Mốc tan ca chuẩn: 17:30
                        </div>
                      </div>

                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400 flex items-center gap-1">
                          <Clock className="w-3 h-3 text-cyan-500" />
                          <span>Tổng thời gian trực</span>
                        </div>
                        <div className="font-mono font-bold mt-1">
                          {formatWorkDuration(workMins)}
                        </div>
                        <div className="text-[10px] text-slate-400 mt-0.5">
                          Định mức: 8 giờ công / ngày
                        </div>
                      </div>
                    </div>

                    <div className="pt-2 border-t border-surface-highlight/30">
                      <span className="text-slate-400 text-[11px] block mb-1 font-semibold">
                        Nhiệm vụ Admin phân công:
                      </span>
                      <div
                        className={cn(
                          'p-3 rounded-lg border text-xs leading-relaxed font-medium',
                          isDarkMode
                            ? 'bg-[#131B2E] border-[#3E4850]/50 text-slate-200'
                            : 'bg-white border-slate-200 text-slate-800'
                        )}
                      >
                        {selectedShiftDetail.specificTask}
                      </div>
                    </div>
                  </div>

                  {/* 2. Kết Quả Làm Việc Trong Ngày Trực (Dữ Liệu Thật DB) */}
                  <div
                    className={cn(
                      'p-4 rounded-xl border space-y-3',
                      isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/60' : 'bg-slate-50 border-slate-200'
                    )}
                  >
                    <div className="flex items-center justify-between">
                      <span className="text-xs font-mono font-bold uppercase tracking-wider text-emerald-400">
                        2. Hiệu Suất & Báo Cáo Làm Việc Trong Ngày ({selectedShiftDetail.dateString})
                      </span>
                      {loadingWorkSummary && <Loader2 className="w-3.5 h-3.5 animate-spin text-blue-400" />}
                    </div>

                    <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5 text-xs">
                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400">Nhật ký tư vấn khách</div>
                        <div className="text-lg font-black font-mono text-blue-500 mt-0.5">
                          {shiftWorkSummary?.consultationsLogged ?? 0}
                        </div>
                      </div>

                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400">Hồ sơ tư vấn nhận</div>
                        <div className="text-lg font-black font-mono text-indigo-500 mt-0.5">
                          {shiftWorkSummary?.consultationsAssigned ?? 0}
                        </div>
                      </div>

                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400">Hoàn cọc thẩm định</div>
                        <div className="text-lg font-black font-mono text-emerald-500 mt-0.5">
                          {shiftWorkSummary?.refundsReviewed ?? 0}
                        </div>
                      </div>

                      <div
                        className={cn(
                          'p-2.5 rounded-lg border',
                          isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                        )}
                      >
                        <div className="text-[10px] text-slate-400">Lái thử showroom</div>
                        <div className="text-lg font-black font-mono text-amber-500 mt-0.5">
                          {shiftWorkSummary
                            ? `${shiftWorkSummary.showroomTestDrivesCompleted}/${shiftWorkSummary.showroomTestDrivesTotal}`
                            : '0/0'}
                        </div>
                      </div>
                    </div>

                    <div
                      className={cn(
                        'p-3 rounded-lg border text-xs',
                        isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50' : 'bg-white border-slate-200'
                      )}
                    >
                      <div className="text-[11px] font-semibold text-slate-400 flex items-center gap-1.5 mb-1">
                        <FileText className="w-3.5 h-3.5 text-indigo-400" />
                        <span>Báo cáo kết quả công việc khi Check-out của nhân viên:</span>
                      </div>
                      {noteVal ? (
                        <p className="leading-relaxed font-medium">{noteVal}</p>
                      ) : (
                        <p className="text-slate-400 italic">
                          {(shiftWorkSummary?.status || selectedShiftDetail.status) === 'VANG_MAT'
                            ? 'Nhân viên vắng mặt trong ca này.'
                            : 'Chưa có ghi chú báo cáo kết ca từ nhân viên.'}
                        </p>
                      )}
                    </div>
                  </div>
                </>
              );
            })()}

            {/* 3. Toàn Bộ Lịch Trực Trong Tuần Của Nhân Viên Này */}
            <div className="space-y-2.5">
              <div className="flex items-center justify-between">
                <h4 className="text-xs font-mono font-bold uppercase tracking-wider text-slate-400">
                  3. Toàn Bộ Ca Trực Trong Tuần Của {selectedShiftDetail.staffName} ({staffWeekShifts.length} Ca)
                </h4>
                <span className="text-[11px] font-mono text-emerald-400 font-bold">
                  {staffWeekShifts.length * 8} giờ công / tuần
                </span>
              </div>

              <div className="space-y-2">
                {staffWeekShifts.map((s) => {
                  const isCurrentSelected = s.id === selectedShiftDetail.id;
                  const sCfg = getAdminStatusBadgeConfig(s.status, s.lateMinutes || 0);
                  return (
                    <div
                      key={s.id}
                      onClick={() => setSelectedShiftDetail(s)}
                      className={cn(
                        'p-3 rounded-xl border flex items-center justify-between gap-3 text-xs transition-all cursor-pointer',
                        isCurrentSelected
                          ? isDarkMode
                            ? 'bg-[#17233B] border-[#89CEFF] ring-1 ring-[#89CEFF]/50 shadow-sm'
                            : 'bg-blue-50/70 border-blue-400 shadow-sm'
                          : isDarkMode
                          ? 'bg-[#0B1326] border-[#3E4850]/40 hover:border-[#89CEFF]/40'
                          : 'bg-slate-50 border-slate-200 hover:border-slate-300'
                      )}
                    >
                      <div className="flex items-center gap-2.5">
                        <span className="w-16 font-mono font-bold text-slate-400 text-[11px]">
                          {DAY_LABELS[s.dayOfWeek]}
                        </span>
                        <span className="px-2 py-0.5 rounded text-[10px] font-mono font-bold border bg-purple-500/15 text-purple-400 border-purple-500/30">
                          {s.shiftHours}
                        </span>
                        <span className="text-slate-400 truncate max-w-[200px] hidden sm:inline">
                          {s.specificTask}
                        </span>
                      </div>

                      <div className="flex items-center gap-2 text-[10px] font-mono">
                        <span className={cn('font-bold', sCfg.cls)}>{sCfg.label}</span>
                        <span className="text-slate-500">{s.dateString}</span>
                      </div>
                    </div>
                  );
                })}
              </div>
            </div>

            {/* Modal Actions */}
            <div className="flex items-center justify-between pt-3 border-t border-surface-highlight/30">
              <button
                type="button"
                onClick={() => {
                  const toDelete = selectedShiftDetail;
                  setSelectedShiftDetail(null);
                  handleDeleteShift(toDelete.id, toDelete.staffName);
                }}
                className={cn(
                  'px-3.5 py-2 rounded-lg text-xs font-semibold border transition-colors cursor-pointer flex items-center gap-1.5',
                  isDarkMode
                    ? 'border-rose-500/40 text-rose-400 hover:bg-rose-500/10'
                    : 'border-rose-200 text-rose-600 hover:bg-rose-50'
                )}
              >
                <Trash2 className="w-3.5 h-3.5" />
                <span>Xóa Ca Này</span>
              </button>

              <button
                type="button"
                onClick={() => setSelectedShiftDetail(null)}
                className="px-5 py-2.5 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 text-white shadow-md transition-colors cursor-pointer"
              >
                Đóng
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

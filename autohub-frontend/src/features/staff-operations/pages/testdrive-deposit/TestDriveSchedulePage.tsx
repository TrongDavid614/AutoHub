import React, { useState, useEffect, useCallback, useMemo } from 'react';
import {
  Search,
  Star,
  X,
  List,
  Calendar as CalendarIcon,
  Loader2,
  RefreshCw,
} from 'lucide-react';
import { useAdminTheme } from '@/context/AdminThemeContext';
import { useNotificationDeepLink } from '@/hooks/useNotificationDeepLink';
import { staffService } from '@/features/staff-operations/services/staff.service';
import type { DemoCarOption, StaffTestDriveBooking } from '@/types/staff.types';
import { cn, compareNewestDesc } from '@/lib/utils';

type StaffBookingFilter = 'ALL' | 'PENDING' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED';

const STATUS_BADGE_MAP: Record<
  StaffTestDriveBooking['status'],
  { label: string; className: string }
> = {
  PENDING: {
    label: 'CHỜ DUYỆT',
    className: 'bg-amber-50 dark:bg-amber-950/60 text-amber-600 dark:text-amber-400 border-amber-200',
  },
  CONFIRMED: {
    label: 'ĐÃ LÊN LỊCH',
    className: 'bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-400 border-blue-200',
  },
  COMPLETED: {
    label: 'HOÀN TẤT',
    className: 'bg-emerald-50 dark:bg-emerald-950/60 text-emerald-600 dark:text-emerald-400 border-emerald-200',
  },
  CANCELLED: {
    label: 'ĐÃ HỦY',
    className: 'bg-red-50 dark:bg-red-950/60 text-red-600 dark:text-red-400 border-red-200',
  },
  EXPIRED: {
    label: 'HẾT HẠN',
    className: 'bg-slate-100 dark:bg-slate-800/60 text-slate-600 dark:text-slate-300 border-slate-300',
  },
};

export const TestDriveSchedulePage: React.FC = () => {
  const { isDarkMode } = useAdminTheme();
  const [viewMode, setViewMode] = useState<'table' | 'timeline'>('table');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<StaffBookingFilter>('ALL');
  const [bookings, setBookings] = useState<StaffTestDriveBooking[]>([]);
  const [demoCars, setDemoCars] = useState<DemoCarOption[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Modals state
  const [dispatchItem, setDispatchItem] = useState<StaffTestDriveBooking | null>(null);
  const [evaluationItem, setEvaluationItem] = useState<StaffTestDriveBooking | null>(null);
  const [selectedDemoPlate, setSelectedDemoPlate] = useState('');
  const [evalRating, setEvalRating] = useState(5);
  const [evalIntent, setEvalIntent] = useState('Rất cao (Dự kiến đặt cọc trong tuần)');
  const [toast, setToast] = useState<{ type: 'success' | 'error'; message: string } | null>(null);

  const highlightedId = useNotificationDeepLink(bookings, {
    onBeforeHighlight: (b) => {
      setStatusFilter(b.status);
    },
    onOpen: (b) => {
      if (b.status === 'PENDING') {
        setDispatchItem(b);
      } else if (b.status === 'CONFIRMED') {
        setEvaluationItem(b);
      }
    },
  });

  const showToast = (type: 'success' | 'error', message: string) => {
    setToast({ type, message });
    setTimeout(() => setToast(null), 3500);
  };

  const fetchBookings = useCallback(async () => {
    setIsLoading(true);
    setError(null);
    try {
      const [bookingsData, demoCarsData] = await Promise.all([
        staffService.getTestDriveBookings(),
        staffService.getAvailableDemoCars(),
      ]);
      setBookings(bookingsData);
      setDemoCars(demoCarsData);
      if (demoCarsData.length > 0) {
        setSelectedDemoPlate((prev) => prev || demoCarsData[0].bienSo);
      }
    } catch (err) {
      console.error('Lỗi tải lịch hẹn lái thử từ database:', err);
      setError('Không thể tải danh sách lịch hẹn lái thử hoặc xe Demo từ SQL Server.');
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    let isMounted = true;
    Promise.all([
      staffService.getTestDriveBookings(),
      staffService.getAvailableDemoCars(),
    ])
      .then(([bookingsData, demoCarsData]) => {
        if (isMounted) {
          setBookings(bookingsData);
          setDemoCars(demoCarsData);
          if (demoCarsData.length > 0) {
            setSelectedDemoPlate((prev) => prev || demoCarsData[0].bienSo);
          }
          setIsLoading(false);
        }
      })
      .catch((err) => {
        if (isMounted) {
          console.error('Lỗi tải lịch hẹn lái thử từ database:', err);
          setError('Không thể tải danh sách lịch hẹn lái thử hoặc xe Demo từ SQL Server.');
          setIsLoading(false);
        }
      });
    return () => {
      isMounted = false;
    };
  }, []);

  const filteredBookings = (bookings ?? [])
    .filter((b) => {
      const matchStatus = statusFilter === 'ALL' || b.status === statusFilter;
      const matchSearch =
        b.customerName.toLowerCase().includes(search.toLowerCase()) ||
        b.carModel.toLowerCase().includes(search.toLowerCase()) ||
        b.bookingCode.toLowerCase().includes(search.toLowerCase());
      return matchStatus && matchSearch;
    })
    .sort((a, b) => compareNewestDesc(a, b, (booking) => [booking.createdAt, booking.scheduledTime]));

  const compatibleDemoCars = useMemo(() => {
    if (!dispatchItem) return [];
    return demoCars.filter((car) => {
      const matchStatus = car.trangThai !== 'BAO_DUONG';
      const matchShowroom = !dispatchItem.showroomId || !car.showroomId || car.showroomId === dispatchItem.showroomId;
      const matchModel = !dispatchItem.phienBanId || !car.phienBanId || car.phienBanId === dispatchItem.phienBanId;
      return matchStatus && matchShowroom && matchModel;
    });
  }, [demoCars, dispatchItem]);

  const effectiveSelectedDemoPlate = useMemo(() => {
    if (compatibleDemoCars.some((c) => c.bienSo === selectedDemoPlate)) {
      return selectedDemoPlate;
    }
    return compatibleDemoCars[0]?.bienSo || '';
  }, [compatibleDemoCars, selectedDemoPlate]);

  const handleConfirmDispatch = async () => {
    if (!dispatchItem) return;
    if (!effectiveSelectedDemoPlate || compatibleDemoCars.length === 0) {
      showToast('error', 'Không có xe Demo phù hợp tại Showroom này để điều phối!');
      return;
    }
    try {
      await staffService.dispatchTestDrive(dispatchItem.id, effectiveSelectedDemoPlate);
      setBookings((prev) =>
        prev.map((b) =>
          b.id === dispatchItem.id
            ? { ...b, status: 'CONFIRMED' as const, assignedDemoPlate: effectiveSelectedDemoPlate }
            : b
        )
      );
      showToast('success', `Đã điều phối xe demo ${effectiveSelectedDemoPlate} cho ca lái thử ${dispatchItem.bookingCode}!`);
      setDispatchItem(null);
    } catch (err: unknown) {
      console.error('Lỗi điều phối xe lái thử:', err);
      const apiMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      showToast('error', apiMsg || 'Không thể điều phối xe demo. Vui lòng kiểm tra lại!');
    }
  };

  const handleCancelBooking = async (booking: StaffTestDriveBooking) => {
    if (!window.confirm(`Xác nhận hủy ca lái thử ${booking.bookingCode} của khách ${booking.customerName}?`)) {
      return;
    }
    try {
      await staffService.cancelTestDrive(booking.id, 'Nhân viên Showroom hủy lịch');
      setBookings((prev) =>
        prev.map((b) => (b.id === booking.id ? { ...b, status: 'CANCELLED' as const } : b))
      );
      showToast('success', `Đã hủy ca lái thử ${booking.bookingCode} và giải phóng xe Demo.`);
    } catch (err: unknown) {
      console.error('Lỗi hủy lịch hẹn lái thử:', err);
      const apiMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      showToast('error', apiMsg || 'Không thể hủy ca lái thử. Vui lòng thử lại!');
    }
  };

  const handleCompleteEvaluation = async () => {
    if (!evaluationItem) return;
    try {
      await staffService.completeTestDrive(evaluationItem.id, {
        rating: evalRating,
        intent: evalIntent,
      });
      setBookings((prev) =>
        prev.map((b) =>
          b.id === evaluationItem.id
            ? { ...b, status: 'COMPLETED' as const }
            : b
        )
      );
      showToast('success', `Đã hoàn tất đánh giá và lưu kết quả ca lái thử ${evaluationItem.bookingCode}!`);
      setEvaluationItem(null);
    } catch (err) {
      console.error('Lỗi hoàn tất đánh giá lái thử:', err);
      showToast('error', 'Không thể lưu đánh giá lái thử. Vui lòng thử lại!');
    }
  };

  return (
    <div
      className={cn(
        'space-y-6 antialiased transition-colors duration-300',
        isDarkMode ? 'text-[#DAE2FD]' : 'text-slate-800'
      )}
    >
      {/* 1. Header Toolbar */}
      <div
        className={cn(
          'flex flex-col md:flex-row md:items-center justify-between gap-4 p-5 rounded-xl border transition-colors',
          isDarkMode
            ? 'bg-[#0B1326] border-[#3E4850]/40 shadow-lg'
            : 'bg-white border-slate-200 shadow-sm'
        )}
      >
        <div>
          <h1 className={cn('text-xl md:text-2xl font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
            Điều Phối & Đánh Giá Ca Lái Thử Showroom (UC21)
          </h1>
          <p className={cn('text-sm mt-0.5', isDarkMode ? 'text-[#88929B]' : 'text-slate-500')}>
            Dữ liệu trực tiếp từ SQL Server: Kiểm tra cam kết GPLX, gán biển số xe demo và ghi nhận mức độ hài lòng khách hàng.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={fetchBookings}
            className={cn(
              'px-3 py-1.5 rounded-lg border text-xs font-medium flex items-center gap-1.5 cursor-pointer transition-colors',
              isDarkMode
                ? 'bg-[#131B2E] border-[#3E4850]/50 hover:bg-[#1C2640] text-slate-200'
                : 'bg-slate-50 border-slate-200 hover:bg-slate-100 text-slate-700'
            )}
          >
            <RefreshCw className={cn('w-3.5 h-3.5', isLoading && 'animate-spin')} />
            Làm mới
          </button>
          <div className="flex bg-slate-100 dark:bg-[#131B2E] p-1 rounded-xl border border-slate-200 dark:border-[#3E4850]/40">
            <button
              type="button"
              onClick={() => setViewMode('table')}
              className={cn(
                'px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 cursor-pointer transition-all',
                viewMode === 'table' ? 'bg-blue-600 text-white shadow-xs' : 'text-slate-500'
              )}
            >
              <List className="w-3.5 h-3.5" /> Dạng Bảng
            </button>
            <button
              type="button"
              onClick={() => setViewMode('timeline')}
              className={cn(
                'px-3 py-1.5 rounded-lg text-xs font-semibold flex items-center gap-1.5 cursor-pointer transition-all',
                viewMode === 'timeline' ? 'bg-blue-600 text-white shadow-xs' : 'text-slate-500'
              )}
            >
              <CalendarIcon className="w-3.5 h-3.5" /> Timeline
            </button>
          </div>
        </div>
      </div>

      {/* 2. Filter & Search */}
      <div className="flex flex-col sm:flex-row gap-3 items-center justify-between">
        <div className="relative w-full sm:w-96">
          <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-slate-400" />
          <input
            type="text"
            placeholder="Tìm theo mã lịch hẹn, tên khách hoặc mẫu xe..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className={cn(
              'w-full pl-10 pr-4 py-2.5 rounded-xl border text-xs transition-all focus:outline-none focus:ring-2 focus:ring-blue-500',
              isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40 text-white placeholder-[#88929B]' : 'bg-white border-slate-200'
            )}
          />
        </div>

        <div className="flex flex-wrap bg-slate-100 dark:bg-[#131B2E] p-1 rounded-xl border border-slate-200 dark:border-[#3E4850]/40 text-xs">
          {(['ALL', 'PENDING', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'EXPIRED'] as const).map((tab) => (
            <button
              key={tab}
              type="button"
              onClick={() => setStatusFilter(tab)}
              className={cn(
                'px-3 py-1.5 rounded-lg font-semibold transition-all cursor-pointer',
                statusFilter === tab ? 'bg-blue-600 text-white shadow-xs' : 'text-slate-500'
              )}
            >
              {tab === 'ALL' && 'Tất Cả'}
              {tab === 'PENDING' && 'Chờ Duyệt'}
              {tab === 'CONFIRMED' && 'Đã Lên Lịch'}
              {tab === 'COMPLETED' && 'Đã Hoàn Tất'}
              {tab === 'CANCELLED' && 'Đã Hủy'}
              {tab === 'EXPIRED' && 'Hết Hạn'}
            </button>
          ))}
        </div>
      </div>

      {/* 3. Bookings Table */}
      {isLoading ? (
        <div className="flex flex-col items-center justify-center p-16 space-y-3">
          <Loader2 className="w-8 h-8 animate-spin text-blue-500" />
          <p className="text-xs font-mono text-slate-400">Đang tải lịch hẹn lái thử từ cơ sở dữ liệu...</p>
        </div>
      ) : error ? (
        <div className={cn('p-10 text-center rounded-xl border space-y-3', isDarkMode ? 'bg-[#0B1326] border-red-900/50 text-red-300' : 'bg-red-50 border-red-200 text-red-700')}>
          <p className="text-sm font-semibold">{error}</p>
          <button
            type="button"
            onClick={fetchBookings}
            className="px-4 py-2 rounded-lg bg-red-600 hover:bg-red-700 text-white text-xs font-bold cursor-pointer"
          >
            Thử lại
          </button>
        </div>
      ) : filteredBookings.length === 0 ? (
        <div className={cn('p-12 text-center rounded-xl border text-sm font-mono', isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40 text-slate-400' : 'bg-white border-slate-200 text-slate-500')}>
          Không tìm thấy ca lái thử nào trong cơ sở dữ liệu.
        </div>
      ) : viewMode === 'timeline' ? (
        <div className="space-y-3">
          {filteredBookings.map((b) => {
            const badge = STATUS_BADGE_MAP[b.status] ?? STATUS_BADGE_MAP.PENDING;
            return (
              <div
                key={b.id}
                id={`notif-target-${b.id}`}
                className={cn(
                  'p-4 rounded-xl border flex flex-col md:flex-row md:items-center justify-between gap-4',
                  isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-xs',
                  highlightedId === b.id && 'ring-2 ring-blue-500 border-blue-500'
                )}
              >
                <div className="flex items-start gap-4">
                  <div className="px-3 py-2 rounded-lg bg-blue-50 dark:bg-blue-950/60 border border-blue-200 dark:border-blue-800 text-center shrink-0">
                    <div className="text-xs font-mono font-bold text-blue-600 dark:text-[#89CEFF]">
                      {b.scheduledTime || '-'}
                    </div>
                    <div className="text-[10px] font-mono text-slate-500">{b.bookingCode}</div>
                  </div>
                  <div className="space-y-1 text-xs">
                    <div className="flex items-center gap-2 flex-wrap">
                      <span className="font-bold text-sm">{b.customerName}</span>
                      <span className="text-slate-400 font-mono">({b.phone})</span>
                      <span className={cn('text-[10px] px-2 py-0.5 rounded font-bold uppercase border', badge.className)}>
                        {badge.label}
                      </span>
                    </div>
                    <div className="text-slate-500 dark:text-slate-300 font-medium">
                      {b.carModel} • {b.pickupLocation || 'Showroom AutoHub'}
                      {b.assignedDemoPlate ? ` • Xe Demo: ${b.assignedDemoPlate}` : ''}
                    </div>
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  {b.status === 'PENDING' && (
                    <button
                      type="button"
                      onClick={() => setDispatchItem(b)}
                      className="px-3 py-1.5 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 text-white cursor-pointer"
                    >
                      Điều Phối Xe
                    </button>
                  )}
                  {b.status === 'CONFIRMED' && (
                    <button
                      type="button"
                      onClick={() => setEvaluationItem(b)}
                      className="px-3 py-1.5 rounded-lg text-xs font-bold bg-emerald-600 hover:bg-emerald-700 text-white cursor-pointer"
                    >
                      Đánh Giá Sau Lái
                    </button>
                  )}
                  {(b.status === 'PENDING' || b.status === 'CONFIRMED') && (
                    <button
                      type="button"
                      onClick={() => handleCancelBooking(b)}
                      className="px-3 py-1.5 rounded-lg text-xs font-bold bg-red-50 hover:bg-red-100 text-red-700 border border-red-200 cursor-pointer"
                    >
                      Hủy Lịch
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        <div className="overflow-x-auto rounded-xl border border-slate-200 dark:border-[#3E4850]/40 shadow-xs">
          <table className="w-full text-left text-xs">
            <thead className={cn('font-mono uppercase text-[11px] border-b', isDarkMode ? 'bg-[#131B2E] text-slate-400 border-[#3E4850]/40' : 'bg-slate-50 text-slate-500 border-slate-200')}>
              <tr>
                <th className="py-3.5 px-4 font-semibold">Mã Ca Lái Thử</th>
                <th className="py-3.5 px-4 font-semibold">Khách Hàng</th>
                <th className="py-3.5 px-4 font-semibold">Mẫu Xe</th>
                <th className="py-3.5 px-4 font-semibold">Thời Gian Hẹn</th>
                <th className="py-3.5 px-4 font-semibold">Xe Demo Gán</th>
                <th className="py-3.5 px-4 font-semibold">Trạng Thái</th>
                <th className="py-3.5 px-4 font-semibold text-right">Thao Tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-200 dark:divide-[#3E4850]/30">
              {filteredBookings.map((b) => {
                const badge = STATUS_BADGE_MAP[b.status] ?? STATUS_BADGE_MAP.PENDING;
                return (
                <tr
                  key={b.id}
                  id={`notif-target-${b.id}`}
                  className={cn(
                    'hover:bg-slate-50/50 dark:hover:bg-[#131B2E]/50 transition-colors',
                    isDarkMode ? 'bg-[#0B1326]' : 'bg-white',
                    highlightedId === b.id && 'ring-2 ring-inset ring-blue-500 bg-blue-50/40 dark:bg-blue-950/30'
                  )}
                >
                  <td className="py-3.5 px-4 font-mono font-bold text-blue-600 dark:text-[#89CEFF]">
                    {b.bookingCode}
                  </td>
                  <td className="py-3.5 px-4">
                    <div className="font-semibold">{b.customerName}</div>
                    <div className="text-[11px] text-slate-400">{b.phone}</div>
                  </td>
                  <td className="py-3.5 px-4">
                    <div className="font-semibold">{b.carModel}</div>
                    <div className="text-[11px] text-slate-400">{b.pickupLocation}</div>
                  </td>
                  <td className="py-3.5 px-4 font-mono">{b.scheduledTime}</td>
                  <td className="py-3.5 px-4 font-mono">
                    {b.assignedDemoPlate ? (
                      <span className="px-2 py-0.5 rounded bg-blue-50 dark:bg-blue-950/60 text-blue-600 dark:text-blue-300 border border-blue-200 dark:border-blue-800 font-bold">
                        {b.assignedDemoPlate}
                      </span>
                    ) : (
                      <span className="text-slate-400 italic">Chưa gán xe</span>
                    )}
                  </td>
                  <td className="py-3.5 px-4 font-mono">
                    <span
                      className={cn(
                        'text-[10px] px-2 py-0.5 rounded font-bold uppercase border',
                        badge.className
                      )}
                    >
                      {badge.label}
                    </span>
                  </td>
                  <td className="py-3.5 px-4 text-right">
                    <div className="flex items-center justify-end gap-1.5">
                      {b.status === 'PENDING' && (
                        <button
                          type="button"
                          onClick={() => setDispatchItem(b)}
                          className="px-3 py-1.5 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 text-white cursor-pointer"
                        >
                          Điều Phối Xe
                        </button>
                      )}
                      {b.status === 'CONFIRMED' && (
                        <button
                          type="button"
                          onClick={() => setEvaluationItem(b)}
                          className="px-3 py-1.5 rounded-lg text-xs font-bold bg-emerald-600 hover:bg-emerald-700 text-white cursor-pointer"
                        >
                          Đánh Giá Sau Lái
                        </button>
                      )}
                      {(b.status === 'PENDING' || b.status === 'CONFIRMED') && (
                        <button
                          type="button"
                          onClick={() => handleCancelBooking(b)}
                          className="px-2.5 py-1.5 rounded-lg text-xs font-bold bg-red-50 hover:bg-red-100 text-red-700 border border-red-200 cursor-pointer"
                        >
                          Hủy
                        </button>
                      )}
                      {b.status === 'COMPLETED' && (
                        <span className="text-[11px] font-mono text-emerald-500 font-bold">Đã lưu PDI & ODO</span>
                      )}
                    </div>
                  </td>
                </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      {/* Modal điều phối xe */}
      {dispatchItem && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50">
          <div className={cn('w-full max-w-md p-6 rounded-2xl border space-y-4 shadow-2xl', isDarkMode ? 'bg-[#0B1326] border-[#3E4850]' : 'bg-white border-slate-200')}>
            <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-[#3E4850]/40">
              <h3 className={cn('text-base font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
                Gán Xe Lái Thử Cho {dispatchItem.bookingCode}
              </h3>
              <button type="button" onClick={() => setDispatchItem(null)} className="p-1.5 rounded-lg border cursor-pointer border-slate-200">
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="space-y-3 text-xs">
              <div>
                <label className="block text-slate-400 font-bold mb-1">
                  Chọn xe Demo phù hợp tại Showroom ({dispatchItem.carModel}):
                </label>
                {compatibleDemoCars.length === 0 ? (
                  <div className="p-3 rounded-xl border border-amber-300 bg-amber-50 dark:bg-amber-950/40 text-amber-600 dark:text-amber-300 text-xs">
                    Không có xe Demo phù hợp (đúng chi nhánh & phiên bản, không bảo dưỡng) cho ca lái thử này.
                  </div>
                ) : (
                  <select
                    value={effectiveSelectedDemoPlate}
                    onChange={(e) => setSelectedDemoPlate(e.target.value)}
                    className="w-full px-3 py-2 rounded-xl border text-xs bg-white dark:bg-[#131B2E] border-slate-200 dark:border-[#3E4850]"
                  >
                    {compatibleDemoCars.map((car) => (
                      <option key={car.id} value={car.bienSo}>
                        {car.bienSo} ({car.model}{car.showroom ? ` - ${car.showroom}` : ''} • {car.trangThai})
                      </option>
                    ))}
                  </select>
                )}
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  disabled={!effectiveSelectedDemoPlate}
                  onClick={handleConfirmDispatch}
                  className="px-4 py-2 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 text-white cursor-pointer disabled:opacity-50"
                >
                  Xác Nhận Xuất Xe Lái Thử
                </button>
              </div>
            </div>
          </div>
        </div>
      )}

      {/* Modal đánh giá sau lái thử */}
      {evaluationItem && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50">
          <div className={cn('w-full max-w-md p-6 rounded-2xl border space-y-4 shadow-2xl', isDarkMode ? 'bg-[#0B1326] border-[#3E4850]' : 'bg-white border-slate-200')}>
            <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-[#3E4850]/40">
              <h3 className={cn('text-base font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
                Ghi Nhận Kết Quả Ca Lái Thử {evaluationItem.bookingCode}
              </h3>
              <button type="button" onClick={() => setEvaluationItem(null)} className="p-1.5 rounded-lg border cursor-pointer border-slate-200">
                <X className="w-4 h-4" />
              </button>
            </div>
            <div className="space-y-3 text-xs">
              <div>
                <label className="block text-slate-400 font-bold mb-1">Mức độ hài lòng của khách (1 - 5 sao):</label>
                <div className="flex gap-2">
                  {[1, 2, 3, 4, 5].map((s) => (
                    <button
                      key={s}
                      type="button"
                      onClick={() => setEvalRating(s)}
                      className={cn(
                        'p-2 rounded-lg border font-bold flex items-center gap-1 cursor-pointer',
                        evalRating >= s ? 'bg-amber-500 text-white border-amber-500' : 'border-slate-200'
                      )}
                    >
                      <Star className="w-3.5 h-3.5 fill-current" /> {s}
                    </button>
                  ))}
                </div>
              </div>
              <div>
                <label className="block text-slate-400 font-bold mb-1">Ý định chốt cọc:</label>
                <select
                  value={evalIntent}
                  onChange={(e) => setEvalIntent(e.target.value)}
                  className="w-full px-3 py-2 rounded-xl border text-xs bg-white dark:bg-[#131B2E] border-slate-200 dark:border-[#3E4850]"
                >
                  <option value="Rất cao (Dự kiến đặt cọc trong tuần)">Rất cao (Dự kiến đặt cọc trong tuần)</option>
                  <option value="Trung bình (Đang cân nhắc thêm mẫu xe đối thủ)">Trung bình (Đang cân nhắc thêm mẫu xe đối thủ)</option>
                  <option value="Thấp (Chưa hài lòng cảm giác lái)">Thấp (Chưa hài lòng cảm giác lái)</option>
                </select>
              </div>
              <div className="flex justify-end gap-2 pt-2">
                <button
                  type="button"
                  onClick={handleCompleteEvaluation}
                  className="px-4 py-2 rounded-lg text-xs font-bold bg-emerald-600 hover:bg-emerald-700 text-white cursor-pointer"
                >
                  Hoàn Tất & Lưu Biên Bản
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
      {/* Toast Notification */}
      {toast && (
        <div
          className={cn(
            'fixed bottom-6 right-6 z-50 px-4 py-3 rounded-xl border shadow-xl flex items-center gap-2 text-xs font-semibold animate-in fade-in slide-in-from-bottom-4 duration-200',
            toast.type === 'success'
              ? 'bg-emerald-950/90 border-emerald-500/50 text-emerald-200'
              : 'bg-rose-950/90 border-rose-500/50 text-rose-200'
          )}
        >
          <span>{toast.message}</span>
        </div>
      )}
    </div>
  );
};

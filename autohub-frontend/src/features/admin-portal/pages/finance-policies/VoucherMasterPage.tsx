import React, { useState, useEffect, useCallback } from 'react';
import {
  Plus,
  RefreshCw,
  Ticket,
  AlertCircle,
  Inbox,
  Check,
  X,
  Power,
  Trash2,
  Search,
  Edit,
} from 'lucide-react';
import { useAdminTheme } from '@/context/AdminThemeContext';
import {
  adminVoucherService,
  type AdminVoucher,
  type VoucherStats,
} from '../../services/admin-voucher.service';
import { AdminPagination } from '../../components/AdminPagination';

type VoucherStatusFilter = 'ALL' | 'ACTIVE' | 'PAUSED' | 'EXPIRED';

function getTodayIsoLocal(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function getDefaultExpiryIsoLocal(): string {
  const d = new Date();
  d.setDate(d.getDate() + 30);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export const VoucherMasterPage: React.FC = () => {
  const { isDarkMode } = useAdminTheme();
  const [vouchers, setVouchers] = useState<AdminVoucher[]>([]);
  const [stats, setStats] = useState<VoucherStats>({
    totalVouchers: 0,
    activeVouchers: 0,
    pausedVouchers: 0,
    expiredVouchers: 0,
  });
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState<string>('');
  const [statusFilter, setStatusFilter] = useState<VoucherStatusFilter>('ALL');

  const [page, setPage] = useState<number>(0);
  const [pageSize, setPageSize] = useState<number>(10);
  const [totalElements, setTotalElements] = useState<number>(0);
  const [totalPages, setTotalPages] = useState<number>(1);

  // Modal Create / Edit
  const [showModal, setShowModal] = useState<boolean>(false);
  const [editingVoucher, setEditingVoucher] = useState<AdminVoucher | null>(null);
  const [submitting, setSubmitting] = useState<boolean>(false);
  const [modalError, setModalError] = useState<string | null>(null);
  const [toast, setToast] = useState<{ type: 'success' | 'error'; message: string } | null>(null);

  const [formCode, setFormCode] = useState<string>('');
  const [formDiscountPercent, setFormDiscountPercent] = useState<string>('10');
  const [formMaxDiscount, setFormMaxDiscount] = useState<string>('500000');
  const [formExpiryDate, setFormExpiryDate] = useState<string>('');
  const [formActive, setFormActive] = useState<boolean>(true);

  const todayIso = getTodayIsoLocal();

  const showToast = (message: string, type: 'success' | 'error' = 'success') => {
    setToast({ type, message });
    setTimeout(() => setToast(null), 4000);
  };

  const fetchStats = useCallback(async () => {
    try {
      const s = await adminVoucherService.getStats();
      setStats(s);
    } catch (err) {
      console.warn('Failed to load voucher stats:', err);
    }
  }, []);

  const fetchVouchers = useCallback(
    async (currentPage = page, currentSize = pageSize, currentStatus = statusFilter, currentSearch = search) => {
      setLoading(true);
      setError(null);
      try {
        const pagedData = await adminVoucherService.getVouchers({
          keyword: currentSearch,
          status: currentStatus,
          page: currentPage,
          size: currentSize,
        });
        setVouchers(pagedData.items ?? []);
        setPage(pagedData.page ?? 0);
        setPageSize(pagedData.size ?? 10);
        setTotalElements(pagedData.totalElements ?? 0);
        setTotalPages(pagedData.totalPages ?? 1);
      } catch (err) {
        console.error('Failed to load vouchers:', err);
        setError('Không thể kết nối đến máy chủ để tải danh sách mã voucher. Vui lòng thử lại!');
      } finally {
        setLoading(false);
      }
    },
    [page, pageSize, statusFilter, search]
  );

  useEffect(() => {
    fetchStats();
  }, [fetchStats]);

  useEffect(() => {
    setPage(0);
    fetchVouchers(0, pageSize, statusFilter, search);
  }, [search, statusFilter, pageSize, fetchVouchers]);

  const handleRefresh = async () => {
    await Promise.all([fetchVouchers(page, pageSize, statusFilter, search), fetchStats()]);
  };

  const handlePageChange = (newPage: number) => {
    setPage(newPage);
    fetchVouchers(newPage, pageSize, statusFilter, search);
  };

  const handlePageSizeChange = (newSize: number) => {
    setPageSize(newSize);
    setPage(0);
    fetchVouchers(0, newSize, statusFilter, search);
  };

  const openCreateModal = () => {
    setEditingVoucher(null);
    setFormCode('');
    setFormDiscountPercent('10');
    setFormMaxDiscount('500000');
    setFormExpiryDate(getDefaultExpiryIsoLocal());
    setFormActive(true);
    setModalError(null);
    setShowModal(true);
  };

  const openEditModal = (v: AdminVoucher) => {
    setEditingVoucher(v);
    setFormCode(v.code);
    setFormDiscountPercent(v.discountPercent != null ? String(v.discountPercent) : '10');
    setFormMaxDiscount(v.maxDiscountAmount != null ? String(v.maxDiscountAmount) : '500000');
    setFormExpiryDate(v.expiryDate && v.expiryDate >= todayIso ? v.expiryDate : getDefaultExpiryIsoLocal());
    setFormActive(v.expired ? true : v.active);
    setModalError(null);
    setShowModal(true);
  };

  const handleSaveSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setModalError(null);

    const trimmedCode = formCode.trim().toUpperCase();
    if (!editingVoucher && !trimmedCode) {
      setModalError('Vui lòng nhập mã voucher.');
      return;
    }

    const percentVal = Number(formDiscountPercent);
    if (!Number.isFinite(percentVal) || percentVal < 1 || percentVal > 100) {
      setModalError('Phần trăm giảm giá phải nằm trong khoảng 1% đến 100%.');
      return;
    }

    const maxTrimmed = formMaxDiscount.trim();
    const maxVal = Number(maxTrimmed);
    if (!maxTrimmed || !Number.isFinite(maxVal) || maxVal <= 0) {
      setModalError('Vui lòng nhập mức giảm tối đa lớn hơn 0 ₫ (VD: 500000).');
      return;
    }

    if (!formExpiryDate) {
      setModalError('Vui lòng chọn ngày hết hạn cho mã voucher.');
      return;
    }
    if (formExpiryDate < todayIso) {
      setModalError('Ngày hết hạn voucher không thể nằm trong quá khứ.');
      return;
    }

    setSubmitting(true);
    try {
      if (editingVoucher) {
        const updated = await adminVoucherService.updateVoucher(editingVoucher.id, {
          discountPercent: percentVal,
          maxDiscountAmount: maxVal,
          expiryDate: formExpiryDate,
          active: formActive,
        });
        showToast(`Đã cập nhật thành công voucher "${updated.code}"!`);
      } else {
        const created = await adminVoucherService.createVoucher({
          code: trimmedCode,
          discountPercent: percentVal,
          maxDiscountAmount: maxVal,
          expiryDate: formExpiryDate,
          active: formActive,
        });
        showToast(`Đã tạo thành công voucher "${created.code}"!`);
      }
      setShowModal(false);
      await Promise.all([fetchVouchers(0, pageSize, statusFilter, search), fetchStats()]);
      setPage(0);
    } catch (err: unknown) {
      const serverMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      const msg = serverMsg || (err instanceof Error ? err.message : 'Không thể lưu mã voucher.');
      setModalError(msg);
      showToast(msg, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleToggleStatus = async (item: AdminVoucher) => {
    try {
      const updated = await adminVoucherService.toggleStatus(item.id, !item.active);
      showToast(`Đã ${updated.active ? 'kích hoạt' : 'tạm dừng'} mã voucher ${item.code}!`);
      await Promise.all([fetchVouchers(page, pageSize, statusFilter, search), fetchStats()]);
    } catch (err: unknown) {
      const serverMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      showToast(serverMsg || 'Không thể cập nhật trạng thái voucher!', 'error');
    }
  };

  const handleDelete = async (item: AdminVoucher) => {
    if (!window.confirm(`Bạn có chắc chắn muốn xóa mã voucher "${item.code}" không?`)) {
      return;
    }

    try {
      await adminVoucherService.deleteVoucher(item.id);
      showToast(`Đã xóa voucher ${item.code} thành công!`);
      await Promise.all([fetchVouchers(0, pageSize, statusFilter, search), fetchStats()]);
      setPage(0);
    } catch (err: unknown) {
      const serverMsg = (err as { response?: { data?: { message?: string } } })?.response?.data?.message;
      showToast(serverMsg || 'Xóa voucher thất bại. Vui lòng thử lại!', 'error');
    }
  };

  return (
    <div className={`space-y-6 antialiased transition-colors ${isDarkMode ? 'text-[#DAE2FD]' : 'text-slate-800'}`}>
      {/* Header */}
      <div
        className={`flex flex-col md:flex-row md:items-center justify-between gap-4 p-5 rounded-xl border transition-colors ${
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40 shadow-lg' : 'bg-white border-slate-200 shadow-sm'
        }`}
      >
        <div>
          <h1 className={`text-xl md:text-2xl font-bold flex items-center gap-2 ${isDarkMode ? 'text-white' : 'text-slate-900'}`}>
            <Ticket className="w-6 h-6 text-purple-500" />
            Chương Trình Khuyến Mại & Quản Lý Mã Giảm Giá (Vouchers)
          </h1>
          <p className={`text-sm mt-0.5 ${isDarkMode ? 'text-[#88929B]' : 'text-slate-500'}`}>
            Cấu hình mã giảm giá, mức giảm tối đa, thời hạn hiệu lực và trạng thái kích hoạt áp dụng tại giỏ hàng khách hàng.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleRefresh}
            disabled={loading}
            title="Làm mới danh sách"
            className={`p-2 rounded-lg border transition-colors cursor-pointer ${
              isDarkMode
                ? 'bg-[#131B2E] border-[#3E4850]/40 text-[#88929B] hover:text-white'
                : 'bg-slate-50 border-slate-200 text-slate-600 hover:text-slate-900'
            }`}
          >
            <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
          </button>

          <button
            type="button"
            onClick={openCreateModal}
            className="flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-semibold bg-purple-600 hover:bg-purple-700 text-white transition-colors cursor-pointer shadow-sm"
          >
            <Plus className="w-4 h-4" />
            <span>Tạo Mã Voucher Mới</span>
          </button>
        </div>
      </div>

      {/* Toast Notification */}
      {toast && (
        <div
          className={`p-4 rounded-xl border text-xs font-medium flex items-center gap-2 ${
            toast.type === 'success'
              ? 'border-emerald-500/30 bg-emerald-500/10 text-emerald-600 dark:text-emerald-400'
              : 'border-rose-500/30 bg-rose-500/10 text-rose-600 dark:text-rose-400'
          }`}
        >
          {toast.type === 'success' ? (
            <Check className="w-4 h-4 flex-shrink-0" />
          ) : (
            <AlertCircle className="w-4 h-4 flex-shrink-0" />
          )}
          <span>{toast.message}</span>
        </div>
      )}

      {/* Real DB-wide Stat Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div
          className={`p-4 rounded-xl border space-y-1 transition-colors ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-xs'
          }`}
        >
          <div className={`text-xs ${isDarkMode ? 'text-[#88929B]' : 'text-slate-500'}`}>Tổng Số Chiến Dịch</div>
          <div className={`text-2xl font-bold font-mono ${isDarkMode ? 'text-white' : 'text-slate-900'}`}>
            {stats.totalVouchers} Mã
          </div>
          <div className={`text-[11px] ${isDarkMode ? 'text-[#88929B]' : 'text-slate-400'}`}>
            Đồng bộ toàn bộ từ SQL Server
          </div>
        </div>

        <div
          className={`p-4 rounded-xl border space-y-1 transition-colors ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-xs'
          }`}
        >
          <div className={`text-xs ${isDarkMode ? 'text-[#88929B]' : 'text-slate-500'}`}>Voucher Đang Kích Hoạt</div>
          <div className="text-2xl font-bold font-mono text-emerald-500">
            {stats.activeVouchers} Chiến Dịch
          </div>
          <div className={`text-[11px] ${isDarkMode ? 'text-[#88929B]' : 'text-slate-400'}`}>
            Khách hàng có thể nhập mã giảm giá khi thanh toán
          </div>
        </div>

        <div
          className={`p-4 rounded-xl border space-y-1 transition-colors ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-xs'
          }`}
        >
          <div className={`text-xs ${isDarkMode ? 'text-[#88929B]' : 'text-slate-500'}`}>Đã Hết Hạn / Tạm Dừng</div>
          <div className={`text-2xl font-bold font-mono ${isDarkMode ? 'text-amber-400' : 'text-amber-600'}`}>
            {stats.expiredVouchers + stats.pausedVouchers} Mã
          </div>
          <div className={`text-[11px] ${isDarkMode ? 'text-[#88929B]' : 'text-slate-400'}`}>
            {stats.expiredVouchers} hết hạn • {stats.pausedVouchers} tạm dừng
          </div>
        </div>
      </div>

      {/* Filter Bar */}
      <div
        className={`flex flex-col sm:flex-row items-stretch sm:items-center justify-between gap-3 p-3 rounded-lg border transition-colors ${
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200 shadow-xs'
        }`}
      >
        <div className="relative flex-1 sm:max-w-xs">
          <Search className={`w-4 h-4 absolute left-3 top-2.5 ${isDarkMode ? 'text-[#88929B]' : 'text-slate-400'}`} />
          <input
            type="text"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Tìm theo mã voucher (VD: AUTOHUB, ACC)..."
            className={`w-full pl-9 pr-3 py-1.5 rounded-md text-xs border outline-none uppercase font-mono transition-colors ${
              isDarkMode
                ? 'bg-[#131B2E] border-[#3E4850]/50 text-white focus:border-purple-500'
                : 'bg-slate-50 border-slate-200 text-slate-800 focus:border-purple-600'
            }`}
          />
        </div>

        <div className="flex flex-wrap items-center gap-1.5 text-xs">
          <button
            type="button"
            onClick={() => setStatusFilter('ALL')}
            className={`px-3 py-1.5 rounded-md font-semibold border transition-colors cursor-pointer ${
              statusFilter === 'ALL'
                ? 'bg-purple-600 text-white border-purple-600 shadow-xs'
                : isDarkMode
                ? 'bg-[#131B2E] text-slate-400 border-[#3E4850]/40 hover:text-white'
                : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
            }`}
          >
            Tất cả ({stats.totalVouchers})
          </button>
          <button
            type="button"
            onClick={() => setStatusFilter('ACTIVE')}
            className={`px-3 py-1.5 rounded-md font-semibold border transition-colors cursor-pointer ${
              statusFilter === 'ACTIVE'
                ? 'bg-emerald-600 text-white border-emerald-600 shadow-xs'
                : isDarkMode
                ? 'bg-[#131B2E] text-slate-400 border-[#3E4850]/40 hover:text-white'
                : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
            }`}
          >
            Đang chạy ({stats.activeVouchers})
          </button>
          <button
            type="button"
            onClick={() => setStatusFilter('PAUSED')}
            className={`px-3 py-1.5 rounded-md font-semibold border transition-colors cursor-pointer ${
              statusFilter === 'PAUSED'
                ? 'bg-amber-600 text-white border-amber-600 shadow-xs'
                : isDarkMode
                ? 'bg-[#131B2E] text-slate-400 border-[#3E4850]/40 hover:text-white'
                : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
            }`}
          >
            Tạm dừng ({stats.pausedVouchers})
          </button>
          <button
            type="button"
            onClick={() => setStatusFilter('EXPIRED')}
            className={`px-3 py-1.5 rounded-md font-semibold border transition-colors cursor-pointer ${
              statusFilter === 'EXPIRED'
                ? 'bg-rose-600 text-white border-rose-600 shadow-xs'
                : isDarkMode
                ? 'bg-[#131B2E] text-slate-400 border-[#3E4850]/40 hover:text-white'
                : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
            }`}
          >
            Đã hết hạn ({stats.expiredVouchers})
          </button>
        </div>
      </div>

      {/* Loading / Error / Empty / Table */}
      {loading ? (
        <div
          className={`p-8 rounded-xl border space-y-4 ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
          }`}
        >
          <div className="flex justify-between items-center pb-2 border-b border-dashed border-slate-200 dark:border-slate-800">
            <div className="h-4 w-40 bg-slate-200 dark:bg-slate-800 rounded" />
            <div className="h-4 w-20 bg-slate-200 dark:bg-slate-800 rounded" />
          </div>
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="flex items-center justify-between py-3 border-b border-slate-100 dark:border-slate-800/50">
              <div className="h-4 w-28 bg-slate-200 dark:bg-slate-800 rounded" />
              <div className="h-4 w-32 bg-slate-200 dark:bg-slate-800 rounded" />
              <div className="h-4 w-24 bg-slate-200 dark:bg-slate-800 rounded" />
              <div className="h-6 w-20 bg-slate-200 dark:bg-slate-800 rounded-full" />
              <div className="h-8 w-24 bg-slate-200 dark:bg-slate-800 rounded" />
            </div>
          ))}
        </div>
      ) : error ? (
        <div
          className={`p-8 rounded-xl border text-center space-y-4 ${
            isDarkMode ? 'bg-[#0B1326] border-red-900/40' : 'bg-white border-red-200'
          }`}
        >
          <div className="w-12 h-12 mx-auto rounded-full bg-red-100 dark:bg-red-950/50 flex items-center justify-center text-red-600 dark:text-red-400">
            <AlertCircle className="w-6 h-6" />
          </div>
          <div>
            <h3 className="text-base font-bold text-red-600 dark:text-red-400">Không thể tải dữ liệu voucher</h3>
            <p className="text-xs text-slate-500 dark:text-slate-400 mt-1 max-w-md mx-auto">{error}</p>
          </div>
          <button
            type="button"
            onClick={handleRefresh}
            className="px-4 py-2 bg-purple-600 hover:bg-purple-700 text-white text-xs font-semibold rounded-lg shadow-sm transition-colors cursor-pointer inline-flex items-center gap-1.5"
          >
            <RefreshCw className="w-3.5 h-3.5" />
            <span>Thử lại</span>
          </button>
        </div>
      ) : (vouchers ?? []).length === 0 ? (
        <div
          className={`p-12 rounded-xl border text-center space-y-3 ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40' : 'bg-white border-slate-200'
          }`}
        >
          <div className="w-12 h-12 mx-auto rounded-full bg-slate-100 dark:bg-slate-800/60 flex items-center justify-center text-slate-400">
            <Inbox className="w-6 h-6" />
          </div>
          <h3 className={`text-sm font-semibold ${isDarkMode ? 'text-white' : 'text-slate-800'}`}>
            Không có mã voucher nào phù hợp
          </h3>
          <p className="text-xs text-slate-500 dark:text-slate-400 max-w-sm mx-auto">
            Không tìm thấy chương trình ưu đãi nào với bộ lọc hiện tại. Nhấn "Tạo Mã Voucher Mới" để bắt đầu chiến dịch khuyến mãi mới!
          </p>
        </div>
      ) : (
        <div
          className={`rounded-xl border overflow-hidden transition-colors ${
            isDarkMode ? 'bg-[#0B1326] border-[#3E4850]/40 shadow-lg' : 'bg-white border-slate-200 shadow-sm'
          }`}
        >
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead
                className={`font-mono uppercase text-[11px] border-b ${
                  isDarkMode ? 'bg-[#131B2E] text-[#88929B] border-[#3E4850]/40' : 'bg-slate-50/80 text-slate-500 border-slate-200'
                }`}
              >
                <tr>
                  <th className="py-3 px-4">Mã Voucher</th>
                  <th className="py-3 px-4">Mức Giảm</th>
                  <th className="py-3 px-4 text-right">Giảm Tối Đa</th>
                  <th className="py-3 px-4 font-mono">Hạn Sử Dụng</th>
                  <th className="py-3 px-4 text-center">Trạng Thái</th>
                  <th className="py-3 px-4 text-center">Kích Hoạt</th>
                  <th className="py-3 px-4 text-center">Thao Tác</th>
                </tr>
              </thead>
              <tbody className={`divide-y font-sans ${isDarkMode ? 'divide-[#3E4850]/30' : 'divide-slate-100'}`}>
                {(vouchers ?? []).map((v) => {
                  const usedOrders = v.usedOrderCount ?? 0;
                  return (
                    <tr
                      key={v.id}
                      className={`transition-colors ${isDarkMode ? 'hover:bg-[#131B2E]/60' : 'hover:bg-slate-50/80'}`}
                    >
                      <td className="py-3 px-4">
                        <div className="font-mono font-bold text-sm text-purple-600 dark:text-purple-400">
                          {v.code}
                        </div>
                        {usedOrders > 0 && (
                          <span className="text-[10px] font-mono text-slate-400">
                            Đã dùng: {usedOrders} đơn hàng
                          </span>
                        )}
                      </td>
                      <td className="py-3 px-4 font-medium">
                        {v.discountPercent ? `Giảm ${v.discountPercent}%` : 'Giảm trực tiếp'}
                      </td>
                      <td className={`py-3 px-4 font-mono font-bold text-right ${isDarkMode ? 'text-white' : 'text-slate-900'}`}>
                        {v.maxDiscountAmount != null
                          ? `${Number(v.maxDiscountAmount).toLocaleString('vi-VN')} ₫`
                          : 'Không giới hạn'}
                      </td>
                      <td className={`py-3 px-4 font-mono text-[11px] ${isDarkMode ? 'text-[#88929B]' : 'text-slate-400'}`}>
                        {v.expiryDate || 'Vô thời hạn'}
                      </td>
                      <td className="py-3 px-4 text-center font-mono text-[11px]">
                        <span
                          className={`px-2.5 py-0.5 rounded-full font-bold inline-block ${
                            v.statusText === 'Đang chạy'
                              ? 'bg-emerald-500/15 text-emerald-500 border border-emerald-500/30'
                              : v.statusText === 'Tạm dừng'
                              ? 'bg-amber-500/15 text-amber-500 border border-amber-500/30'
                              : 'bg-rose-500/15 text-rose-500 border border-rose-500/30'
                          }`}
                        >
                          {v.statusText}
                        </span>
                      </td>
                      <td className="py-3 px-4 text-center">
                        {v.expired ? (
                          <button
                            type="button"
                            onClick={() => openEditModal(v)}
                            title="Mã đã hết hạn — Bấm để gia hạn ngày sử dụng"
                            className="px-2 py-1 rounded-lg border border-rose-500/30 bg-rose-500/10 text-rose-500 text-[10px] font-bold hover:bg-rose-500/20 cursor-pointer"
                          >
                            Gia hạn
                          </button>
                        ) : (
                          <button
                            type="button"
                            onClick={() => handleToggleStatus(v)}
                            title={v.active ? 'Nhấn để tạm dừng' : 'Nhấn để kích hoạt'}
                            className={`p-1.5 rounded-lg border transition-colors cursor-pointer inline-flex items-center gap-1 ${
                              v.active
                                ? 'bg-emerald-500/10 text-emerald-500 border-emerald-500/30 hover:bg-emerald-500/20'
                                : 'bg-slate-500/10 text-slate-400 border-slate-500/30 hover:bg-slate-500/20'
                            }`}
                          >
                            <Power className="w-3.5 h-3.5" />
                            <span className="text-[10px] font-bold">{v.active ? 'Bật' : 'Tắt'}</span>
                          </button>
                        )}
                      </td>
                      <td className="py-3 px-4 text-center">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => openEditModal(v)}
                            className={`p-1.5 rounded-lg border transition-colors cursor-pointer ${
                              isDarkMode
                                ? 'bg-blue-950/20 hover:bg-blue-950/40 text-blue-400 border-blue-800/40'
                                : 'bg-blue-50 hover:bg-blue-100 text-blue-600 border-blue-200'
                            }`}
                            title="Chỉnh sửa / gia hạn voucher"
                          >
                            <Edit className="w-3.5 h-3.5" />
                          </button>

                          <button
                            type="button"
                            onClick={() => handleDelete(v)}
                            className={`p-1.5 rounded-lg border transition-colors cursor-pointer ${
                              usedOrders > 0
                                ? 'opacity-50 border-slate-500/30 text-slate-400 hover:bg-slate-500/10'
                                : isDarkMode
                                ? 'bg-red-950/20 hover:bg-red-950/40 text-red-400 border-red-800/40'
                                : 'bg-red-50 hover:bg-red-100 text-red-600 border-red-200'
                            }`}
                            title={
                              usedOrders > 0
                                ? `Đã có ${usedOrders} đơn hàng sử dụng mã này (chỉ nên Tạm dừng)`
                                : 'Xóa voucher'
                            }
                          >
                            <Trash2 className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          <AdminPagination
            currentPage={page}
            pageSize={pageSize}
            totalElements={totalElements}
            totalPages={totalPages}
            onPageChange={handlePageChange}
            onPageSizeChange={handlePageSizeChange}
            isLoading={loading}
          />
        </div>
      )}

      {/* Modal: Tạo / Sửa Mã Voucher */}
      {showModal && (
        <div className="fixed inset-0 z-50 overflow-y-auto bg-black/50 flex items-center justify-center p-4">
          <div
            className={`w-full max-w-md rounded-xl border p-6 shadow-2xl transition-all ${
              isDarkMode ? 'bg-[#0B1326] text-white border-[#3E4850]/50' : 'bg-white text-slate-900 border-slate-200'
            }`}
          >
            <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-slate-800">
              <h3 className="text-base font-bold flex items-center gap-2">
                {editingVoucher ? (
                  <>
                    <Edit className="w-5 h-5 text-blue-500" />
                    <span>Chỉnh Sửa Voucher ({editingVoucher.code})</span>
                  </>
                ) : (
                  <>
                    <Plus className="w-5 h-5 text-purple-500" />
                    <span>Tạo Mã Giảm Giá (Voucher) Mới</span>
                  </>
                )}
              </h3>
              <button
                type="button"
                onClick={() => setShowModal(false)}
                className="text-slate-400 hover:text-slate-600 dark:hover:text-white cursor-pointer"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <form onSubmit={handleSaveSubmit} className="space-y-4 pt-4 text-xs">
              {modalError && (
                <div className="p-3 rounded-lg bg-rose-500/10 border border-rose-500/30 text-rose-500 text-xs">
                  {modalError}
                </div>
              )}

              <div>
                <label className="block font-semibold mb-1">Mã Voucher (In hoa, không dấu) (*)</label>
                <input
                  type="text"
                  required
                  disabled={!!editingVoucher}
                  placeholder="Ví dụ: AUTOHUB2026, ACC500K..."
                  value={formCode}
                  onChange={(e) => setFormCode(e.target.value.toUpperCase())}
                  className={`w-full p-2.5 rounded-lg border outline-none font-mono uppercase disabled:opacity-60 ${
                    isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50 text-white' : 'bg-slate-50 border-slate-300'
                  }`}
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="block font-semibold mb-1">Phần trăm giảm (%) (*)</label>
                  <input
                    type="number"
                    min="1"
                    max="100"
                    step="0.5"
                    required
                    value={formDiscountPercent}
                    onChange={(e) => setFormDiscountPercent(e.target.value)}
                    className={`w-full p-2.5 rounded-lg border outline-none font-mono ${
                      isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50 text-white' : 'bg-slate-50 border-slate-300'
                    }`}
                  />
                </div>

                <div>
                  <label className="block font-semibold mb-1">Giảm tối đa (VNĐ) (*)</label>
                  <input
                    type="number"
                    min="1000"
                    step="10000"
                    required
                    placeholder="VD: 500000"
                    value={formMaxDiscount}
                    onChange={(e) => setFormMaxDiscount(e.target.value)}
                    className={`w-full p-2.5 rounded-lg border outline-none font-mono ${
                      isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50 text-white' : 'bg-slate-50 border-slate-300'
                    }`}
                  />
                  <span className="text-[10px] text-slate-400 mt-0.5 block">
                    {formMaxDiscount.trim() && Number(formMaxDiscount) > 0
                      ? `${Number(formMaxDiscount).toLocaleString('vi-VN')} ₫`
                      : 'Nhập số tiền > 0 ₫'}
                  </span>
                </div>
              </div>

              <div>
                <label className="block font-semibold mb-1">Ngày hết hạn (*)</label>
                <input
                  type="date"
                  required
                  min={todayIso}
                  value={formExpiryDate}
                  onChange={(e) => setFormExpiryDate(e.target.value)}
                  className={`w-full p-2.5 rounded-lg border outline-none font-mono ${
                    isDarkMode ? 'bg-[#131B2E] border-[#3E4850]/50 text-white' : 'bg-slate-50 border-slate-300'
                  }`}
                />
              </div>

              <label className="flex items-center gap-2 cursor-pointer select-none pt-1">
                <input
                  type="checkbox"
                  checked={formActive}
                  onChange={(e) => setFormActive(e.target.checked)}
                  className="rounded border-slate-300 text-purple-600 focus:ring-purple-500"
                />
                <span className="font-medium">Kích hoạt cho phép khách hàng sử dụng</span>
              </label>

              <div className="flex justify-end gap-2 pt-3 border-t border-slate-200 dark:border-slate-800">
                <button
                  type="button"
                  onClick={() => setShowModal(false)}
                  className="px-4 py-2 rounded-lg border border-slate-300 text-slate-700 dark:border-slate-700 dark:text-slate-300 hover:bg-slate-100 dark:hover:bg-slate-800 font-semibold cursor-pointer"
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  disabled={submitting}
                  className="px-4 py-2 rounded-lg bg-purple-600 hover:bg-purple-700 text-white font-semibold flex items-center gap-1.5 cursor-pointer disabled:opacity-50"
                >
                  {submitting && <RefreshCw className="w-3.5 h-3.5 animate-spin" />}
                  <span>{editingVoucher ? 'Lưu Thay Đổi' : 'Tạo Voucher'}</span>
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
};

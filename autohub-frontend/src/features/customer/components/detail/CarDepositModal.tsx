import React, { useState, useEffect } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import {
  CreditCard,
  X,
  Clock,
  ShieldCheck,
  AlertCircle,
  Building,
  User,
  Phone,
  Lock,
  ArrowRight,
  CheckCircle2,
  CalendarCheck,
  Copy,
  Check,
  RotateCw,
  RefreshCw,
} from 'lucide-react';
import { useAuthStore } from '@/store/useAuthStore';
import { calculateTestPaymentAmount, getRemainingSeconds } from '@/lib/utils';
import { depositService } from '@/features/customer/services/deposit.service';
import type { CarDepositItem } from '@/features/customer/types/car-deposit.types';

export interface CarDepositModalProps {
  isOpen: boolean;
  onClose: () => void;
  variantId?: number | string;
  carName?: string;
  trimName?: string;
  colorName?: string;
  depositAmount?: number;
}

export const CarDepositModal: React.FC<CarDepositModalProps> = ({
  isOpen,
  onClose,
  variantId,
  carName = 'AutoHub GT-e',
  trimName = 'GT-e Performance',
  colorName = 'Xanh Công Nghệ Hyper Tech Blue',
  depositAmount = 20000000,
}) => {
  const navigate = useNavigate();
  const { user, isAuthenticated } = useAuthStore();

  const [fullName, setFullName] = useState('');
  const [phoneNumber, setPhoneNumber] = useState('');
  const [identityCard, setIdentityCard] = useState('');
  const [showroom, setShowroom] = useState('');
  const [isAgreed, setIsAgreed] = useState(true);

  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [isCheckingStatus, setIsCheckingStatus] = useState(false);
  const [isConfirming, setIsConfirming] = useState(false);
  const [paymentPendingMsg, setPaymentPendingMsg] = useState<string | null>(null);

  // Flow states: 1. Form -> 2. Pending Payment (QR 15p) -> 3. Paid Success (72h)
  const [currentDeposit, setCurrentDeposit] = useState<CarDepositItem | null>(null);
  const [isPendingPayment, setIsPendingPayment] = useState(false);
  const [depositSuccess, setDepositSuccess] = useState(false);

  // 15-minute reservation timer synced to server paymentDeadline once created
  const [remainingSeconds, setRemainingSeconds] = useState(14 * 60 + 59);
  const [nowMs, setNowMs] = useState<number>(() => Date.now());
  const [copiedField, setCopiedField] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen) {
      setIsPendingPayment(false);
      setDepositSuccess(false);
      setCurrentDeposit(null);
      setPaymentPendingMsg(null);
      setErrorMessage(null);
      setRemainingSeconds(14 * 60 + 59);
      setFullName('');
      setPhoneNumber('');
      setIdentityCard('');
      setShowroom('');
      return;
    }
    setNowMs(Date.now());
    const interval = setInterval(() => {
      setRemainingSeconds((prev) => (prev > 0 ? prev - 1 : 0));
      setNowMs(Date.now());
    }, 1000);
    return () => clearInterval(interval);
  }, [isOpen]);

  const pendingRemainingSeconds =
    isPendingPayment && currentDeposit
      ? getRemainingSeconds(
          currentDeposit.paymentDeadline || currentDeposit.expireAt,
          nowMs,
          currentDeposit.createdAt,
          15 * 60
        )
      : remainingSeconds;

  const formatTimer = (totalSecs: number) => {
    const mins = Math.floor(totalSecs / 60);
    const secs = totalSecs % 60;
    return `${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}`;
  };

  const copyToClipboard = (text: string, field: string) => {
    navigator.clipboard.writeText(text);
    setCopiedField(field);
    setTimeout(() => setCopiedField(null), 2000);
  };

  // Auto-polling trạng thái thanh toán từ webhook SePay
  useEffect(() => {
    if (!isOpen || !isPendingPayment || !currentDeposit?.id) return;
    const interval = setInterval(async () => {
      try {
        const res = await depositService.getDepositStatus(currentDeposit.id);
        if (res?.isPaid) {
          setIsPendingPayment(false);
          setDepositSuccess(true);
        }
      } catch {
        // giữ nhịp polling
      }
    }, 2500);
    return () => clearInterval(interval);
  }, [isOpen, isPendingPayment, currentDeposit?.id]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  // Bước 1: Khởi tạo phiếu cọc xe (Trạng thái PENDING_PAYMENT - 15 phút)
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!isAuthenticated) {
      setErrorMessage('Quý khách cần đăng nhập để thực hiện đặt cọc xe.');
      return;
    }

    if (!fullName.trim()) {
      setErrorMessage('Vui lòng nhập họ và tên người đứng tên cọc.');
      return;
    }

    if (!/^(0[3|5|7|8|9])+([0-9]{8})$/.test(phoneNumber.replace(/\s/g, ''))) {
      setErrorMessage('Số điện thoại không hợp lệ (yêu cầu 10 chữ số).');
      return;
    }

    // CCCD 12 số theo quy chế BR01
    if (!/^[0-9]{12}$/.test(identityCard.trim())) {
      setErrorMessage('Số Căn cước công dân (CCCD) phải bao gồm đúng 12 chữ số theo quy chế BR01.');
      return;
    }

    if (!showroom.trim()) {
      setErrorMessage('Vui lòng chọn showroom nhận bàn giao xe.');
      return;
    }

    if (!isAgreed) {
      setErrorMessage('Quý khách vui lòng đồng ý với điều khoản giữ xe trong 72 giờ.');
      return;
    }

    setIsSubmitting(true);

    try {
      const created = await depositService.createDeposit({
        customerId: user?.id,
        phienBanId: variantId ? Number(variantId) : undefined,
        soCCCD: identityCard.trim(),
        hoTen: fullName.trim(),
        soDienThoai: phoneNumber.trim(),
        showroom: showroom,
        mauSac: colorName || undefined,
        soTienCoc: depositAmount,
      });

      if (created) {
        setNowMs(Date.now());
        setCurrentDeposit(created);
        setIsPendingPayment(true);
      } else {
        // Fallback giả lập offline
        const mockItem: CarDepositItem = {
          id: Date.now(),
          depositCode: `#DEP-GTE-2026-${Math.floor(1000 + Math.random() * 9000)}`,
          carModelName: carName,
          carVariant: trimName,
          exteriorColor: colorName,
          colorHex: '#0EA5E9',
          carImageUrl: 'https://images.unsplash.com/photo-1617788138017-80ad40651399?w=1200',
          depositAmount: depositAmount,
          identityCardNumber: identityCard.trim(),
          customerName: fullName.trim(),
          customerPhone: phoneNumber.trim(),
          showroomName: showroom,
          showroomAddress: showroom,
          status: 'PENDING_PAYMENT',
          createdAt: new Date().toISOString(),
        };
        setCurrentDeposit(mockItem);
        setIsPendingPayment(true);
      }
    } catch {
      setErrorMessage('Có lỗi xảy ra khi tạo phiếu đặt cọc. Vui lòng thử lại!');
    } finally {
      setIsSubmitting(false);
    }
  };

  // Bước 2: Kiểm tra trạng thái thanh toán từ DB (chỉ đọc qua GET, không tự ghi PAID)
  const handleCheckPaymentStatus = async () => {
    if (!currentDeposit) return;
    setIsCheckingStatus(true);
    setPaymentPendingMsg(null);
    try {
      const statusRes = await depositService.getDepositStatus(currentDeposit.id);
      if (statusRes?.isPaid || statusRes?.status === 'PAID') {
        setIsPendingPayment(false);
        setDepositSuccess(true);
      } else {
        setPaymentPendingMsg(
          'Hệ thống chưa ghi nhận giao dịch chuyển khoản. Vui lòng chờ 10–30 giây sau khi chuyển hoặc kiểm tra lại nội dung chuyển khoản.'
        );
      }
    } catch {
      setPaymentPendingMsg('Không thể kiểm tra trạng thái thanh toán lúc này. Vui lòng thử lại sau.');
    } finally {
      setIsCheckingStatus(false);
    }
  };

  const handleManualConfirm = async () => {
    if (!currentDeposit) return;
    setIsConfirming(true);
    setPaymentPendingMsg(null);
    try {
      const ok = await depositService.confirmPayment(currentDeposit.depositCode);
      if (ok) {
        setIsPendingPayment(false);
        setDepositSuccess(true);
      } else {
        setPaymentPendingMsg('Không thể xác nhận giao dịch lúc này. Vui lòng kiểm tra lại kết nối.');
      }
    } catch {
      setPaymentPendingMsg('Lỗi kết nối khi xác nhận giao dịch.');
    } finally {
      setIsConfirming(false);
    }
  };

  const depositCode = currentDeposit?.depositCode || `#DEP-GTE-2026-${Math.floor(1000 + Math.random() * 9000)}`;
  const transferContent = currentDeposit?.transferContent || `AH DEP ${depositCode.replace('#', '')}`;
  const bankAccount = currentDeposit?.bankAccountNumber || '962470372816614';
  const bankBrand = currentDeposit?.bankBrandName || 'BIDV';
  const bankAccountName = currentDeposit?.bankAccountName || 'NGUYEN VAN TRONG';
  const testAmount = currentDeposit?.testPaymentAmount || calculateTestPaymentAmount(depositAmount, true);
  const qrImageUrl = currentDeposit?.qrImageUrl || `https://img.vietqr.io/image/bidv-962470372816614-compact2.png?amount=${testAmount}&addInfo=${encodeURIComponent(
    transferContent
  )}&accountName=NGUYEN%20VAN%20TRONG`;

  return createPortal(
    <div
      role="dialog"
      aria-modal="true"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/45"
    >
      <div className="w-full max-w-xl rounded-xl bg-[var(--surface)] border border-[var(--line)] p-6 sm:p-8 shadow-xl relative overflow-hidden max-h-[90vh] overflow-y-auto">
        {/* Top Cobalt Accent Bar */}
        <div className="absolute top-0 left-0 right-0 h-1 bg-[var(--accent)]" />

        {/* 1. Header Modal */}
        <div className="flex items-start justify-between pb-4 border-b border-surface-highlight gap-4">
          <div className="space-y-1">
            <div className="flex items-center gap-2">
              <CreditCard className="w-5 h-5 text-accent-primary" />
              <h2 className="text-xl font-bold text-text-primary tracking-tight">
                Đặt cọc giữ xe trực tuyến {carName}
              </h2>
            </div>
            <p className="text-xs text-text-muted leading-relaxed">
              Bảo lưu số thứ tự ưu tiên giao xe và giữ suất số khung trong 72 giờ.
            </p>
          </div>

          <button
            type="button"
            onClick={onClose}
            className="w-8 h-8 rounded-lg bg-surface-elevated text-text-secondary hover:text-text-primary flex items-center justify-center cursor-pointer transition-colors shrink-0"
            aria-label="Đóng modal"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* TRƯỜNG HỢP 1: CHƯA ĐĂNG NHẬP -> YÊU CẦU ĐĂNG NHẬP */}
        {!isAuthenticated ? (
          <div className="py-8 px-4 text-center space-y-5">
            <div className="w-16 h-16 mx-auto rounded-full bg-[var(--accent-soft)] border border-[var(--accent)]/25 flex items-center justify-center text-[var(--accent)]">
              <Lock className="w-8 h-8" />
            </div>

            <div className="space-y-2">
              <h3 className="text-lg font-bold text-text-primary">Yêu cầu đăng nhập tài khoản</h3>
              <p className="text-xs sm:text-sm text-text-muted max-w-md mx-auto leading-relaxed">
                Để bảo vệ quyền lợi pháp lý và xác lập phiếu cọc giữ chỗ 72h theo đúng quy chế BR01, quý khách vui lòng đăng nhập tài khoản trước khi đặt cọc xe.
              </p>
            </div>

            <div className="p-3.5 rounded-lg bg-surface-elevated/80 border border-surface-highlight text-left max-w-md mx-auto space-y-1.5 text-xs text-text-secondary">
              <div className="flex items-center gap-2 text-accent-primary font-semibold">
                <ShieldCheck className="w-4 h-4" />
                <span>Quyền lợi chủ xe khi đăng nhập:</span>
              </div>
              <ul className="list-disc list-inside space-y-1 text-[11px] text-text-muted">
                <li>Tự động đối soát CCCD và lưu trữ hợp đồng cọc điện tử.</li>
                <li>Theo dõi tiến độ bàn giao số khung VIN trên cổng portal.</li>
                <li>Hưởng chính sách cam kết hoàn cọc 100% trong 72 giờ.</li>
              </ul>
            </div>

            <div className="flex flex-col sm:flex-row items-center justify-center gap-3 pt-3">
              <button
                type="button"
                onClick={onClose}
                className="w-full sm:w-auto px-5 py-2.5 rounded-lg bg-surface-elevated border border-surface-highlight text-xs font-semibold text-text-secondary hover:text-text-primary transition-colors cursor-pointer"
              >
                Để sau
              </button>
              <button
                type="button"
                onClick={() => {
                  onClose();
                  navigate(`/auth/login?redirect=${encodeURIComponent(window.location.pathname)}`);
                }}
                className="w-full sm:w-auto px-6 py-2.5 rounded-lg bg-accent-action hover:bg-accent-primary text-accent-contrast font-bold text-xs uppercase tracking-wider flex items-center justify-center gap-2 transition-all shadow-lg cursor-pointer"
              >
                <span>ĐĂNG NHẬP ĐỂ ĐẶT CỌC</span>
                <ArrowRight className="w-4 h-4" />
              </button>
            </div>
          </div>
        ) : isPendingPayment ? (
          /* TRƯỜNG HỢP 2: BƯỚC THANH TOÁN QR (PENDING_PAYMENT - 15 PHÚT) */
          <div className="py-4 space-y-4 text-left">
            <div className="flex items-center justify-between p-3 rounded-lg bg-[var(--accent-soft)] border border-[var(--accent)]/25">
              <div className="flex items-center gap-2 text-xs font-semibold text-[var(--accent)]">
                <Clock className="w-4 h-4" />
                <span>Thời hạn giữ suất thanh toán (15 phút):</span>
              </div>
              <span className="font-mono font-bold text-sm tabular-nums text-[var(--accent)]">{formatTimer(pendingRemainingSeconds)}</span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 items-center">
              {/* VietQR Code */}
              <div className="p-3 rounded-xl bg-[var(--surface-subtle)] border border-[var(--line)] text-center space-y-2">
                <img
                  src={qrImageUrl}
                  alt="Mã QR thanh toán cọc xe AutoHub"
                  className="w-44 h-44 mx-auto object-contain rounded-lg border border-[var(--line)] bg-white p-1"
                />
                <div className="space-y-1">
                  <span className="text-xs text-[var(--text-muted)] block">Mở app Ngân hàng hoặc MoMo quét mã QR</span>
                  <div className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-[var(--accent-soft)] border border-[var(--accent)]/20 text-xs font-medium tabular-nums text-[var(--accent)]">
                    <span>Mã test: {testAmount.toLocaleString('vi-VN')} ₫</span>
                  </div>
                </div>
              </div>

              {/* Thông tin chuyển khoản */}
              <div className="space-y-2 text-xs">
                <div className="p-2.5 rounded-lg bg-[var(--surface-subtle)] border border-[var(--line)] space-y-0.5">
                  <span className="text-xs text-[var(--text-muted)] block">Ngân hàng thụ hưởng</span>
                  <span className="font-semibold text-[var(--text)]">{bankBrand} - {bankAccountName}</span>
                </div>

                <div className="p-2.5 rounded-lg bg-[var(--surface-subtle)] border border-[var(--line)] flex items-center justify-between">
                  <div>
                    <span className="text-xs text-[var(--text-muted)] block">Số tài khoản (SePay VietQR)</span>
                    <span className="font-mono font-bold text-sm tabular-nums text-[var(--text)]">{bankAccount}</span>
                  </div>
                  <button
                    type="button"
                    onClick={() => copyToClipboard(bankAccount, 'stk')}
                    className="p-1 rounded text-[var(--text-muted)] hover:text-[var(--text)] transition-colors cursor-pointer"
                  >
                    {copiedField === 'stk' ? <Check className="w-4 h-4 text-emerald-600" /> : <Copy className="w-4 h-4" />}
                  </button>
                </div>

                <div className="p-2.5 rounded-lg bg-[var(--surface-subtle)] border border-[var(--line)] flex items-center justify-between">
                  <div className="truncate pr-2">
                    <span className="text-xs text-[var(--text-muted)] block">Nội dung chuyển khoản</span>
                    <span className="font-mono font-bold text-xs text-[var(--accent)] truncate block">{transferContent}</span>
                  </div>
                  <button
                    type="button"
                    onClick={() => copyToClipboard(transferContent, 'content')}
                    className="p-1 rounded text-[var(--text-muted)] hover:text-[var(--text)] transition-colors cursor-pointer shrink-0"
                  >
                    {copiedField === 'content' ? <Check className="w-4 h-4 text-emerald-600" /> : <Copy className="w-4 h-4" />}
                  </button>
                </div>

                <div className="p-2.5 rounded-lg bg-[var(--surface-subtle)] border border-[var(--line)] flex items-center justify-between">
                  <div>
                    <span className="text-xs text-[var(--text-muted)] block">Số tiền cọc pháp lý</span>
                    <span className="font-bold text-sm tabular-nums text-emerald-700">{depositAmount.toLocaleString('vi-VN')} VNĐ</span>
                  </div>
                  <div className="text-right">
                    <span className="text-xs text-[var(--accent)] block">Tiền quét mã test</span>
                    <span className="font-bold text-xs tabular-nums text-[var(--accent)]">{testAmount.toLocaleString('vi-VN')} VNĐ</span>
                  </div>
                </div>
              </div>
            </div>

            {paymentPendingMsg && (
              <div className="p-3.5 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-900 space-y-2.5">
                <div className="flex items-start gap-2">
                  <AlertCircle className="w-4 h-4 text-amber-700 shrink-0 mt-0.5" />
                  <span className="leading-relaxed">{paymentPendingMsg}</span>
                </div>
                {import.meta.env.DEV && (
                  <button
                    type="button"
                    onClick={handleManualConfirm}
                    disabled={isConfirming}
                    className="w-full py-2.5 px-4 rounded-md bg-amber-600 hover:bg-amber-700 text-white font-bold text-xs flex items-center justify-center gap-2 shadow-sm transition-colors cursor-pointer disabled:opacity-50"
                  >
                    {isConfirming ? (
                      <>
                        <RotateCw className="w-4 h-4 animate-spin" />
                        <span>Đang kích hoạt thử nghiệm...</span>
                      </>
                    ) : (
                      <>
                        <CheckCircle2 className="w-4 h-4" />
                        <span>[DEV Sandbox] Giả lập thanh toán thành công</span>
                      </>
                    )}
                  </button>
                )}
              </div>
            )}

            <div className="p-3 rounded-lg bg-surface-elevated/70 border border-surface-highlight text-[11px] text-text-muted flex items-start gap-2">
              <ShieldCheck className="w-4 h-4 text-accent-primary shrink-0 mt-0.5" />
              <span>Hệ thống tự động kiểm tra giao dịch sau mỗi 2.5 giây qua cổng SePay. Sau khi chuyển tiền, bạn có thể chờ hệ thống tự nhận diện hoặc bấm nút bên dưới để kiểm tra ngay.</span>
            </div>

            <div className="flex flex-col sm:flex-row items-center gap-3 pt-2 border-t border-surface-highlight">
              <button
                type="button"
                onClick={handleCheckPaymentStatus}
                disabled={isCheckingStatus}
                className="w-full sm:flex-1 py-3 px-5 rounded-lg bg-accent-action hover:bg-accent-primary text-accent-contrast font-bold text-xs uppercase flex items-center justify-center gap-2 shadow-lg transition-all cursor-pointer disabled:opacity-50"
              >
                {isCheckingStatus ? (
                  <>
                    <RotateCw className="w-4 h-4 animate-spin" />
                    <span>Đang kiểm tra giao dịch...</span>
                  </>
                ) : (
                  <>
                    <RefreshCw className="w-4 h-4" />
                    <span>KIỂM TRA TRẠNG THÁI THANH TOÁN</span>
                  </>
                )}
              </button>

              <button
                type="button"
                onClick={onClose}
                className="w-full sm:w-auto py-3 px-5 rounded-lg bg-surface-elevated hover:bg-surface-interactive border border-surface-highlight text-xs font-semibold text-text-secondary hover:text-text-primary transition-colors cursor-pointer"
              >
                Để sau
              </button>
            </div>
          </div>
        ) : depositSuccess ? (
          /* TRƯỜNG HỢP 3: ĐÃ ĐẶT CỌC THÀNH CÔNG VÀ KÍCH HOẠT 72H */
          <div className="py-6 space-y-5 text-center">
            <div className="w-16 h-16 mx-auto rounded-full bg-emerald-50 border border-emerald-200 flex items-center justify-center text-emerald-600">
              <CheckCircle2 className="w-8 h-8" />
            </div>

            <div className="space-y-1">
              <h3 className="text-xl font-bold text-[var(--text)]">Đặt cọc xe thành công!</h3>
              <p className="text-xs text-[var(--text-2)]">
                Hệ thống đã xác nhận phiếu đặt cọc và kích hoạt bảo lưu số khung xe trong 72 giờ.
              </p>
            </div>

            {/* Receipt Summary Card */}
            <div className="p-4 rounded-xl bg-[var(--surface-subtle)] border border-[var(--line)] text-left space-y-3">
              <div className="flex items-center justify-between pb-2.5 border-b border-[var(--line)] text-xs">
                <span className="text-[var(--text-muted)] text-xs">Mã phiếu cọc</span>
                <span className="font-mono font-bold text-[var(--accent)]">{depositCode}</span>
              </div>

              <div className="grid grid-cols-2 gap-2.5 text-xs">
                <div>
                  <span className="text-xs text-[var(--text-muted)] block">Xe đặt cọc</span>
                  <span className="font-semibold text-[var(--text)]">{carName} - {trimName}</span>
                </div>
                <div>
                  <span className="text-xs text-[var(--text-muted)] block">Màu ngoại thất</span>
                  <span className="font-semibold text-[var(--accent)]">{colorName}</span>
                </div>
                <div>
                  <span className="text-xs text-[var(--text-muted)] block">Tiền cọc đã xác nhận</span>
                  <span className="font-bold tabular-nums text-emerald-700">{depositAmount.toLocaleString('vi-VN')} VNĐ</span>
                </div>
                <div>
                  <span className="text-xs text-[var(--text-muted)] block">Showroom nhận xe</span>
                  <span className="font-semibold text-[var(--text)] truncate block">{showroom}</span>
                </div>
              </div>

              <div className="flex items-center gap-2 text-xs text-amber-800 bg-amber-50 border border-amber-200 p-2.5 rounded-lg">
                <CalendarCheck className="w-4 h-4 text-amber-700 shrink-0" />
                <span>Suất giữ xe có hiệu lực trong <strong>72 giờ</strong>. Chuyên viên tư vấn AutoHub sẽ liên hệ trong 30 phút để bàn giao hợp đồng.</span>
              </div>
            </div>

            <div className="flex flex-col sm:flex-row items-center justify-center gap-3 pt-2">
              <button
                type="button"
                onClick={() => {
                  onClose();
                  navigate('/customer/deposits');
                }}
                className="w-full sm:flex-1 py-3 px-5 rounded-lg bg-accent-action hover:bg-accent-primary text-accent-contrast font-bold text-xs uppercase tracking-wider flex items-center justify-center gap-2 transition-all shadow-lg cursor-pointer"
              >
                <span>XEM PHIẾU CỌC CỦA TÔI</span>
                <ArrowRight className="w-4 h-4" />
              </button>
              <button
                type="button"
                onClick={onClose}
                className="w-full sm:w-auto py-3 px-5 rounded-lg bg-surface-elevated hover:bg-surface-interactive border border-surface-highlight text-xs font-semibold text-text-secondary hover:text-text-primary transition-colors cursor-pointer"
              >
                Đóng
              </button>
            </div>
          </div>
        ) : (
          /* TRƯỜNG HỢP 4: FORM ĐIỀN THÔNG TIN CỌC XE */
          <form onSubmit={handleSubmit} className="pt-4 space-y-4">
            {/* 2. Car Summary & Deposit Details Card */}
            <div className="p-4 rounded-lg bg-surface-elevated/70 border border-surface-highlight space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2 pb-2.5 border-b border-surface-highlight/60">
                <div className="flex items-center gap-4 text-xs">
                  <div>
                    <span className="text-[10px] font-mono text-text-muted uppercase block">PHIÊN BẢN XE</span>
                    <span className="font-bold text-text-primary">{trimName}</span>
                  </div>
                  <span className="text-border-subtle">•</span>
                  <div>
                    <span className="text-[10px] font-mono text-text-muted uppercase block">MÀU SẮC NGOẠI THẤT</span>
                    <span className="font-bold text-accent-primary">{colorName}</span>
                  </div>
                </div>

                <div className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-[var(--accent-soft)] border border-[var(--accent)]/20 text-[var(--accent)] text-xs font-semibold tabular-nums">
                  <Clock className="w-3.5 h-3.5" />
                  <span>Tạm giữ suất: {formatTimer(remainingSeconds)}</span>
                </div>
              </div>

              <div className="flex items-baseline justify-between pt-0.5">
                <div>
                  <span className="text-xs text-[var(--text-muted)] block">Mức tiền cọc cố định</span>
                  <span className="text-xs text-emerald-700 font-semibold flex items-center gap-1">
                    <ShieldCheck className="w-3.5 h-3.5" />
                    <span>Cam kết hoàn cọc 100% trong 72h (BR05)</span>
                  </span>
                </div>

                <div className="flex items-baseline gap-1">
                  <span className="text-2xl font-bold tabular-nums text-[var(--accent)]">
                    {depositAmount.toLocaleString('vi-VN')}
                  </span>
                  <span className="text-xs font-bold text-[var(--text-muted)]">VNĐ</span>
                </div>
              </div>
            </div>

            {/* Error message */}
            {errorMessage && (
              <div className="p-3 rounded-lg bg-red-50 border border-red-200 text-xs text-red-700 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 text-red-600 shrink-0" />
                <span>{errorMessage}</span>
              </div>
            )}

            {/* 3. Form Information Fields */}
            <div className="space-y-3">
              {/* Họ tên & SĐT */}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div className="space-y-1">
                  <label className="text-xs font-semibold text-text-primary">
                    HỌ VÀ TÊN NGƯỜI ĐẶT CỌC <span className="text-accent-primary">*</span>
                  </label>
                  <div className="relative flex items-center">
                    <User className="w-3.5 h-3.5 text-text-muted absolute left-3 pointer-events-none" />
                    <input
                      type="text"
                      required
                      value={fullName}
                      onChange={(e) => setFullName(e.target.value)}
                      placeholder="Nhập họ và tên theo CCCD (VD: Nguyễn Văn A)"
                      className="w-full h-10 pl-9 pr-3 bg-canvas-deep border border-surface-highlight focus:border-accent-primary rounded text-xs text-text-primary placeholder:text-[var(--text-muted)] focus:outline-none"
                    />
                  </div>
                </div>

                <div className="space-y-1">
                  <label className="text-xs font-semibold text-text-primary">
                    SỐ ĐIỆN THOẠI LIÊN HỆ <span className="text-accent-primary">*</span>
                  </label>
                  <div className="relative flex items-center">
                    <Phone className="w-3.5 h-3.5 text-text-muted absolute left-3 pointer-events-none" />
                    <input
                      type="tel"
                      required
                      value={phoneNumber}
                      onChange={(e) => setPhoneNumber(e.target.value)}
                      placeholder="Nhập số điện thoại 10 chữ số (VD: 0912345678)"
                      className="w-full h-10 pl-9 pr-3 bg-canvas-deep border border-surface-highlight focus:border-accent-primary rounded text-xs text-text-primary placeholder:text-[var(--text-muted)] font-mono focus:outline-none"
                    />
                  </div>
                </div>
              </div>

              {/* Số CCCD 12 số */}
              <div className="space-y-1">
                <label className="text-xs font-semibold text-text-primary">
                  SỐ CĂN CƯỚC CÔNG DÂN (CCCD) <span className="text-accent-primary">*</span>
                </label>
                <div className="relative flex items-center">
                  <CreditCard className="w-3.5 h-3.5 text-text-muted absolute left-3 pointer-events-none" />
                  <input
                    type="text"
                    maxLength={12}
                    required
                    value={identityCard}
                    onChange={(e) => setIdentityCard(e.target.value)}
                    placeholder="Nhập đủ 12 chữ số CCCD (VD: 001201012345)"
                    className="w-full h-10 pl-9 pr-3 bg-canvas-deep border border-surface-highlight focus:border-accent-primary rounded text-xs text-text-primary placeholder:text-[var(--text-muted)] font-mono tracking-wider focus:outline-none"
                  />
                </div>
                <p className="text-[10px] text-text-muted">
                  * Bắt buộc để đối soát pháp lý và lập hợp đồng cọc điện tử chính thức (Quy chế BR01).
                </p>
              </div>

              {/* Showroom nhận bàn giao xe */}
              <div className="space-y-1">
                <label className="text-xs font-semibold text-text-primary">
                  SHOWROOM NHẬN BÀN GIAO XE <span className="text-accent-primary">*</span>
                </label>
                <div className="relative flex items-center">
                  <Building className="w-3.5 h-3.5 text-text-muted absolute left-3 pointer-events-none" />
                  <select
                    required
                    value={showroom}
                    onChange={(e) => setShowroom(e.target.value)}
                    className={`w-full h-10 pl-9 pr-3 bg-canvas-deep border border-surface-highlight focus:border-accent-primary rounded text-xs focus:outline-none ${
                      showroom ? 'text-text-primary' : 'text-[var(--text-muted)]'
                    }`}
                  >
                    <option value="">-- Chọn showroom nhận bàn giao xe --</option>
                    <option value="Showroom Flagship Q7, TP.HCM">Showroom Flagship Q7, TP.HCM (Đại lộ Nguyễn Văn Linh)</option>
                    <option value="Showroom AutoHub Thủ Đức, TP.HCM">Showroom AutoHub Thủ Đức (Đại lộ Mai Chí Thọ)</option>
                    <option value="Showroom AutoHub Quận 1, TP.HCM">Showroom AutoHub Quận 1 (Số 2 Tôn Đức Thắng)</option>
                    <option value="Showroom AutoHub Hoàn Kiếm, Hà Nội">Showroom AutoHub Hoàn Kiếm (Lý Thường Kiệt, Hà Nội)</option>
                  </select>
                </div>
              </div>
            </div>

            {/* 4. Checkbox Cam Kết Điều Khoản 72H */}
            <div className="p-3 rounded bg-canvas-deep border border-surface-highlight">
              <label className="flex items-start gap-2.5 cursor-pointer">
                <input
                  type="checkbox"
                  required
                  checked={isAgreed}
                  onChange={(e) => setIsAgreed(e.target.checked)}
                  className="mt-0.5 w-4 h-4 rounded text-accent-action bg-canvas-deep border-surface-highlight focus:ring-accent-primary"
                />
                <span className="text-xs text-text-secondary leading-relaxed">
                  Tôi cam kết thông tin CCCD chính xác và đồng ý với điều khoản giữ xe trong 72 giờ theo quy định bảo mật pháp lý AutoHub.
                </span>
              </label>
            </div>

            {/* 5. Cụm nút thao tác */}
            <div className="flex flex-col sm:flex-row items-center gap-3 pt-2 border-t border-[var(--line)]">
              <button
                type="submit"
                disabled={isSubmitting}
                className="w-full sm:flex-1 py-3 px-5 rounded-lg bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-white font-semibold text-xs sm:text-sm flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-50"
              >
                <ShieldCheck className="w-4 h-4" />
                <span className="tabular-nums">
                  {isSubmitting
                    ? 'Đang khởi tạo phiếu cọc...'
                    : `Xác nhận đặt cọc giữ xe 72h (${depositAmount.toLocaleString('vi-VN')} đ)`}
                </span>
              </button>

              <button
                type="button"
                onClick={onClose}
                className="w-full sm:w-auto py-3 px-5 rounded-lg bg-[var(--surface)] hover:bg-[var(--surface-subtle)] border border-[var(--line)] text-xs font-medium text-[var(--text)] transition-colors cursor-pointer"
              >
                Hủy bỏ
              </button>
            </div>
          </form>
        )}
      </div>
    </div>,
    document.body
  );
};

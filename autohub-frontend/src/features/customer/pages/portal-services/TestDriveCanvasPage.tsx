import React, { useState, useEffect, useMemo, useRef } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { X, ShieldCheck, Check, Sparkles, AlertCircle, ArrowLeft } from 'lucide-react';
import { VehicleDemoCard } from '@/features/customer/components/VehicleDemoCard';
import { LocationSelector, type LocationType } from '@/features/customer/components/LocationSelector';
import { DateTimeSelector, getFirstValidBookingDateAndSlot } from '@/features/customer/components/DateTimeSelector';
import { CustomerInfoForm } from '@/features/customer/components/CustomerInfoForm';
import { useAuthStore } from '@/store/useAuthStore';
import { engagementService } from '@/features/customer/services/engagement.service';
import { carService } from '@/features/customer/services/car.service';
import { usePageTracking } from '@/hooks/usePageTracking';
import type { MockCar } from '@/types/car.types';

interface TestDriveCanvasPageProps {
  initialCar?: MockCar;
  onClose?: () => void;
}

export const TestDriveCanvasPage: React.FC<TestDriveCanvasPageProps> = ({ initialCar, onClose }) => {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { user } = useAuthStore();
  const dialogRef = useRef<HTMLDialogElement>(null);

  const carIdParam = initialCar ? String(initialCar.id) : searchParams.get('carId') || searchParams.get('variantId');

  // Real Cars from database
  const [cars, setCars] = useState<MockCar[]>(() => initialCar ? [initialCar] : []);
  const [selectedCarId, setSelectedCarId] = useState<string>(carIdParam || '1');

  // Dynamic available dates starting from valid 24h window
  const initialBooking = useMemo(() => getFirstValidBookingDateAndSlot(), []);

  const [selectedLocation, setSelectedLocation] = useState<LocationType>('SHOWROOM');
  const [selectedDate, setSelectedDate] = useState<string>(initialBooking.date);
  const [selectedSlot, setSelectedSlot] = useState<string>(initialBooking.slot);
  const [bookedSlots, setBookedSlots] = useState<string[]>([]);

  const [fullName, setFullName] = useState<string>(user?.fullName || 'Nguyễn Văn A');
  const [phoneNumber, setPhoneNumber] = useState<string>(user?.phoneNumber || '0912345678');
  const [note, setNote] = useState<string>(
    'Muốn trải nghiệm tính năng tự hành ADAS LiDAR trên cao tốc Long Thành.'
  );
  const [licenseAgreed, setLicenseAgreed] = useState<boolean>(true);

  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
  const [isSuccess, setIsSuccess] = useState<boolean>(false);

  const handleClose = () => {
    if (onClose) {
      onClose();
      return;
    }

    navigate('/cars');
  };

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    dialog.showModal();
    return () => dialog.close();
  }, []);

  // 1. Tải danh sách xe từ database
  useEffect(() => {
    let isMounted = true;
    carService
      .getAllCars()
      .then((list) => {
        if (isMounted && list && list.length > 0) {
          if (initialCar) {
            setCars(list.some((car) => String(car.id) === carIdParam) ? list : [initialCar, ...list]);
            return;
          }

          setCars(list);
          if (carIdParam && list.some((c) => String(c.id) === carIdParam)) {
            setSelectedCarId(carIdParam);
          } else if (!list.some((c) => String(c.id) === selectedCarId)) {
            setSelectedCarId(String(list[0].id));
          }
        }
      })
      .catch(() => {
        if (isMounted) {
          setErrorMessage('Chưa kết nối được Backend để tải danh sách xe lái thử.');
        }
      });
    return () => {
      isMounted = false;
    };
  }, [carIdParam, initialCar]);

  const selectedCar = useMemo(() => {
    return cars.find((c) => String(c.id) === String(selectedCarId)) || cars[0];
  }, [cars, selectedCarId]);

  const { trackAction } = usePageTracking({
    loaiThucThe: 'TEST_DRIVE',
    maThucThe: selectedCar ? Number(selectedCar.id) : undefined,
    viewAction: 'INITIATE_TEST_DRIVE',
    metadata: {
      carId: selectedCarId,
      carName: selectedCar?.name,
      location: selectedLocation,
    },
  });

  // 2. Tải danh sách khung giờ đã kín lịch (trùng lịch) theo ngày và mẫu xe
  useEffect(() => {
    let isMounted = true;
    const variantId = selectedCar ? Number(selectedCar.id) : undefined;
    engagementService.getBookedSlots(selectedDate, variantId, user?.id).then((slots) => {
      if (isMounted) {
        setBookedSlots(slots || []);
      }
    });
    return () => {
      isMounted = false;
    };
  }, [selectedDate, selectedCar?.id, user?.id]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!fullName.trim()) {
      setErrorMessage('Quý khách vui lòng nhập họ và tên.');
      return;
    }

    if (!/^(0[3|5|7|8|9])+([0-9]{8})$/.test(phoneNumber.replace(/\s/g, ''))) {
      setErrorMessage('Số điện thoại không hợp lệ (yêu cầu 10 chữ số).');
      return;
    }

    if (!licenseAgreed) {
      setErrorMessage(
        'Quý khách bắt buộc phải cam kết có Giấy phép lái xe (GPLX) ô tô Hạng B2 trở lên còn hiệu lực.'
      );
      return;
    }

    if (bookedSlots.includes(selectedSlot)) {
      setErrorMessage(
        `Khung giờ ${selectedSlot} ngày ${selectedDate} đã có khách đăng ký kín lịch hoặc bạn đã có lịch khác. Vui lòng chọn khung giờ khác!`
      );
      return;
    }

    setIsSubmitting(true);
    const startTime = selectedSlot.split(' - ')[0] || '09:00';
    const fullIso = `${selectedDate}T${startTime}:00`;

    const res = await engagementService.bookTestDrive({
      customerId: user?.id || 5,
      phienBanId: selectedCar ? Number(selectedCar.id) : 1,
      showroomId: 2,
      hoTenKhach: fullName.trim(),
      soDienThoaiKhach: phoneNumber.replace(/\s/g, ''),
      diaDiemLaiThu: selectedLocation === 'SHOWROOM' ? 'Showroom AutoHub Flagship Thủ Đức' : 'Tại địa chỉ nhà riêng khách hàng',
      thoiGianHen: fullIso,
      camKetGplx: licenseAgreed,
      ghiChu: `${note} - Lái thử ${selectedCar?.name || 'AutoHub GT-e'} khung giờ ${selectedSlot} ngày ${selectedDate}`,
    });

    if (!res.success) {
      setErrorMessage(res.message || 'Không thể đăng ký lịch lái thử do trùng lịch hoặc vi phạm quy định.');
      setIsSubmitting(false);
      return;
    }

    setIsSubmitting(false);
    setIsSuccess(true);
    trackAction('INITIATE_TEST_DRIVE', {
      status: 'BOOKED_SUCCESS',
      carId: selectedCar ? selectedCar.id : selectedCarId,
      carName: selectedCar?.name,
      location: selectedLocation,
      date: selectedDate,
      slot: selectedSlot,
    });
  };

  useEffect(() => {
    if (!isSuccess) return;

    const timeoutId = window.setTimeout(() => navigate('/customer/test-drives'), 1500);
    return () => window.clearTimeout(timeoutId);
  }, [isSuccess, navigate]);

  const bookingPanel = (
    <div className="relative z-10 w-full max-w-4xl rounded-xl bg-[var(--surface)] border border-[var(--line)] shadow-xl overflow-hidden my-6">
      {/* Top Cobalt Accent Line */}
      <div className="h-1 w-full bg-[var(--accent)]" />

      {/* Interior Container */}
      <div className="p-5 sm:p-7 space-y-5">
        {/* SECTION 1: MODAL HEADER */}
        <div className="flex items-start justify-between pb-3.5 border-b border-surface-highlight/60 gap-4">
          <div className="space-y-1.5">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-[10px] font-mono font-bold tracking-wider text-accent-primary uppercase">
                TRẢI NGHIỆM ĐẶC QUYỀN VIP • AUTO-CONNECTED 800V
              </span>
              <span className="px-2 py-0.5 rounded-[2px] bg-accent-action/20 border border-accent-primary/30 text-accent-primary font-mono text-[9px] font-bold">
                STAGE: DEMO PILOT
              </span>
            </div>

            <h1 id="test-drive-title" className="text-xl md:text-2xl font-bold text-text-primary tracking-tight">
              Đăng ký lái thử trải nghiệm {selectedCar?.name || 'AutoHub GT-e'}
            </h1>

            <p className="text-sm text-text-muted leading-relaxed max-w-2xl">
              Cảm nhận sức mạnh vận hành thực tế, kiến trúc sạc siêu nhanh 800V và công nghệ lái tự hành an toàn cùng chuyên viên AutoHub.
            </p>
          </div>

          <button
            type="button"
            onClick={handleClose}
            className="w-8 h-8 rounded-lg bg-surface-elevated text-text-secondary hover:text-text-primary flex items-center justify-center cursor-pointer transition-colors shrink-0"
            aria-label="Đóng cửa sổ"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {isSuccess ? (
          <div className="py-14 text-center space-y-3">
            <div className="w-12 h-12 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-600 flex items-center justify-center mx-auto">
              <Check className="w-6 h-6 stroke-[2.5]" />
            </div>
            <h2 className="text-lg font-bold text-[var(--text)]">
              Đặt lịch lái thử xe Demo thành công!
            </h2>
            <p className="text-xs text-[var(--text-secondary)] max-w-md mx-auto">
              Hệ thống đang chuyển bạn đến trang quản lý lịch hẹn lái thử cá nhân...
            </p>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-5">
            {/* Error Alert */}
            {errorMessage && (
              <div className="p-3.5 rounded-lg bg-red-50 border border-red-200 text-xs text-red-700 flex items-center gap-2">
                <AlertCircle className="w-4 h-4 text-red-600 shrink-0" />
                <span>{errorMessage}</span>
              </div>
            )}

            {/* SECTION 2: VEHICLE DEMO SELECTION CARD */}
            <VehicleDemoCard
              modelName={selectedCar?.name || 'AutoHub GT-e'}
              variantName={selectedCar?.subtitle || selectedCar?.name || 'AutoHub GT-e Grand Touring'}
              year="MY 2026"
              power={selectedCar?.power ? selectedCar.power.replace(/[^0-9]/g, '') : '680'}
              acceleration={selectedCar?.acceleration ? selectedCar.acceleration.replace(/[^0-9.]/g, '') : '3.2'}
              range={selectedCar?.range ? selectedCar.range.replace(/[^0-9]/g, '') : '680'}
              imageUrl={selectedCar?.images?.[0]}
              availableCars={cars.map((c) => ({
                id: c.id,
                name: c.name,
                subtitle: c.subtitle,
                power: c.power,
                acceleration: c.acceleration,
                range: c.range,
                image: c.images?.[0],
              }))}
              selectedCarId={selectedCarId}
              onSelectCar={setSelectedCarId}
            />

            {/* SECTION 3: TEST DRIVE LOCATION SELECTION */}
            <LocationSelector
              selectedLocation={selectedLocation}
              onSelectLocation={setSelectedLocation}
            />

            {/* SECTION 4: DATE & TIME SELECTION */}
            <DateTimeSelector
              selectedDate={selectedDate}
              onSelectDate={setSelectedDate}
              selectedSlot={selectedSlot}
              onSelectSlot={setSelectedSlot}
              bookedSlots={bookedSlots}
            />

            {/* SECTION 5: CUSTOMER INFORMATION FORM & SECTION 6: COMPLIANCE CHECKBOX */}
            <CustomerInfoForm
              fullName={fullName}
              setFullName={setFullName}
              phoneNumber={phoneNumber}
              setPhoneNumber={setPhoneNumber}
              note={note}
              setNote={setNote}
              licenseAgreed={licenseAgreed}
              setLicenseAgreed={setLicenseAgreed}
            />

            {/* SECTION 7: MODAL FOOTER & ACTION BUTTONS */}
            <div className="pt-3 border-t border-surface-highlight flex flex-col sm:flex-row items-center justify-between gap-4">
              <div className="flex items-center gap-2 text-xs text-text-muted">
                <ShieldCheck className="w-4 h-4 text-emerald-600 shrink-0" />
                <span>Miễn phí trải nghiệm 100% • Bảo hiểm trách nhiệm lái thử toàn diện từ AutoHub.</span>
              </div>

              <div className="flex items-center gap-3 w-full sm:w-auto">
                <button
                  type="button"
                  onClick={handleClose}
                  className="flex-1 sm:flex-none py-3 px-5 rounded-lg bg-surface-elevated hover:bg-surface-interactive border border-surface-highlight text-xs font-semibold text-text-secondary hover:text-text-primary transition-colors cursor-pointer"
                >
                  Đóng
                </button>

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="flex-1 sm:flex-none py-2.5 px-5 rounded-lg bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-white font-medium text-xs flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-50"
                >
                  <Sparkles className="w-4 h-4" />
                  <span>
                    {isSubmitting ? 'Đang xác nhận lịch...' : 'Xác nhận đăng ký lái thử'}
                  </span>
                </button>
              </div>
            </div>
          </form>
        )}
      </div>
    </div>
  );

  if (onClose) {
    return (
      <dialog
        ref={dialogRef}
        aria-labelledby="test-drive-title"
        onCancel={(event) => {
          event.preventDefault();
          onClose();
        }}
        className="m-auto max-h-dvh w-full max-w-4xl overflow-y-auto overscroll-contain bg-transparent px-4 backdrop:bg-black/45"
      >
        {bookingPanel}
      </dialog>
    );
  }

  return (
    <div className="relative min-h-screen w-full bg-canvas-deep flex items-center justify-center p-4 sm:p-6 lg:p-10 overflow-hidden">
      {/* 1. Ambient Showroom Scene Background (Simulating underlying showroom canvas) */}
      <div className="fixed inset-0 z-0 pointer-events-none">
        <img
          src="https://api.builder.io/api/v1/image/assets/TEMP/a01482ef6cb81ce110e4a578644fa711837413b0?width=2560"
          alt="AutoHub Showroom Background Canvas"
          className="w-full h-full object-cover object-center filter blur-[6px] scale-105 opacity-40"
        />
        <div className="absolute inset-0 bg-gradient-to-b from-canvas-deep/80 via-canvas-deep/90 to-canvas-deep" />
        <div className="absolute -top-40 -left-40 w-96 h-96 bg-accent-primary/10 rounded-full blur-[120px] pointer-events-none" />
        <div className="absolute -bottom-40 -right-40 w-96 h-96 bg-accent-action/10 rounded-full blur-[120px] pointer-events-none" />
      </div>

      {/* 2. Top floating back link */}
      <button
        type="button"
        onClick={() => navigate(-1)}
        className="fixed top-5 left-5 z-20 px-3.5 py-2 rounded-lg bg-[var(--surface)] hover:bg-[var(--surface-subtle)] border border-[var(--line)] text-xs font-semibold text-[var(--text-2)] hover:text-[var(--text)] flex items-center gap-2 transition-colors cursor-pointer shadow-sm"
      >
        <ArrowLeft className="w-4 h-4 text-[var(--accent)]" />
        <span>Quay lại</span>
      </button>

      {bookingPanel}
    </div>
  );
};

export default TestDriveCanvasPage;

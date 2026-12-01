import React, { useState, useEffect, useMemo } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import { X, ShieldCheck, Check, AlertCircle } from 'lucide-react';
import { VehicleDemoCard } from './VehicleDemoCard';
import { LocationSelector, type LocationType } from './LocationSelector';
import { DateTimeSelector } from './DateTimeSelector';
import { CustomerInfoForm } from './CustomerInfoForm';
import {
  getFirstValidBookingDateAndSlot,
  isSlotAvailable24h,
  isSlotWithinShowroomHours,
} from '@/features/customer/utils/testDriveSchedule';
import { useAuthStore } from '@/store/useAuthStore';
import { engagementService } from '@/features/customer/services/engagement.service';
import { carService } from '@/features/customer/services/car.service';
import type { MockCar } from '@/types/car.types';
import type { ShowroomOption } from '@/features/customer/types/test-drive.types';

export interface TestDriveBookingModalProps {
  isOpen: boolean;
  onClose: () => void;
  initialVariantId?: string;
  carModelName?: string;
  variantName?: string;
  onSubmitSuccess?: () => void;
}

export const TestDriveBookingModal: React.FC<TestDriveBookingModalProps> = ({
  isOpen,
  onClose,
  initialVariantId,
  carModelName = 'AutoHub GT-e',
  onSubmitSuccess,
}) => {
  const navigate = useNavigate();
  const { user, isAuthenticated } = useAuthStore();

  const [cars, setCars] = useState<MockCar[]>([]);
  const [selectedCarId, setSelectedCarId] = useState<string | null>(null);

  const [showrooms, setShowrooms] = useState<ShowroomOption[]>([]);
  const [selectedShowroomId, setSelectedShowroomId] = useState<number | null>(null);
  const [catalogLoaded, setCatalogLoaded] = useState<boolean>(false);

  const initialBooking = useMemo(() => getFirstValidBookingDateAndSlot(), []);

  const [selectedLocation, setSelectedLocation] = useState<LocationType>('SHOWROOM');
  const [homeAddress, setHomeAddress] = useState<string>('');
  const [selectedDate, setSelectedDate] = useState<string>(initialBooking.date);
  const [selectedSlot, setSelectedSlot] = useState<string>(initialBooking.slot);
  const [bookedSlots, setBookedSlots] = useState<string[]>([]);
  const [loadedSlotKey, setLoadedSlotKey] = useState<string>('');

  const [fullNameInput, setFullNameInput] = useState<string | null>(null);
  const [phoneNumberInput, setPhoneNumberInput] = useState<string | null>(null);
  const [note, setNote] = useState<string>('');
  const [licenseAgreed, setLicenseAgreed] = useState<boolean>(true);

  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState<boolean>(false);
  const [isSuccess, setIsSuccess] = useState<boolean>(false);

  const effectiveCarId = selectedCarId ?? initialVariantId ?? '1';
  const fullName = fullNameInput ?? user?.fullName ?? '';
  const phoneNumber = phoneNumberInput ?? user?.phoneNumber ?? '';

  useEffect(() => {
    if (!isOpen) return;
    let isMounted = true;

    Promise.all([carService.getAllCars(), engagementService.getShowrooms()])
      .then(([list, showroomList]) => {
        if (!isMounted) return;
        setCars(list);
        if (list.length === 0) {
          setErrorMessage('Hiện chưa có phiên bản xe để đăng ký lái thử.');
        } else if (initialVariantId && !list.some((car) => String(car.id) === initialVariantId)) {
          setErrorMessage('Phiên bản xe đã chọn hiện chưa có trong danh sách lái thử.');
        }

        setShowrooms(showroomList);
        if (showroomList.length > 0) {
          setSelectedShowroomId((prev) =>
            prev && showroomList.some((s) => s.id === prev) ? prev : showroomList[0].id
          );
        }
      })
      .catch(() => {
        if (isMounted) {
          setErrorMessage('Chưa kết nối được Backend để tải danh sách xe và Showroom.');
        }
      })
      .finally(() => {
        if (isMounted) {
          setCatalogLoaded(true);
        }
      });

    return () => {
      isMounted = false;
    };
  }, [isOpen, initialVariantId]);

  const selectedCar = useMemo(() => {
    return cars.find((car) => String(car.id) === effectiveCarId) ?? (initialVariantId ? undefined : cars[0]);
  }, [cars, initialVariantId, effectiveCarId]);

  const selectedShowroom = useMemo(() => {
    return showrooms.find((sr) => sr.id === selectedShowroomId) ?? showrooms[0] ?? null;
  }, [showrooms, selectedShowroomId]);

  const variantId = Number(selectedCar?.id);
  const hasValidVariant = Number.isSafeInteger(variantId) && variantId > 0;
  const activeShowroomId = selectedShowroom?.id ?? null;
  const currentSlotKey =
    isOpen && hasValidVariant && activeShowroomId
      ? `${selectedDate}|${activeShowroomId}|${variantId}`
      : '';
  const isLoadingShowrooms = isOpen && !catalogLoaded;
  const isLoadingSlots = Boolean(currentSlotKey && loadedSlotKey !== currentSlotKey);

  useEffect(() => {
    if (!isOpen || !hasValidVariant || !activeShowroomId) return;
    let isMounted = true;
    const requestKey = `${selectedDate}|${activeShowroomId}|${variantId}`;

    engagementService
      .getBookedSlots(selectedDate, activeShowroomId, variantId)
      .then((slots) => {
        if (isMounted) {
          setBookedSlots(slots || []);
        }
      })
      .finally(() => {
        if (isMounted) {
          setLoadedSlotKey(requestKey);
        }
      });

    return () => {
      isMounted = false;
    };
  }, [isOpen, hasValidVariant, selectedDate, activeShowroomId, variantId]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage(null);

    if (!isAuthenticated || !user) {
      setErrorMessage('Quý khách vui lòng đăng nhập tài khoản thành viên để đặt lịch hẹn lái thử.');
      return;
    }

    if (!selectedCar || !hasValidVariant) {
      setErrorMessage('Vui lòng chọn phiên bản xe để đăng ký lái thử.');
      return;
    }

    if (!selectedShowroom) {
      setErrorMessage('Vui lòng chọn chi nhánh Showroom phục vụ lái thử.');
      return;
    }

    if (selectedLocation === 'HOME' && homeAddress.trim().length < 15) {
      setErrorMessage('Quý khách vui lòng nhập rõ địa chỉ cụ thể (ít nhất 15 ký tự) khi chọn lái thử tại nhà.');
      return;
    }

    if (!fullName.trim()) {
      setErrorMessage('Quý khách vui lòng nhập họ và tên.');
      return;
    }

    if (!/^(0[3|5|7|8|9])+([0-9]{8})$/.test(phoneNumber.replace(/\s/g, ''))) {
      setErrorMessage('Số điện thoại không hợp lệ (yêu cầu 10 chữ số bắt đầu bằng 0).');
      return;
    }

    if (!licenseAgreed) {
      setErrorMessage(
        'Quý khách bắt buộc phải cam kết có Giấy phép lái xe (GPLX) ô tô Hạng B2 trở lên còn hiệu lực.'
      );
      return;
    }

    if (isLoadingSlots) {
      setErrorMessage('Hệ thống đang kiểm tra khung giờ trống tại Showroom. Vui lòng đợi giây lát.');
      return;
    }

    if (!isSlotAvailable24h(selectedDate, selectedSlot)) {
      setErrorMessage('Khung giờ đã chọn không đủ thời gian chuẩn bị tối thiểu 24 giờ. Vui lòng chọn khung giờ khác.');
      return;
    }

    if (!isSlotWithinShowroomHours(selectedSlot, selectedShowroom.gioMoCua, selectedShowroom.gioDongCua)) {
      setErrorMessage(
        `Khung giờ ${selectedSlot} nằm ngoài giờ hoạt động (${selectedShowroom.gioMoCua} - ${selectedShowroom.gioDongCua}) của ${selectedShowroom.tenShowroom}.`
      );
      return;
    }

    if (bookedSlots.includes(selectedSlot)) {
      setErrorMessage(
        `Khung giờ ${selectedSlot} ngày ${selectedDate} đã kín suất tại ${selectedShowroom.tenShowroom} hoặc bạn đã có lịch trùng. Vui lòng chọn khung giờ khác!`
      );
      return;
    }

    setIsSubmitting(true);
    const startTime = selectedSlot.split(' - ')[0] || '08:30';
    const fullIso = `${selectedDate}T${startTime}:00`;
    const diaDiemLaiThu =
      selectedLocation === 'SHOWROOM'
        ? selectedShowroom.tenShowroom
        : `Tại nhà: ${homeAddress.trim()}`;

    const res = await engagementService.bookTestDrive({
      customerId: user.id,
      phienBanId: variantId,
      showroomId: selectedShowroom.id,
      hoTenKhach: fullName.trim(),
      soDienThoaiKhach: phoneNumber.replace(/\s/g, ''),
      diaDiemLaiThu,
      thoiGianHen: fullIso,
      camKetGplx: licenseAgreed,
      ghiChu: note.trim()
        ? `${note.trim()} - Lái thử ${selectedCar.name} ngày ${selectedDate} khung giờ ${selectedSlot}`
        : `Đăng ký lái thử ${selectedCar.name} ngày ${selectedDate} khung giờ ${selectedSlot}`,
    });

    if (!res.success) {
      setErrorMessage(res.message || 'Không thể đăng ký lịch lái thử do trùng lịch hoặc vi phạm quy định.');
      setIsSubmitting(false);
      return;
    }

    setIsSubmitting(false);
    setIsSuccess(true);
  };

  useEffect(() => {
    if (!isOpen || !isSuccess) return;
    const timeoutId = window.setTimeout(() => {
      setIsSuccess(false);
      onClose();
      if (onSubmitSuccess) {
        onSubmitSuccess();
      } else {
        navigate('/customer/test-drives');
      }
    }, 1500);
    return () => window.clearTimeout(timeoutId);
  }, [isOpen, isSuccess, navigate, onClose, onSubmitSuccess]);

  useEffect(() => {
    if (!isOpen) return;
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  if (!isOpen) return null;

  return createPortal(
    <div
      role="dialog"
      aria-modal="true"
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="fixed inset-0 z-50 flex items-center justify-center p-3 sm:p-5 bg-black/45 overflow-y-auto"
    >
      <div className="relative w-full max-w-4xl rounded-xl bg-[var(--surface)] border border-[var(--line)] shadow-xl overflow-hidden my-auto max-h-[95vh] flex flex-col">
        <div className="h-1 w-full bg-[var(--accent)] shrink-0" />

        <div className="p-5 sm:p-7 space-y-5 overflow-y-auto">
          <div className="flex items-start justify-between pb-3.5 border-b border-surface-highlight/60 gap-4">
            <div className="space-y-1.5">
              <span className="text-[10px] font-mono font-bold tracking-wider text-accent-primary uppercase">
                TRẢI NGHIỆM ĐẶC QUYỀN VIP • AUTO-CONNECTED 800V
              </span>
              <h2 className="text-xl md:text-2xl font-bold text-text-primary tracking-tight">
                Đăng ký lái thử {selectedCar?.name || carModelName}
              </h2>
              <p className="text-sm text-text-muted leading-relaxed">
                Chọn chi nhánh Showroom, khung giờ trống thực tế và chuẩn bị GPLX hợp lệ để trải nghiệm cùng chuyên viên AutoHub.
              </p>
            </div>
            <button
              type="button"
              onClick={onClose}
              className="w-8 h-8 rounded-lg bg-surface-elevated text-text-secondary hover:text-text-primary flex items-center justify-center cursor-pointer transition-colors shrink-0"
              aria-label="Đóng cửa sổ"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          {isSuccess ? (
            <div className="py-12 text-center space-y-3">
              <div className="w-12 h-12 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-600 flex items-center justify-center mx-auto">
                <Check className="w-6 h-6 stroke-[2.5]" />
              </div>
              <h3 className="text-lg font-bold text-[var(--text)]">
                Đặt lịch lái thử xe Demo thành công!
              </h3>
              <p className="text-xs text-[var(--text-secondary)] max-w-md mx-auto">
                Lịch hẹn của bạn đã được ghi nhận tại {selectedShowroom?.tenShowroom}. Chuyên viên sẽ xác nhận xe Demo sớm nhất!
              </p>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-5">
              {errorMessage && (
                <div className="p-3 rounded-lg bg-red-50 border border-red-200 text-xs text-red-700 flex items-center gap-2">
                  <AlertCircle className="w-4 h-4 text-red-600 shrink-0" />
                  <span>{errorMessage}</span>
                </div>
              )}

              {!selectedCar && !errorMessage && (
                <p role="status" className="text-sm text-text-muted">Đang tải thông tin xe…</p>
              )}
              {selectedCar && (
                <VehicleDemoCard
                  modelName={selectedCar.subtitle || carModelName}
                  variantName={selectedCar.name}
                  year="MY 2026"
                  power={selectedCar.power ? selectedCar.power.replace(/[^0-9]/g, '') : '680'}
                  acceleration={selectedCar.acceleration ? selectedCar.acceleration.replace(/[^0-9.]/g, '') : '3.2'}
                  range={selectedCar.range ? selectedCar.range.replace(/[^0-9]/g, '') : '680'}
                  imageUrl={selectedCar.images?.[0]}
                  availableCars={cars.map((c) => ({
                    id: c.id,
                    name: c.name,
                    subtitle: c.subtitle,
                    power: c.power,
                    acceleration: c.acceleration,
                    range: c.range,
                    image: c.images?.[0],
                  }))}
                  selectedCarId={selectedCar.id}
                  onSelectCar={(id) => {
                    setSelectedCarId(id);
                    setErrorMessage(null);
                  }}
                />
              )}

              <LocationSelector
                selectedLocation={selectedLocation}
                onSelectLocation={setSelectedLocation}
                showrooms={showrooms}
                selectedShowroomId={activeShowroomId}
                onSelectShowroom={(id) => {
                  setSelectedShowroomId(id);
                  setErrorMessage(null);
                }}
                homeAddress={homeAddress}
                onHomeAddressChange={setHomeAddress}
                isLoadingShowrooms={isLoadingShowrooms}
              />

              <DateTimeSelector
                selectedDate={selectedDate}
                onSelectDate={(date) => {
                  if (date === selectedDate) return;
                  setSelectedDate(date);
                }}
                selectedSlot={selectedSlot}
                onSelectSlot={setSelectedSlot}
                bookedSlots={bookedSlots}
                openTime={selectedShowroom?.gioMoCua || '08:00'}
                closeTime={selectedShowroom?.gioDongCua || '18:00'}
                isLoadingSlots={isLoadingSlots}
              />

              <CustomerInfoForm
                fullName={fullName}
                setFullName={setFullNameInput}
                phoneNumber={phoneNumber}
                setPhoneNumber={setPhoneNumberInput}
                note={note}
                setNote={setNote}
                licenseAgreed={licenseAgreed}
                setLicenseAgreed={setLicenseAgreed}
              />

              <div className="pt-3 border-t border-surface-highlight flex flex-col sm:flex-row items-center justify-between gap-4">
                <div className="flex items-center gap-2 text-xs text-text-muted">
                  <ShieldCheck className="w-4 h-4 text-emerald-600 shrink-0" />
                  <span>Miễn phí trải nghiệm 100% • Bảo hiểm trách nhiệm lái thử toàn diện từ AutoHub.</span>
                </div>

                <div className="flex items-center gap-3 w-full sm:w-auto">
                  <button
                    type="button"
                    onClick={onClose}
                    className="flex-1 sm:flex-none py-3 px-5 rounded-lg bg-surface-elevated hover:bg-surface-interactive border border-surface-highlight text-xs font-semibold text-text-secondary hover:text-text-primary transition-colors cursor-pointer"
                  >
                    Đóng
                  </button>

                  <button
                    type="submit"
                    disabled={isSubmitting || !hasValidVariant || !selectedShowroom || isLoadingSlots}
                    className="flex-1 sm:flex-none py-3 px-6 rounded-lg bg-[var(--accent)] hover:bg-[var(--accent-hover)] text-white font-semibold text-xs flex items-center justify-center gap-2 transition-colors cursor-pointer disabled:opacity-50"
                  >
                    <Check className="w-4 h-4" />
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
    </div>,
    document.body
  );
};

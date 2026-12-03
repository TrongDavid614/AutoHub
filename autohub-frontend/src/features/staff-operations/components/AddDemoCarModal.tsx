import React, { useState, useEffect, useRef, useMemo } from 'react';
import { X, Loader2 } from 'lucide-react';
import { staffService } from '@/features/staff-operations/services/staff.service';
import { cn } from '@/lib/utils';
import type { DemoFleetCar, StaffCarModelOption } from '@/types/staff.types';

export interface AddDemoCarModalProps {
  isOpen: boolean;
  isDarkMode: boolean;
  onClose: () => void;
  onSuccess: (createdCar: DemoFleetCar) => void;
  onError: (message: string) => void;
}

interface FormErrors {
  licensePlate?: string;
  carModelName?: string;
  currentOdo?: string;
  lastMaintenanceDate?: string;
  nextMaintenanceDate?: string;
}

const toLocalIsoDate = (date: Date): string => {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

const isValidIsoCalendarDate = (value: string): boolean => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return false;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const parsed = new Date(year, month - 1, day);
  return (
    parsed.getFullYear() === year &&
    parsed.getMonth() === month - 1 &&
    parsed.getDate() === day
  );
};

const extractErrorMessage = (err: unknown): string => {
  if (typeof err === 'object' && err !== null) {
    const maybeAxios = err as {
      response?: { data?: { message?: string } };
      message?: string;
    };
    if (maybeAxios.response?.data?.message) {
      return maybeAxios.response.data.message;
    }
    if (maybeAxios.message) {
      return maybeAxios.message;
    }
  }
  return 'Không thể thêm xe mới. Vui lòng thử lại.';
};

export const AddDemoCarModal: React.FC<AddDemoCarModalProps> = ({
  isOpen,
  isDarkMode,
  onClose,
  onSuccess,
  onError,
}) => {
  const carModelDropdownRef = useRef<HTMLDivElement | null>(null);
  const [carModels, setCarModels] = useState<StaffCarModelOption[]>([]);
  const [isLoadingModels, setIsLoadingModels] = useState(false);
  const [isCarModelDropdownOpen, setIsCarModelDropdownOpen] = useState(false);
  const isCarModelDropdownOpenRef = useRef(false);

  const [licensePlate, setLicensePlate] = useState('');
  const [carModelName, setCarModelName] = useState('');
  const [currentOdo, setCurrentOdo] = useState('');
  const [lastMaintenanceDate, setLastMaintenanceDate] = useState('');
  const [nextMaintenanceDate, setNextMaintenanceDate] = useState('');

  const [errors, setErrors] = useState<FormErrors>({});
  const [isSubmitting, setIsSubmitting] = useState(false);

  const todayIsoDate = toLocalIsoDate(new Date());

  useEffect(() => {
    isCarModelDropdownOpenRef.current = isCarModelDropdownOpen;
  }, [isCarModelDropdownOpen]);

  useEffect(() => {
    if (!isCarModelDropdownOpen) return;

    const handleOutsidePointerDown = (event: PointerEvent) => {
      const target = event.target;
      if (
        carModelDropdownRef.current &&
        target instanceof Node &&
        !carModelDropdownRef.current.contains(target)
      ) {
        setIsCarModelDropdownOpen(false);
      }
    };

    document.addEventListener('pointerdown', handleOutsidePointerDown, true);
    return () => {
      document.removeEventListener('pointerdown', handleOutsidePointerDown, true);
    };
  }, [isCarModelDropdownOpen]);

  const filteredCarModels = useMemo(() => {
    const query = carModelName.trim().toLowerCase();
    if (!query) return carModels;
    return carModels.filter((model) => model.name.toLowerCase().includes(query));
  }, [carModels, carModelName]);

  useEffect(() => {
    if (!isOpen) return;

    let isMounted = true;
    const loadModels = async () => {
      setIsLoadingModels(true);
      try {
        const models = await staffService.getDemoCarModels();
        if (isMounted) {
          setCarModels(models);
        }
      } catch (err) {
        console.error('Lỗi tải danh sách mẫu xe:', err);
      } finally {
        if (isMounted) {
          setIsLoadingModels(false);
        }
      }
    };

    void loadModels();

    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        if (isCarModelDropdownOpenRef.current) {
          setIsCarModelDropdownOpen(false);
          return;
        }
        if (!isSubmitting) {
          onClose();
        }
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      isMounted = false;
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen, isSubmitting, onClose]);

  if (!isOpen) return null;

  const findMatchedModel = (rawName: string): StaffCarModelOption | undefined => {
    const normalized = rawName.trim().toLowerCase();
    if (!normalized) return undefined;
    return carModels.find((m) => m.name.trim().toLowerCase() === normalized);
  };

  const validateForm = (): FormErrors => {
    const nextErrors: FormErrors = {};
    const trimmedPlate = licensePlate.trim();
    const trimmedModel = carModelName.trim();
    const trimmedOdo = currentOdo.trim();

    if (!trimmedPlate) {
      nextErrors.licensePlate = 'Vui lòng nhập biển số xe.';
    } else if (trimmedPlate.length > 20) {
      nextErrors.licensePlate = 'Biển số xe tối đa 20 ký tự.';
    }

    if (!trimmedModel) {
      nextErrors.carModelName = 'Vui lòng nhập hoặc chọn tên xe.';
    } else if (carModels.length > 0 && !findMatchedModel(trimmedModel)) {
      nextErrors.carModelName = 'Vui lòng chọn đúng tên xe có trong danh sách gợi ý của hệ thống.';
    }

    if (!trimmedOdo) {
      nextErrors.currentOdo = 'Vui lòng nhập chỉ số ODO hiện tại.';
    } else if (!/^\d+$/.test(trimmedOdo)) {
      nextErrors.currentOdo = 'ODO chỉ được nhập số nguyên không âm.';
    } else if (Number(trimmedOdo) < 0) {
      nextErrors.currentOdo = 'ODO không được nhỏ hơn 0.';
    }

    const trimmedLastDate = lastMaintenanceDate.trim();
    if (trimmedLastDate) {
      if (!isValidIsoCalendarDate(trimmedLastDate)) {
        nextErrors.lastMaintenanceDate = 'Ngày bảo dưỡng gần nhất không hợp lệ.';
      } else if (trimmedLastDate > todayIsoDate) {
        nextErrors.lastMaintenanceDate = 'Ngày bảo dưỡng gần nhất không được lớn hơn ngày hôm nay.';
      }
    }

    if (!nextMaintenanceDate.trim()) {
      nextErrors.nextMaintenanceDate = 'Vui lòng chọn ngày bảo dưỡng lần tới.';
    } else if (!isValidIsoCalendarDate(nextMaintenanceDate.trim())) {
      nextErrors.nextMaintenanceDate = 'Ngày bảo dưỡng lần tới không hợp lệ.';
    } else if (
      trimmedLastDate &&
      isValidIsoCalendarDate(trimmedLastDate) &&
      nextMaintenanceDate.trim() < trimmedLastDate
    ) {
      nextErrors.nextMaintenanceDate = 'Ngày bảo dưỡng lần tới không được nhỏ hơn ngày bảo dưỡng gần nhất.';
    }

    return nextErrors;
  };

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (isSubmitting) return;

    const validationErrors = validateForm();
    if (Object.keys(validationErrors).length > 0) {
      setErrors(validationErrors);
      return;
    }

    setErrors({});
    setIsSubmitting(true);
    try {
      const matchedModel = findMatchedModel(carModelName);
      const created = await staffService.createDemoCar({
        licensePlate: licensePlate.trim().toUpperCase(),
        carModelId: matchedModel?.id,
        carModelName: matchedModel ? matchedModel.name : carModelName.trim(),
        currentOdo: Number(currentOdo.trim()),
        lastMaintenanceDate: lastMaintenanceDate.trim() || undefined,
        nextMaintenanceDate: nextMaintenanceDate.trim(),
      });
      onSuccess(created);
    } catch (err) {
      console.error('Lỗi thêm xe bảo dưỡng:', err);
      const message = extractErrorMessage(err);
      onError(message);
    } finally {
      setIsSubmitting(false);
    }
  };

  const clearFieldError = (field: keyof FormErrors) => {
    if (errors[field]) {
      setErrors((prev) => ({ ...prev, [field]: undefined }));
    }
  };

  const inputBaseClass = cn(
    'w-full px-3 py-2 rounded-xl border text-xs transition-colors focus:outline-none focus:ring-2 focus:ring-blue-500/30',
    isDarkMode
      ? 'bg-[#131B2E] text-white placeholder-[#88929B]'
      : 'bg-white text-slate-800 placeholder:text-slate-400'
  );

  return (
    <div
      onClick={() => {
        if (!isSubmitting) onClose();
      }}
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/50"
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className={cn(
          'w-full max-w-md p-6 rounded-2xl border space-y-4 shadow-2xl',
          isDarkMode ? 'bg-[#0B1326] border-[#3E4850]' : 'bg-white border-slate-200'
        )}
      >
        <div className="flex items-center justify-between pb-3 border-b border-slate-200 dark:border-[#3E4850]/40">
          <h3 className={cn('text-base font-bold', isDarkMode ? 'text-white' : 'text-slate-900')}>
            Thêm xe bảo dưỡng
          </h3>
          <button
            type="button"
            disabled={isSubmitting}
            onClick={onClose}
            aria-label="Đóng popup thêm xe"
            className="p-1.5 rounded-lg border cursor-pointer border-slate-200 dark:border-[#3E4850] disabled:opacity-50"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} noValidate className="space-y-3 text-xs">
          {/* 1. Biển số xe */}
          <div>
            <label className="block text-slate-400 font-bold mb-1">
              Biển số xe <span className="text-rose-500">*</span>
            </label>
            <input
              type="text"
              maxLength={20}
              placeholder="VD: 51K-889.99"
              value={licensePlate}
              onChange={(e) => {
                setLicensePlate(e.target.value);
                clearFieldError('licensePlate');
              }}
              className={cn(
                inputBaseClass,
                'font-mono uppercase',
                errors.licensePlate
                  ? 'border-rose-500 focus:ring-rose-500/30'
                  : 'border-slate-200 dark:border-[#3E4850]'
              )}
            />
            {errors.licensePlate && (
              <p className="mt-1 text-[11px] font-medium text-rose-500">{errors.licensePlate}</p>
            )}
          </div>

          {/* 2. Tên xe */}
          <div>
            <label className="block text-slate-400 font-bold mb-1">
              Tên xe <span className="text-rose-500">*</span>
            </label>
            <div ref={carModelDropdownRef} className="relative">
              <input
                type="text"
                autoComplete="off"
                role="combobox"
                aria-expanded={isCarModelDropdownOpen}
                aria-autocomplete="list"
                placeholder={
                  isLoadingModels
                    ? 'Đang tải danh sách mẫu xe...'
                    : 'Nhập hoặc chọn tên xe (VD: VinFast VF8 Plus AWD)'
                }
                value={carModelName}
                onFocus={() => setIsCarModelDropdownOpen(true)}
                onClick={() => setIsCarModelDropdownOpen(true)}
                onChange={(e) => {
                  setCarModelName(e.target.value);
                  setIsCarModelDropdownOpen(true);
                  clearFieldError('carModelName');
                }}
                className={cn(
                  inputBaseClass,
                  errors.carModelName
                    ? 'border-rose-500 focus:ring-rose-500/30'
                    : 'border-slate-200 dark:border-[#3E4850]'
                )}
              />

              {isCarModelDropdownOpen && (
                <ul
                  role="listbox"
                  className={cn(
                    'absolute top-full left-0 right-0 mt-1 max-h-60 overflow-y-auto rounded-lg border shadow-[0_8px_24px_rgba(0,0,0,0.12)] z-50 py-1',
                    isDarkMode
                      ? 'bg-[#131B2E] border-[#3E4850] text-slate-100'
                      : 'bg-white border-slate-200 text-slate-800'
                  )}
                >
                  {isLoadingModels ? (
                    <li className="px-3 py-2 text-[11px] text-slate-400">
                      Đang tải danh sách mẫu xe...
                    </li>
                  ) : filteredCarModels.length > 0 ? (
                    filteredCarModels.map((model) => {
                      const isSelected =
                        model.name.trim().toLowerCase() === carModelName.trim().toLowerCase();
                      return (
                        <li key={model.id} role="option" aria-selected={isSelected}>
                          <button
                            type="button"
                            onMouseDown={(e) => e.preventDefault()}
                            onClick={() => {
                              setCarModelName(model.name);
                              clearFieldError('carModelName');
                              setIsCarModelDropdownOpen(false);
                            }}
                            className={cn(
                              'w-full text-left px-3 py-2 text-xs transition-colors cursor-pointer block truncate',
                              isSelected
                                ? isDarkMode
                                  ? 'bg-blue-600/25 text-blue-300 font-semibold'
                                  : 'bg-blue-50 text-blue-700 font-semibold'
                                : isDarkMode
                                  ? 'hover:bg-[#1C2640]'
                                  : 'hover:bg-slate-100'
                            )}
                          >
                            {model.name}
                          </button>
                        </li>
                      );
                    })
                  ) : (
                    <li className="px-3 py-2 text-[11px] text-slate-400">
                      Không tìm thấy mẫu xe phù hợp
                    </li>
                  )}
                </ul>
              )}
            </div>
            {errors.carModelName && (
              <p className="mt-1 text-[11px] font-medium text-rose-500">{errors.carModelName}</p>
            )}
          </div>

          {/* 3. ODO hiện tại (km) */}
          <div>
            <label className="block text-slate-400 font-bold mb-1">
              ODO hiện tại (km) <span className="text-rose-500">*</span>
            </label>
            <input
              type="number"
              min={0}
              step={1}
              inputMode="numeric"
              placeholder="VD: 5000"
              value={currentOdo}
              onKeyDown={(e) => {
                if (['-', '+', 'e', 'E', '.', ','].includes(e.key)) {
                  e.preventDefault();
                }
              }}
              onChange={(e) => {
                const raw = e.target.value;
                if (raw === '' || /^\d+$/.test(raw)) {
                  setCurrentOdo(raw);
                  clearFieldError('currentOdo');
                }
              }}
              className={cn(
                inputBaseClass,
                'font-mono',
                errors.currentOdo
                  ? 'border-rose-500 focus:ring-rose-500/30'
                  : 'border-slate-200 dark:border-[#3E4850]'
              )}
            />
            {errors.currentOdo && (
              <p className="mt-1 text-[11px] font-medium text-rose-500">{errors.currentOdo}</p>
            )}
          </div>

          {/* 4. Bảo dưỡng gần nhất */}
          <div>
            <label className="block text-slate-400 font-bold mb-1">
              Bảo dưỡng gần nhất
            </label>
            <input
              type="date"
              max={todayIsoDate}
              value={lastMaintenanceDate}
              onChange={(e) => {
                setLastMaintenanceDate(e.target.value);
                clearFieldError('lastMaintenanceDate');
              }}
              className={cn(
                inputBaseClass,
                'font-mono',
                errors.lastMaintenanceDate
                  ? 'border-rose-500 focus:ring-rose-500/30'
                  : 'border-slate-200 dark:border-[#3E4850]'
              )}
            />
            {errors.lastMaintenanceDate && (
              <p className="mt-1 text-[11px] font-medium text-rose-500">
                {errors.lastMaintenanceDate}
              </p>
            )}
          </div>

          {/* 5. Bảo dưỡng lần tới */}
          <div>
            <label className="block text-slate-400 font-bold mb-1">
              Bảo dưỡng lần tới <span className="text-rose-500">*</span>
            </label>
            <input
              type="date"
              min={lastMaintenanceDate || undefined}
              value={nextMaintenanceDate}
              onChange={(e) => {
                setNextMaintenanceDate(e.target.value);
                clearFieldError('nextMaintenanceDate');
              }}
              className={cn(
                inputBaseClass,
                'font-mono',
                errors.nextMaintenanceDate
                  ? 'border-rose-500 focus:ring-rose-500/30'
                  : 'border-slate-200 dark:border-[#3E4850]'
              )}
            />
            {errors.nextMaintenanceDate && (
              <p className="mt-1 text-[11px] font-medium text-rose-500">
                {errors.nextMaintenanceDate}
              </p>
            )}
          </div>

          {/* Actions */}
          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100 dark:border-[#3E4850]/30">
            <button
              type="button"
              disabled={isSubmitting}
              onClick={onClose}
              className={cn(
                'px-4 py-2 rounded-lg text-xs font-semibold border cursor-pointer transition-colors disabled:opacity-50',
                isDarkMode
                  ? 'bg-[#131B2E] border-[#3E4850] text-slate-200 hover:bg-[#1C2640]'
                  : 'bg-slate-50 border-slate-200 text-slate-700 hover:bg-slate-100'
              )}
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={isSubmitting}
              className="px-4 py-2 rounded-lg text-xs font-bold bg-blue-600 hover:bg-blue-700 disabled:opacity-50 text-white cursor-pointer inline-flex items-center gap-1.5 transition-colors"
            >
              {isSubmitting && <Loader2 className="w-3.5 h-3.5 animate-spin" />}
              {isSubmitting ? 'Đang lưu...' : 'Thêm xe'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

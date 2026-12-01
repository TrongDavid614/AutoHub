import React from 'react';
import { Building2, Home, Check, MapPin, Clock } from 'lucide-react';
import { cn } from '@/lib/utils';
import type { ShowroomOption } from '@/features/customer/types/test-drive.types';

export type LocationType = 'SHOWROOM' | 'HOME';

interface LocationSelectorProps {
  selectedLocation: LocationType;
  onSelectLocation: (loc: LocationType) => void;
  showrooms: ShowroomOption[];
  selectedShowroomId: number | null;
  onSelectShowroom: (showroomId: number) => void;
  homeAddress: string;
  onHomeAddressChange: (address: string) => void;
  isLoadingShowrooms?: boolean;
}

export const LocationSelector: React.FC<LocationSelectorProps> = ({
  selectedLocation,
  onSelectLocation,
  showrooms,
  selectedShowroomId,
  onSelectShowroom,
  homeAddress,
  onHomeAddressChange,
  isLoadingShowrooms = false,
}) => {
  const selectedShowroom = showrooms.find((sr) => sr.id === selectedShowroomId) ?? showrooms[0] ?? null;

  return (
    <div className="space-y-3">
      {/* Header */}
      <div className="flex items-center justify-between">
        <span className="text-[10px] font-mono font-bold uppercase tracking-wider text-text-primary">
          ĐỊA ĐIỂM & SHOWROOM TRẢI NGHIỆM
        </span>
        <span className="text-xs text-accent-primary font-medium">
          2 hình thức linh hoạt
        </span>
      </div>

      {/* Showroom Selector */}
      <div className="space-y-2">
        <label className="text-xs font-semibold text-text-primary block">
          Chọn chi nhánh Showroom phục vụ xe Demo <span className="text-accent-primary">*</span>
        </label>
        {isLoadingShowrooms ? (
          <div className="p-3 rounded border border-surface-highlight bg-surface-container text-xs text-text-muted">
            Đang tải danh sách Showroom đang hoạt động...
          </div>
        ) : showrooms.length === 0 ? (
          <div className="p-3 rounded border border-amber-200 bg-amber-50 text-xs text-amber-800">
            Hiện chưa tải được danh sách Showroom từ máy chủ.
          </div>
        ) : (
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
            {showrooms.map((sr) => {
              const isSelected = sr.id === selectedShowroom?.id;
              return (
                <button
                  key={sr.id}
                  type="button"
                  onClick={() => onSelectShowroom(sr.id)}
                  className={cn(
                    'p-3 rounded-lg border text-left transition-all cursor-pointer flex flex-col justify-between gap-2',
                    isSelected
                      ? 'bg-[var(--surface)] border-[var(--accent)] ring-1 ring-[var(--accent)]/25'
                      : 'bg-[var(--surface)] border-[var(--line)] hover:border-[var(--accent)]/40 hover:bg-[var(--surface-subtle)]'
                  )}
                >
                  <div className="space-y-1">
                    <div className="flex items-start justify-between gap-2">
                      <span className="text-xs font-bold text-text-primary leading-snug">
                        {sr.tenShowroom}
                      </span>
                      <span
                        className={cn(
                          'w-4 h-4 rounded-full border flex items-center justify-center shrink-0 mt-0.5',
                          isSelected
                            ? 'border-accent-primary bg-accent-action'
                            : 'border-surface-highlight bg-canvas-deep'
                        )}
                      >
                        {isSelected && <Check className="w-2.5 h-2.5 text-accent-contrast stroke-[3]" />}
                      </span>
                    </div>
                    <p className="text-[11px] text-text-secondary leading-snug line-clamp-2">
                      {sr.diaChi}
                    </p>
                  </div>

                  <div className="pt-1.5 border-t border-surface-highlight/50 flex items-center justify-between gap-2 text-[10px] font-mono text-text-muted">
                    <span className="inline-flex items-center gap-1">
                      <Clock className="w-3 h-3 text-accent-primary" />
                      {sr.gioMoCua} - {sr.gioDongCua}
                    </span>
                    {typeof sr.demoCarCount === 'number' && (
                      <span className="px-1.5 py-0.5 rounded bg-surface-elevated border border-surface-highlight text-text-secondary">
                        {sr.demoCarCount} xe Demo
                      </span>
                    )}
                  </div>
                </button>
              );
            })}
          </div>
        )}
      </div>

      {/* 2 Option Cards Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
        {/* Option 1: Showroom */}
        <button
          type="button"
          onClick={() => onSelectLocation('SHOWROOM')}
          className={cn(
            'p-4 rounded border text-left transition-all cursor-pointer relative flex flex-col justify-between gap-3',
            selectedLocation === 'SHOWROOM'
              ? 'bg-[var(--surface)] border-[var(--accent)] ring-1 ring-[var(--accent)]/25'
              : 'bg-[var(--surface)] border-[var(--line)] hover:border-[var(--accent)]/40 hover:bg-[var(--surface-subtle)]'
          )}
        >
          <div className="space-y-1.5">
            <div className="flex items-start justify-between gap-2">
              <div className="flex items-center gap-2">
                <div
                  className={cn(
                    'w-4 h-4 rounded-full border flex items-center justify-center shrink-0',
                    selectedLocation === 'SHOWROOM'
                      ? 'border-accent-primary bg-accent-action'
                      : 'border-surface-highlight bg-canvas-deep'
                  )}
                >
                  {selectedLocation === 'SHOWROOM' && (
                    <Check className="w-3 h-3 text-accent-contrast stroke-[3]" />
                  )}
                </div>
                <h4 className="text-sm sm:text-base font-bold text-text-primary">
                  Trải nghiệm tại Showroom đã chọn
                </h4>
              </div>

              <span className="px-2 py-0.5 rounded-[2px] bg-accent-action text-accent-contrast font-mono text-[9px] font-black uppercase tracking-wider shrink-0 shadow">
                ƯU TIÊN
              </span>
            </div>

            <p className="text-xs text-text-secondary leading-relaxed pl-6">
              {selectedShowroom
                ? `${selectedShowroom.tenShowroom} • ${selectedShowroom.diaChi}`
                : 'Vui lòng chọn chi nhánh Showroom phục vụ phía trên.'}
            </p>
          </div>

          <div className="pt-2 border-t border-surface-highlight/50 flex items-center gap-1.5 text-[11px] text-text-muted pl-6">
            <Building2 className="w-3.5 h-3.5 text-accent-primary shrink-0" />
            <span>Cung đường thử nghiệm tiêu chuẩn & trạm sạc nhanh 800V tại Showroom.</span>
          </div>
        </button>

        {/* Option 2: Lái thử tại nhà */}
        <button
          type="button"
          onClick={() => onSelectLocation('HOME')}
          className={cn(
            'p-4 rounded border text-left transition-all cursor-pointer relative flex flex-col justify-between gap-3',
            selectedLocation === 'HOME'
              ? 'bg-[var(--surface)] border-[var(--accent)] ring-1 ring-[var(--accent)]/25'
              : 'bg-[var(--surface)] border-[var(--line)] hover:border-[var(--accent)]/40 hover:bg-[var(--surface-subtle)]'
          )}
        >
          <div className="space-y-1.5">
            <div className="flex items-center gap-2">
              <div
                className={cn(
                  'w-4 h-4 rounded-full border flex items-center justify-center shrink-0',
                  selectedLocation === 'HOME'
                    ? 'border-accent-primary bg-accent-action'
                    : 'border-surface-highlight bg-canvas-deep'
                )}
              >
                {selectedLocation === 'HOME' && (
                  <Check className="w-3 h-3 text-accent-contrast stroke-[3]" />
                )}
              </div>
              <h4 className="text-sm sm:text-base font-bold text-text-primary">
                Lái thử tại Nhà / Nơi làm việc
              </h4>
            </div>

            <p className="text-xs text-text-secondary leading-relaxed pl-6">
              Bàn giao xe demo từ {selectedShowroom?.tenShowroom || 'chi nhánh'} và chuyên viên phục vụ tận nơi trong bán kính 20km.
            </p>
          </div>

          <div className="pt-2 border-t border-surface-highlight/50 flex items-center gap-1.5 text-[11px] text-text-muted pl-6">
            <Home className="w-3.5 h-3.5 text-accent-primary shrink-0" />
            <span>Hỗ trợ xác nhận lộ trình riêng tư phù hợp thói quen di chuyển hàng ngày.</span>
          </div>
        </button>
      </div>

      {/* Home Address Input when HOME is selected */}
      {selectedLocation === 'HOME' && (
        <div className="space-y-1.5 pt-1">
          <div className="flex items-center justify-between">
            <label htmlFor="homeTestDriveAddress" className="text-xs font-semibold text-text-primary">
              Địa chỉ cụ thể nhận xe lái thử tại nhà / nơi làm việc <span className="text-accent-primary">*</span>
            </label>
            <span className="text-[10px] font-mono font-bold text-accent-primary uppercase">
              BẮT BUỘC (BÁN KÍNH 20KM)
            </span>
          </div>
          <div className="relative flex items-center">
            <MapPin className="w-3.5 h-3.5 text-text-muted absolute left-3 pointer-events-none" />
            <input
              id="homeTestDriveAddress"
              type="text"
              value={homeAddress}
              onChange={(e) => onHomeAddressChange(e.target.value)}
              placeholder="Ví dụ: Số 120 Nguyễn Văn Linh, P. Tân Thuận Tây, Quận 7, TP.HCM"
              className="w-full h-10 pl-9 pr-3 bg-canvas-deep border border-surface-highlight focus:border-accent-primary rounded text-xs text-text-primary focus:outline-none"
            />
          </div>
        </div>
      )}
    </div>
  );
};

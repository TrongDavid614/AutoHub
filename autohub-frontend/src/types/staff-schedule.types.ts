export type ShiftType = 'FULL_DAY';
export type StaffRoleCategory = 'SALES';
export type ShiftStatus =
  | 'CHUA_NHAN_CA'
  | 'DANG_TRUC'
  | 'HOAN_THANH'
  | 'HOAN_THANH_TRE'
  | 'VANG_MAT';

export interface StaffMember {
  id: string;
  numericId: number;
  name: string;
  phone: string;
  email?: string;
  role: StaffRoleCategory;
  roleLabel: string;
  showroomId: string;
  showroomName: string;
  avatarColor: string;
}

export interface ShiftAssignment {
  id: string;
  numericId?: number;
  staffId: string;
  staffNumericId?: number;
  staffName: string;
  staffCode: string;
  staffPhone?: string;
  role: StaffRoleCategory;
  roleLabel: string;
  showroomId: string;
  showroomName: string;
  dayOfWeek: number; // 0: Thứ 2 ... 6: Chủ Nhật
  dateString: string; // "03/12/2026"
  isoDate?: string; // "2026-12-03"
  shiftType: ShiftType;
  shiftHours: string;
  specificTask: string;
  status: ShiftStatus;
  checkInTime?: string | null;
  checkOutTime?: string | null;
  lateMinutes?: number;
  checkoutNote?: string | null;
  actualWorkMinutes?: number | null;
  notes?: string;
}

export interface AdminShiftWorkSummary {
  scheduleId: number;
  staffId: number;
  staffName: string;
  staffCode: string;
  dateString: string;
  status: ShiftStatus;
  checkInTime: string | null;
  checkOutTime: string | null;
  lateMinutes: number;
  actualWorkMinutes: number | null;
  checkoutNote: string | null;
  consultationsLogged: number;
  consultationsAssigned: number;
  refundsReviewed: number;
  showroomTestDrivesTotal: number;
  showroomTestDrivesCompleted: number;
}

export interface SwapRequest {
  id: string;
  numericId?: number;
  showroomId?: number | null;
  showroomName?: string;
  requesterId?: number;
  requesterName: string;
  requesterCode: string;
  requesterScheduleId?: number | null;
  currentDate: string;
  currentShift: string;
  targetStaffId?: number;
  targetStaffName: string;
  targetStaffCode: string;
  targetScheduleId?: number | null;
  targetDate: string;
  targetShift: string;
  swapMode?: 'SWAP_TWO_WAY' | 'TRANSFER_ONE_WAY' | string;
  reason: string;
  status: 'PENDING' | 'APPROVED' | 'REJECTED';
  createdAt?: string;
  decidedAt?: string | null;
}

export interface StaffScheduleStats {
  totalShiftsThisWeek: number;
  testDriveShifts: number;
  warehouseShifts: number;
  salesShifts: number;
  supervisorShifts: number;
  pendingSwapRequests: number;
  coverageRate: string;
  activeStaffCount: number;
}

export interface AutoSchedulePayload {
  showroomId?: number | null;
  startDate?: string;
  maxShiftsPerStaff?: number;
  strategy?: 'BALANCED' | 'WEEKEND_HEAVY';
  replaceExisting?: boolean;
}

export interface AutoScheduleResult {
  totalShiftsCreated: number;
  totalStaffAssigned: number;
  coverageRate: number;
  avgShiftsPerStaff: number;
  avgHoursPerStaff: number;
  strategy: string;
  message: string;
  schedules: ShiftAssignment[];
}

export interface CreateShiftPayload {
  staffId: number;
  showroomId: number;
  ngayTruc: string; // "YYYY-MM-DD"
  caTruc: string; // "CA_HANH_CHINH"
  ghiChu?: string;
}

export interface CreateSwapPayload {
  requesterId: number;
  requesterScheduleId: number;
  targetStaffId: number;
  targetScheduleId?: number;
  reason: string;
}

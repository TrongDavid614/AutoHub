export interface StaffKpiStat {
  id: string;
  title: string;
  value: string;
  subtitle: string;
  badgeText: string;
  badgeType: 'success' | 'warning' | 'danger' | 'info';
}

export interface HourlyTestDriveSlot {
  slot: string;
  count: number;
  max: number;
  label: string;
  highlight: boolean;
}

export interface DepositStatusSegment {
  label: string;
  count: number;
  percent: number;
  color: string;
  text: string;
}

export interface WorkspaceUrgentDeposit {
  id: string;
  depositCode: string;
  customerName: string;
  customerPhone: string;
  carModel: string;
  variant: string;
  depositAmount: number;
  remainingSeconds: number;
  assignedVin?: string | null;
  status: string;
  createdAt?: string;
}

export interface WorkspaceSidebarCounts {
  totalLeads: number;
  pendingLeads: number;
  totalTestDrives: number;
  totalDeposits: number;
  activeDeposits: number;
  pendingRefunds: number;
  pendingOrders?: number;
}

export interface WorkspaceMetricsResponse {
  kpis: StaffKpiStat[];
  hourlyTestDrives: HourlyTestDriveSlot[];
  totalTestDrivesCount: number;
  depositBreakdown: DepositStatusSegment[];
  totalDepositsCount: number;
  todayTimeline: TodayTimelineSlot[];
  urgentDeposits: WorkspaceUrgentDeposit[];
  sidebarCounts: WorkspaceSidebarCounts;
}

export interface AvailableVinOption {
  id: string;
  vin: string;
  model: string;
  color: string;
  location: string;
}

export interface DemoCarOption {
  id: string;
  bienSo: string;
  model: string;
  showroom: string;
  showroomId?: number;
  phienBanId?: number;
  trangThai: string;
}

export interface TodayTimelineSlot {
  id: string;
  carModel: string;
  licensePlate: string;
  timeSlot: string;
  customerName: string;
  customerPhone: string;
  staffName: string;
  status: 'SCHEDULED' | 'IN_PROGRESS' | 'COMPLETED' | 'PENDING' | 'CONFIRMED' | 'CANCELLED' | string;
  createdAt?: string;
}

export interface ConsultationLead {
  id: string;
  customerName: string;
  phone: string;
  email: string;
  interestedCar: string;
  preferredTime: string;
  assignedStaff?: string;
  status: 'PENDING' | 'CONTACTED' | 'CLOSED';
  createdAt?: string;
  receivedAt?: string;
  userJourney?: {
    time: string;
    action: string;
    detail: string;
    dwellTime?: string;
  }[];
  aiPersona?: {
    personaGroup: string;
    financialReadiness: string;
    primaryConcern: string;
    suggestedPitch: string;
    recommendedQuestions: string[];
  };
  notes?: string;
  callHistory?: string[];
}

export interface StaffTestDriveBooking {
  id: string;
  bookingCode: string;
  customerName: string;
  customerPhone?: string;
  phone?: string;
  driverLicenseNumber?: string;
  carModel: string;
  phienBanId?: number;
  showroomId?: number;
  preferredTime?: string;
  createdAt?: string;
  scheduledTime?: string;
  locationType?: 'SHOWROOM' | 'HOME';
  pickupLocation?: string;
  assignedDemoCar?: string;
  assignedDemoPlate?: string;
  status: 'PENDING' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED';
  hasValidLicense?: boolean;
  licenseVerified?: boolean;
  satisfactionRating?: number;
  customerPurchaseIntent?: string;
  notes?: string;
}

export interface StaffDepositRecord {
  id: string;
  depositCode: string;
  customerName: string;
  customerPhone: string;
  identityCardNumber: string;
  carModel: string;
  variant: string;
  exteriorColor?: string;
  depositAmount: number;
  remainingSeconds: number; // 72h countdown
  assignedVin?: string;
  sepayTxnRef: string;
  status: 'PAID' | 'VIN_ASSIGNED' | 'CONTRACT_SIGNED' | 'COMPLETED' | 'REFUND_REQUESTED' | 'REFUNDED';
  createdAt?: string;
}

export interface StaffRefundDocket {
  id: string;
  docketCode?: string;
  depositCode: string;
  customerName: string;
  identityCardNumber: string;
  carModel: string;
  depositAmount: number;
  reason: string;
  reasonType?: string;
  rejectionReason?: string | null;
  bankName: string;
  bankAccountNumber: string;
  bankAccountHolder: string;
  createdAt?: string;
  submittedAt: string;
  rejectionLetterFileName?: string;
  evidenceUrls?: string[];
  checklist?: {
    within72h: boolean;
    validBankLetter: boolean;
    noVatInvoice: boolean;
  };
  status: 'REFUND_REQUESTED' | 'PENDING' | 'VERIFIED' | 'APPROVED' | 'REFUNDED' | 'REJECTED';
}

export interface StaffFulfillmentOrder {
  id: string;
  orderCode: string;
  customerName: string;
  customerPhone: string;
  shippingAddress: string;
  paymentMethod?: 'SEPAY' | 'COD' | 'VNPAY';
  totalAmount: number;
  createdAt?: string;
  orderDate?: string;
  status: 'NEED_PACK' | 'PACKING' | 'SHIPPED';
  items: {
    sku: string;
    name: string;
    shelfLocation: string;
    quantity: number;
    price: number;
  }[];
  trackingNumber?: string;
  shippedAt?: string;
  courier?: string;
}

export interface StaffReturnItem {
  id: string;
  rmaCode: string;
  originalOrderCode: string;
  customerName: string;
  customerPhone: string;
  accessoryName: string;
  quantity?: number;
  desiredResolution?: string;
  newTrackingNumber?: string;
  reason: string;
  createdAt?: string;
  requestedAt: string;
  evidenceImages: string[];
  inspectionNotes?: string;
  status: 'RETURN_REQUESTED' | 'INSPECTING' | 'RESOLVED' | 'REJECTED' | 'APPROVED' | 'COMPLETED';
  resolution?: 'REPLACE_NEW' | 'REFUND_MONEY' | 'REJECT' | 'DOI_HANG' | 'HOAN_TIEN';
}

export interface CrossBranchStock {
  accessoryId?: number;
  sku: string;
  name: string;
  category: string;
  shelfLocation: string;
  currentShowroomId?: number;
  currentShowroomName?: string;
  localStock: number;
  branches: {
    showroomId?: number;
    branchName: string;
    stock: number;
  }[];
}

export interface StockTransferTicket {
  id: string;
  transferCode: string;
  accessoryId: number;
  sku: string;
  accessoryName: string;
  fromShowroomId: number;
  fromShowroomName: string;
  toShowroomId: number;
  toShowroomName: string;
  quantity: number;
  status: 'DANG_VAN_CHUYEN' | 'DA_TIEP_NHAN' | 'DA_HUY' | string;
  reason: string;
  createdBy: string;
  confirmedBy?: string | null;
  createdAt: string;
  completedAt?: string | null;
}

export interface DemoMaintenanceRecord {
  id: string;
  ticketCode: string;
  demoCarId: string;
  licensePlate: string;
  carModel: string;
  maintenanceItem: string;
  odoAtMaintenance: number;
  startDate: string;
  expectedReturnDate: string;
  actualReturnDate?: string | null;
  status: 'DA_LEN_LICH' | 'DANG_BAO_DUONG' | 'HOAN_TAT' | 'DA_HUY' | string;
  notes?: string | null;
  createdBy: string;
}

export interface StaffCarModelOption {
  id: number;
  name: string;
}

export interface CreateDemoFleetCarPayload {
  licensePlate: string;
  carModelId?: number;
  carModelName: string;
  currentOdo: number;
  lastMaintenanceDate?: string;
  nextMaintenanceDate: string;
}

export interface DemoFleetCar {
  id: string;
  licensePlate: string;
  carModel: string;
  showroomName?: string;
  variant?: string;
  color?: string;
  currentOdoKm?: number;
  currentOdo?: number;
  nextServiceKm?: number;
  lastServiceDate?: string;
  lastMaintenanceDate?: string;
  nextMaintenanceDate?: string;
  status: 'SAN_SANG' | 'DANG_CHAY_THU' | 'BAO_DUONG';
  maintenanceReason?: string | null;
  expectedReturnDate?: string | null;
  maintenanceHistory?: DemoMaintenanceRecord[];
}

export type ShiftAttendanceStatus =
  | 'CHUA_NHAN_CA'
  | 'DANG_TRUC'
  | 'HOAN_THANH'
  | 'HOAN_THANH_TRE'
  | 'VANG_MAT';

export interface StaffProfile {
  id: number;
  staffCode: string;
  fullName: string;
  role: string;
  roleLabel: string;
  showroomId?: number | null;
  showroomName: string;
  email: string;
  phone: string;
  accountStatus: string;
}

export interface StaffScheduleItem {
  staffCode: string;
  shift: string;
  assignedShowroom: string;
}

export interface StaffShiftCard {
  id: number;
  staffId: number;
  staffCode: string;
  staffName: string;
  showroomId: number | null;
  showroomName: string;
  ngayTruc: string; // yyyy-MM-dd
  dateString: string; // dd/MM/yyyy
  dayOfWeek: number; // 0..6
  dayLabel: string;
  caTruc: string; // CA_HANH_CHINH
  shiftLabel: string;
  shiftHours: string; // 08:00 - 17:30
  specificTask: string;
  status: ShiftAttendanceStatus;
  checkInTime: string | null;
  checkOutTime: string | null;
  lateMinutes: number;
  checkoutNote: string | null;
  actualWorkMinutes: number | null;
  isMine: boolean;
  isToday: boolean;
  canCheckIn: boolean;
  checkInDisabledReason: string | null;
  canCheckOut: boolean;
  checkOutDisabledReason: string | null;
}

export interface StaffWeeklyScheduleResponse {
  serverNow: string;
  todayIso: string;
  currentWeekStart: string;
  selectedWeekStart: string;
  selectedWeekEnd: string;
  showroomId: number | null;
  showroomName: string;
  todayShift: StaffShiftCard | null;
  weekShifts: StaffShiftCard[];
  upcomingShifts: StaffShiftCard[];
  shiftHistory: StaffShiftCard[];
  availablePastWeekStarts: string[];
}

export interface StaffSwapRequestItem {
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

export interface StaffColleagueSwapOption {
  id: number;
  staffCode: string;
  fullName: string;
  phone?: string;
  swappableShifts: StaffShiftCard[];
  occupiedDates: string[];
}

export interface StaffSwapOptionsResponse {
  showroomId: number | null;
  showroomName: string;
  mySwappableShifts: StaffShiftCard[];
  myOccupiedDates: string[];
  colleagues: StaffColleagueSwapOption[];
  mySwapRequests: StaffSwapRequestItem[];
}

export interface StaffCreateSwapPayload {
  requesterScheduleId: number;
  targetStaffId: number;
  targetScheduleId?: number | null;
  reason: string;
}

export interface StaffAiReplySuggestionDto {
  consultationId: number;
  customerName: string;
  interestedCar: string;
  suggestedReply: string;
  stockNote: string;
  latencyMs: number;
}

export type StaffNotificationCategory =
  | 'DEPOSIT'
  | 'REFUND'
  | 'CONSULTATION'
  | 'TEST_DRIVE'
  | 'FULFILLMENT'
  | 'RETURN'
  | 'FLEET';

export type StaffNotificationPriority = 'CRITICAL' | 'HIGH' | 'NORMAL';
export type StaffNotificationPriorityGroup = 'RED' | 'NORMAL';

export interface StaffNotificationItem {
  id: string;
  entityId: string;
  type: string;
  category: StaffNotificationCategory;
  priority: StaffNotificationPriority;
  priorityGroup: StaffNotificationPriorityGroup;
  badgeLabel: string;
  title: string;
  subtitle: string;
  targetPath: string;
  dueAt?: string | null;
  createdAt?: string | null;
  overdue: boolean;
}

export interface StaffNotificationsResponse {
  count: number;
  urgentCount: number;
  remainingCount: number;
  items: StaffNotificationItem[];
  allowedCategories: StaffNotificationCategory[];
  etag: string;
  generatedAt: string;
}

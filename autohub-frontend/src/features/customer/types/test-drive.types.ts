export type TestDriveStatus = 'PENDING' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED';

export interface ShowroomOption {
  id: number;
  tenShowroom: string;
  diaChi: string;
  soDienThoai?: string;
  gioMoCua: string;
  gioDongCua: string;
  provinceName?: string;
  demoCarCount?: number;
}

export interface TestDriveItem {
  id: number;
  bookingCode: string;
  carModelName: string;
  carVariant: string;
  carImageUrl: string;
  showroomName: string;
  showroomAddress: string;
  locationType: 'SHOWROOM' | 'HOME';
  bookingDate: string;
  timeSlot: string;
  status: TestDriveStatus;
  hasDrivingLicense: boolean;
  demoCarPlate?: string | null;
  consultantName?: string | null;
  evaluationNote?: string | null;
  createdAt: string;
}

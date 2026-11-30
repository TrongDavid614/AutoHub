export interface RegistrationFee {
  id: number;
  tinhThanhId: number;
  tenTinhThanh: string;
  phanVungBienSo: string;
  tyLePhiTruocBa: number;
  phiCapBienSo: number;
  phiDangKiem: number;
  phiBaoTriDuongBo: number;
  phiBaoHiemTnds: number;
  ngayApDung?: string;
  ngayHetHieuLuc?: string | null;
}

export interface FeeOverviewData {
  provincialFees: RegistrationFee[];
}

export interface UpdateRegistrationFeePayload {
  tyLePhiTruocBa: number;
  phiCapBienSo: number;
  phiDangKiem: number;
  phiBaoTriDuongBo: number;
  phiBaoHiemTnds: number;
}

export interface BatchUpdateFeePayload {
  provincialFees: RegistrationFee[];
}

export interface AdminRegistrationFee {
  id: number;
  provinceId: number;
  provinceName: string;
  region: string;
  licensePlateZone: string;
  registrationTaxRate: number;
  electricTaxRate: number;
  licensePlateFee: number;
  inspectionFee: number;
  roadMaintenanceFee: number;
  mandatoryInsuranceFee: number;
  effectiveDate: string;
  expiryDate?: string;
  active: boolean;
}

export interface CreateRegistrationFeePayload {
  provinceId: number;
  registrationTaxRate: number;
  licensePlateFee: number;
  inspectionFee?: number;
  roadMaintenanceFee?: number;
  mandatoryInsuranceFee?: number;
  effectiveDate?: string;
  expiryDate?: string;
}

export interface UpdateRegistrationFeePayload {
  registrationTaxRate?: number;
  licensePlateFee?: number;
  inspectionFee?: number;
  roadMaintenanceFee?: number;
  mandatoryInsuranceFee?: number;
  effectiveDate?: string;
  expiryDate?: string;
}

export interface FeeStats {
  totalProvinces: number;
  configuredProvinces: number;
  avgRegistrationTaxRate: number;
  evTaxRate: number;
  kv1LicensePlateFee?: number;
  kv2LicensePlateFee?: number;
  configuredProvinceIds?: number[];
}

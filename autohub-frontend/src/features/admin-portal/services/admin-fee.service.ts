import { axiosClient } from '@/lib/axios';
import { API_CONFIG } from '@/config/api.config';
import type { ApiResponse, PageResponse } from '@/types/api.types';
import type {
  AdminRegistrationFee,
  CreateRegistrationFeePayload,
  UpdateRegistrationFeePayload,
  FeeStats,
} from '@/types/fee.types';
import type { ProvinceOption } from '@/types/showroom.types';

export interface GetFeesParams {
  keyword?: string;
  page?: number;
  size?: number;
}

export const adminFeeService = {
  async getFees(params?: GetFeesParams, signal?: AbortSignal): Promise<PageResponse<AdminRegistrationFee>> {
    const queryParams: Record<string, string | number> = {
      page: params?.page ?? 0,
      size: params?.size ?? 10,
    };
    if (params?.keyword && params.keyword.trim()) {
      queryParams.keyword = params.keyword.trim();
    }
    const res = await axiosClient.get<unknown, ApiResponse<PageResponse<AdminRegistrationFee>>>(
      API_CONFIG.ENDPOINTS.ADMIN.FEE_TABLE,
      { params: queryParams, signal }
    );
    return res.data || {
      items: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 1,
      first: true,
      last: true,
    };
  },

  async createFee(payload: CreateRegistrationFeePayload): Promise<AdminRegistrationFee> {
    const res = await axiosClient.post<unknown, ApiResponse<AdminRegistrationFee>>(
      API_CONFIG.ENDPOINTS.ADMIN.FEE_TABLE,
      payload
    );
    return res.data;
  },

  async updateFee(id: number, payload: UpdateRegistrationFeePayload): Promise<AdminRegistrationFee> {
    const res = await axiosClient.put<unknown, ApiResponse<AdminRegistrationFee>>(
      `${API_CONFIG.ENDPOINTS.ADMIN.FEE_TABLE}/${id}`,
      payload
    );
    return res.data;
  },

  async deleteFee(id: number): Promise<void> {
    await axiosClient.delete<unknown, ApiResponse<void>>(
      `${API_CONFIG.ENDPOINTS.ADMIN.FEE_TABLE}/${id}`
    );
  },

  async getStats(signal?: AbortSignal): Promise<FeeStats> {
    const res = await axiosClient.get<unknown, ApiResponse<FeeStats>>(
      API_CONFIG.ENDPOINTS.ADMIN.FEES_STATS,
      { signal }
    );
    return (
      res.data || {
        totalProvinces: 0,
        configuredProvinces: 0,
        avgRegistrationTaxRate: 10.0,
        evTaxRate: 0.0,
        kv1LicensePlateFee: 20000000,
        kv2LicensePlateFee: 1000000,
        configuredProvinceIds: [],
      }
    );
  },

  async getProvinces(signal?: AbortSignal): Promise<ProvinceOption[]> {
    const res = await axiosClient.get<unknown, ApiResponse<ProvinceOption[]>>(
      API_CONFIG.ENDPOINTS.ADMIN.SHOWROOMS_PROVINCES,
      { signal }
    );
    return res.data || [];
  },
};

package com.autohub.modules.customer.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.security.CurrentUserResolver;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.entity.SoDiaChi;
import com.autohub.core.user.repository.SoDiaChiRepository;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/customer/addresses")
@RequiredArgsConstructor
public class CustomerAddressController {

    private final SoDiaChiRepository soDiaChiRepository;
    private final CurrentUserResolver currentUserResolver;

    @Getter
    @Setter
    public static class AddressRequestDto {
        private Long customerId;
        private String recipientName;
        private String phoneNumber;
        private String provinceCity;
        private String district;
        private String ward;
        private String detailedAddress;
        private Boolean isDefault;
        private String tag;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyAddresses(@RequestParam(required = false) Long customerId) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        List<SoDiaChi> list = soDiaChiRepository.findByNguoiDungId(user.getId());

        List<Map<String, Object>> result = list.stream().map(this::mapToDto).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy danh sách sổ địa chỉ thành công"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Map<String, Object>>> addAddress(@RequestBody AddressRequestDto req) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        Long finalUserId = user.getId();
        boolean isDefault = Boolean.TRUE.equals(req.getIsDefault()) || soDiaChiRepository.findByNguoiDungId(finalUserId).isEmpty();
        if (isDefault) {
            unsetDefaultAddresses(finalUserId);
        }

        SoDiaChi address = SoDiaChi.builder()
                .nguoiDung(user)
                .hoTenNguoiNhan(req.getRecipientName() != null && !req.getRecipientName().isBlank() ? req.getRecipientName().trim() : user.getHoTen())
                .soDienThoai(req.getPhoneNumber() != null && !req.getPhoneNumber().isBlank() ? req.getPhoneNumber().trim() : user.getSoDienThoai())
                .tinhThanh(req.getProvinceCity() != null ? req.getProvinceCity().trim() : "")
                .quanHuyen(req.getDistrict() != null ? req.getDistrict().trim() : "")
                .phuongXa(req.getWard() != null ? req.getWard().trim() : "")
                .diaChiChiTiet(req.getDetailedAddress() != null ? req.getDetailedAddress().trim() : "")
                .macDinh(isDefault)
                .build();

        SoDiaChi saved = soDiaChiRepository.save(address);
        log.info("[Address] Đã lưu địa chỉ mới ID: {} cho khách hàng: {}", saved.getId(), user.getEmail());
        return ResponseEntity.ok(ApiResponse.ok(mapToDto(saved), "Thêm địa chỉ mới vào sổ địa chỉ thành công"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Map<String, Object>>> updateAddress(@PathVariable Long id, @RequestBody AddressRequestDto req) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        SoDiaChi address = soDiaChiRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ ID: " + id));
        currentUserResolver.assertOwnerOrStaff(address.getNguoiDung(), user, "địa chỉ");

        if (req.getRecipientName() != null) address.setHoTenNguoiNhan(req.getRecipientName());
        if (req.getPhoneNumber() != null) address.setSoDienThoai(req.getPhoneNumber());
        if (req.getProvinceCity() != null) address.setTinhThanh(req.getProvinceCity());
        if (req.getDistrict() != null) address.setQuanHuyen(req.getDistrict());
        if (req.getWard() != null) address.setPhuongXa(req.getWard());
        if (req.getDetailedAddress() != null) address.setDiaChiChiTiet(req.getDetailedAddress());

        if (Boolean.TRUE.equals(req.getIsDefault())) {
            Long ownerId = address.getNguoiDung() != null ? address.getNguoiDung().getId() : user.getId();
            unsetDefaultAddresses(ownerId);
            address.setMacDinh(true);
        }

        SoDiaChi saved = soDiaChiRepository.save(address);
        return ResponseEntity.ok(ApiResponse.ok(mapToDto(saved), "Cập nhật địa chỉ giao hàng thành công"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteAddress(@PathVariable Long id) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        SoDiaChi address = soDiaChiRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ ID: " + id));
        currentUserResolver.assertOwnerOrStaff(address.getNguoiDung(), user, "địa chỉ");
        soDiaChiRepository.delete(address);
        return ResponseEntity.ok(ApiResponse.ok(null, "Xóa địa chỉ thành công"));
    }

    @PostMapping("/{id}/default")
    public ResponseEntity<ApiResponse<Map<String, Object>>> setDefault(@PathVariable Long id) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        SoDiaChi address = soDiaChiRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy địa chỉ ID: " + id));
        currentUserResolver.assertOwnerOrStaff(address.getNguoiDung(), user, "địa chỉ");

        Long userId = address.getNguoiDung() != null ? address.getNguoiDung().getId() : user.getId();
        unsetDefaultAddresses(userId);

        address.setMacDinh(true);
        SoDiaChi saved = soDiaChiRepository.save(address);
        return ResponseEntity.ok(ApiResponse.ok(mapToDto(saved), "Đã đặt làm địa chỉ mặc định"));
    }

    private void unsetDefaultAddresses(Long userId) {
        List<SoDiaChi> existing = soDiaChiRepository.findByNguoiDungId(userId);
        for (SoDiaChi addr : existing) {
            if (addr.isMacDinh()) {
                addr.setMacDinh(false);
                soDiaChiRepository.save(addr);
            }
        }
    }

    private Map<String, Object> mapToDto(SoDiaChi a) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", a.getId());
        map.put("userId", a.getNguoiDung() != null ? a.getNguoiDung().getId() : null);
        map.put("recipientName", a.getHoTenNguoiNhan());
        map.put("phoneNumber", a.getSoDienThoai());
        map.put("provinceCity", a.getTinhThanh());
        map.put("district", a.getQuanHuyen());
        map.put("ward", a.getPhuongXa());
        map.put("detailedAddress", a.getDiaChiChiTiet());
        map.put("isDefault", a.isMacDinh());
        map.put("tag", a.isMacDinh() ? "MẶC ĐỊNH" : "NHÀ RIÊNG");
        return map;
    }
}


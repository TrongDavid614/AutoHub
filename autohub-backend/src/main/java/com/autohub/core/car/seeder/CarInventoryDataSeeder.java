package com.autohub.core.car.seeder;

import com.autohub.core.car.service.CarInventoryProvisioningService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Ensures every active PhienBanXe in SQL Server has TonKhoXe, CO_SAN XeDinhDanh VINs,
 * and at least one SAN_SANG XeDemo so deposit checkout, VIN assignment, and test drives
 * work seamlessly for every car model on demo environments.
 */
@Slf4j
@Component
@Order(4)
@RequiredArgsConstructor
public class CarInventoryDataSeeder implements CommandLineRunner {

    private final CarInventoryProvisioningService carInventoryProvisioningService;

    @Override
    public void run(String... args) {
        try {
            int added = carInventoryProvisioningService.seedMissingInventoryForAllActiveCars();
            if (added > 0) {
                log.info("[CarInventoryDataSeeder] Đã tự động bổ sung {} bản ghi tồn kho / VIN / xe demo còn thiếu cho các dòng xe đang mở bán.", added);
            } else {
                log.info("[CarInventoryDataSeeder] Toàn bộ dòng xe đang mở bán đã có đủ tồn kho & số khung VIN.");
            }
        } catch (Exception ex) {
            log.warn("[CarInventoryDataSeeder] Bỏ qua đồng bộ tồn kho xe khi khởi động: {}", ex.getMessage());
        }
    }
}

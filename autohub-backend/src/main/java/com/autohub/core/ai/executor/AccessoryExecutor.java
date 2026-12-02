package com.autohub.core.ai.executor;

import com.autohub.core.ai.dto.AiChatMessageDto;
import com.autohub.core.ai.dto.AiExecutionResult;
import com.autohub.core.ai.dto.AiRouteDecision;
import com.autohub.core.ai.dto.AiRouteDecision.AiIntent;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool.AccessoryDetail;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

@Slf4j
@Component
@RequiredArgsConstructor
public class AccessoryExecutor implements AiIntentExecutor {

    private final AccessoryCompatibilityTool accessoryCompatibilityTool;
    private static final Locale VI_LOCALE = new Locale("vi", "VN");

    @Override
    public boolean supports(AiIntent intent) {
        return intent == AiIntent.ACCESSORY_COMPATIBILITY;
    }

    @Override
    public AiExecutionResult execute(AiRouteDecision decision, String originalPrompt) {
        log.info("[AccessoryExecutor] Tìm kiếm phụ kiện/dụng cụ cho prompt: {}", originalPrompt);
        List<AccessoryDetail> accs = accessoryCompatibilityTool.searchCompatibleAccessories(originalPrompt);
        NumberFormat nf = NumberFormat.getInstance(VI_LOCALE);

        if (accs.isEmpty()) {
            List<AccessoryDetail> catalog = accessoryCompatibilityTool.searchCompatibleAccessories("");
            StringBuilder emptyText = new StringBuilder();
            emptyText.append("Hiện tại AutoHub chưa tìm thấy dụng cụ/phụ kiện khớp trực tiếp với từ khóa của quý khách.");
            if (!catalog.isEmpty()) {
                emptyText.append("\n\n🛠️ **MỘT SỐ DỤNG CỤ & PHỤ KIỆN HIỆN CÓ TẠI AUTOHUB:**\n");
                for (int i = 0; i < Math.min(catalog.size(), 5); i++) {
                    AccessoryDetail item = catalog.get(i);
                    emptyText.append("• **").append(item.getTenPhuKien()).append("** — ")
                            .append(item.getGiaBan() != null ? nf.format(item.getGiaBan()) + " VNĐ" : "Liên hệ")
                            .append("\n");
                }
            }
            return AiExecutionResult.builder()
                    .aiAnswerText(emptyText.toString())
                    .retrievedContext("Không tìm thấy phụ kiện/dụng cụ khớp trực tiếp từ khóa: " + originalPrompt
                            + ". Tuyệt đối KHÔNG gợi ý ô tô hoặc bịa sản phẩm không có trong danh mục.")
                    .uiBlockType("NONE")
                    .recommendedAccessory(null)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of(
                            "Xem toàn bộ phụ kiện ô tô đang có sẵn",
                            "Tìm cảm biến áp suất lốp TPMS Solar",
                            "Tìm bơm lốp điện tử không dây"))
                    .build();
        }

        StringBuilder sb = new StringBuilder();
        sb.append("🛠️ **THÔNG TIN DỤNG CỤ / PHỤ KIỆN CHÍNH HÃNG AUTOHUB:**\n\n");
        for (int i = 0; i < accs.size(); i++) {
            AccessoryDetail a = accs.get(i);
            sb.append("• **").append(a.getTenPhuKien()).append("**");
            if (a.getThuongHieu() != null && !a.getThuongHieu().isBlank()) {
                sb.append(" - Thương hiệu: ").append(a.getThuongHieu());
            }
            sb.append("\n");
            sb.append("  - Giá bán: **").append(a.getGiaBan() != null ? nf.format(a.getGiaBan()) + " VNĐ" : "Liên hệ")
                    .append("**\n");
            if (a.getQuyCachLapDat() != null && !a.getQuyCachLapDat().isBlank()) {
                sb.append("  - Mô tả kỹ thuật: ").append(a.getQuyCachLapDat()).append("\n");
            }
            sb.append("  - Tình trạng kho: ").append(a.getTrangThaiTon()).append(".\n\n");
        }
        sb.append("Quý khách có thể nhấn **Thêm vào giỏ hàng** ở thẻ sản phẩm bên dưới để đặt mua ngay.");

        AccessoryDetail top = accs.get(0);
        String sku = (top.getId() != null && top.getId() == 1L)
                ? "AH-WBX-22K-GTE"
                : String.format("AH-ACC-%03d", top.getId() != null ? top.getId() : 0L);

        String description = (top.getQuyCachLapDat() != null && !top.getQuyCachLapDat().isBlank())
                ? top.getQuyCachLapDat()
                : "Dụng cụ & phụ kiện chính hãng được kiểm định chất lượng tại hệ thống AutoHub.";

        String brandLabel = (top.getThuongHieu() != null && !top.getThuongHieu().isBlank())
                ? top.getThuongHieu()
                : "AutoHub Official";

        AiChatMessageDto.AiRecommendedAccessoryDto accessoryDto = AiChatMessageDto.AiRecommendedAccessoryDto.builder()
                .accessoryId(top.getId())
                .categoryId(top.getDanhMucId())
                .categoryName(top.getTenDanhMuc())
                .brand(brandLabel)
                .stockQuantity(top.getSoLuongTon())
                .name(top.getTenPhuKien())
                .badgeTitle("CHÍNH HÃNG AUTOHUB")
                .price(top.getGiaBan() != null ? top.getGiaBan().longValue() : 0L)
                .description(description)
                .benefits(List.of(
                        "Thương hiệu: " + brandLabel,
                        "Tình trạng kho: " + top.getTrangThaiTon(),
                        "Bảo hành chính hãng tại hệ thống Showroom AutoHub"))
                .matchPercentage(100.0)
                .sku(sku)
                .imageUrl(top.getHinhAnh())
                .build();

        StringBuilder ctx = new StringBuilder();
        ctx.append("ĐÂY LÀ YÊU CẦU MUA / TRA CỨU DỤNG CỤ & PHỤ KIỆN Ô TÔ (TUYỆT ĐỐI KHÔNG PHẢI MUA XE Ô TÔ).\n");
        ctx.append("DỮ LIỆU THỰC TẾ TỪ BẢNG dbo.phu_kien:\n");
        for (int i = 0; i < accs.size(); i++) {
            AccessoryDetail a = accs.get(i);
            ctx.append(i == 0 ? "👉 [DỤNG CỤ TRỌNG TÂM #1 - GẮN THẺ SẢN PHẨM BÊN DƯỚI]: " : "   [" + (i + 1) + "]. ")
                    .append(a.getTenPhuKien())
                    .append(" | Thương hiệu: ").append(a.getThuongHieu())
                    .append(" | Giá bán: ").append(a.getGiaBan() != null ? nf.format(a.getGiaBan()) + " VNĐ" : "Liên hệ")
                    .append(" | Kho: ").append(a.getTrangThaiTon())
                    .append(" | Mô tả: ").append(a.getQuyCachLapDat() != null ? a.getQuyCachLapDat() : "")
                    .append("\n");
        }
        ctx.append("\nLUẬT CỨNG: Chỉ trả lời về đúng dụng cụ/phụ kiện [DỤNG CỤ TRỌNG TÂM #1] (")
                .append(top.getTenPhuKien())
                .append(") và các dụng cụ trong danh sách trên. KHÔNG giới thiệu xe ô tô hay sản phẩm khác.");

        return AiExecutionResult.builder()
                .aiAnswerText(sb.toString())
                .retrievedContext(ctx.toString())
                .uiBlockType("ACCESSORY_LIST")
                .recommendedAccessory(accessoryDto)
                .recommendedVehicle(null)
                .suggestedPrompts(List.of(
                        "Thêm " + top.getTenPhuKien() + " vào giỏ hàng",
                        "Xem chi tiết dụng cụ & phụ kiện khác",
                        "Kiểm tra tồn kho " + top.getTenPhuKien()))
                .build();
    }
}

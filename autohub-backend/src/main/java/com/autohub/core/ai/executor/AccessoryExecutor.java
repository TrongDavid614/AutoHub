package com.autohub.core.ai.executor;

import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.ai.dto.AiChatMessageDto;
import com.autohub.core.ai.dto.AiChatRequest;
import com.autohub.core.ai.dto.AiExecutionResult;
import com.autohub.core.ai.dto.AiRouteDecision;
import com.autohub.core.ai.dto.AiRouteDecision.AiIntent;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool.AccessoryDetail;
import com.autohub.core.ai.tools.AccessoryOrderTool;
import com.autohub.core.ai.tools.AccessoryOrderTool.AccessoryPaymentCheckResult;
import com.autohub.core.ai.tools.AccessoryOrderTool.CartActionResult;
import com.autohub.core.ai.tools.AccessoryOrderTool.OrderActionResult;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.entity.SoDiaChi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class AccessoryExecutor implements AiIntentExecutor {

    private final AccessoryCompatibilityTool accessoryCompatibilityTool;
    private final AccessoryOrderTool accessoryOrderTool;

    private static final Locale VI_LOCALE = new Locale("vi", "VN");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(0[0-9]{9})");
    private static final Pattern QTY_EXPLICIT_PATTERN = Pattern.compile("(?i)(?:số lượng|sl|x|\\*)\\s*(\\d{1,2})\\b");
    private static final Pattern QTY_UNIT_PATTERN = Pattern.compile("(?i)\\b(\\d{1,2})\\s*(?:bộ|cái|chiếc|cặp|bình|chai|hộp|tấm)\\b");
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(?i)#?(?:AH[-_\\s]*ACC[-_\\s]*[A-Z0-9\\-_]+|ACC[-_\\s]*\\d{4,12})");

    @Autowired
    public AccessoryExecutor(
            AccessoryCompatibilityTool accessoryCompatibilityTool,
            AccessoryOrderTool accessoryOrderTool) {
        this.accessoryCompatibilityTool = accessoryCompatibilityTool;
        this.accessoryOrderTool = accessoryOrderTool;
    }

    public AccessoryExecutor(AccessoryCompatibilityTool accessoryCompatibilityTool) {
        this(accessoryCompatibilityTool, null);
    }

    @Override
    public boolean supports(AiIntent intent) {
        return intent == AiIntent.ACCESSORY_COMPATIBILITY;
    }

    @Override
    public AiExecutionResult execute(AiRouteDecision decision, String originalPrompt) {
        return execute(decision, AiChatRequest.builder().prompt(originalPrompt).build());
    }

    @Override
    public AiExecutionResult execute(AiRouteDecision decision, AiChatRequest request) {
        String prompt = request != null && request.getPrompt() != null ? request.getPrompt().trim() : "";
        String pLower = prompt.toLowerCase();
        log.info("[AccessoryExecutor] Xử lý yêu cầu phụ kiện: prompt='{}', contextAcc='{}', awaiting={}",
                prompt,
                request != null ? request.getContextAccessoryName() : null,
                request != null ? request.getAwaitingAccessoryOrder() : null);

        // 0. KIỂM TRA THANH TOÁN SEPAY / TRẠNG THÁI ĐƠN PHỤ KIỆN
        if (accessoryOrderTool != null && isPaymentCheckRequest(pLower, prompt, request)) {
            return handlePaymentCheck(prompt, request);
        }

        // 1. THÊM PHỤ KIỆN VÀO GIỎ HÀNG
        if (accessoryOrderTool != null && isAddToCartRequest(pLower)) {
            return handleAddToCart(prompt, request);
        }

        // 2. ĐẶT HÀNG PHỤ KIỆN TRỰC TIẾP (COD / SEPAY VIETQR)
        if (accessoryOrderTool != null && isOrderCreationRequest(prompt, pLower, request)) {
            return handleOrderCreation(prompt, pLower, request);
        }

        // 3. TÌM KIẾM & GỢI Ý PHỤ KIỆN CHUẨN (MẶC ĐỊNH)
        return handleCatalogSearch(prompt);
    }

    private AiExecutionResult handlePaymentCheck(String prompt, AiChatRequest request) {
        String effectiveCheckInput = ORDER_CODE_PATTERN.matcher(prompt).find()
                ? prompt
                : (request != null && request.getContextAccessoryOrderCode() != null && !request.getContextAccessoryOrderCode().isBlank()
                        ? request.getContextAccessoryOrderCode()
                        : prompt);
        AccessoryPaymentCheckResult res = accessoryOrderTool.checkAccessoryOrderPayment(effectiveCheckInput);
        boolean isConfirmed = request != null && Boolean.TRUE.equals(request.getTransactionConfirmed());

        if (res.isFound() && !res.isPaid() && res.getVietQrUrl() != null && !isConfirmed) {
            String summary = "Đơn hàng " + res.getMaDonHang() + " • Tổng thanh toán: " + res.getTongTien();
            String msg = "🔐 **XÁC NHẬN TRƯỚC KHI HIỂN THỊ MÃ QR THANH TOÁN**\n\n"
                    + "• Mã đơn hàng: **" + res.getMaDonHang() + "**\n"
                    + "• Tổng thanh toán: **" + res.getTongTien() + "**\n\n"
                    + "**Bạn có chắc chắn muốn xác nhận giao dịch này không?**";
            return AiExecutionResult.builder()
                    .aiAnswerText(msg)
                    .retrievedContext(msg)
                    .uiBlockType("NONE")
                    .pendingTransaction(AiChatMessageDto.PendingTransactionDto.builder()
                            .transactionType("ACCESSORY_PAYMENT_QR")
                            .title("Xác nhận thanh toán đơn phụ kiện")
                            .question("Bạn có chắc chắn muốn xác nhận giao dịch này không?")
                            .summary(summary)
                            .actionPrompt(prompt)
                            .build())
                    .recommendedAccessory(null)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of("Xác nhận", "Hủy"))
                    .build();
        }

        List<String> prompts = res.isPaid()
                ? List.of("Xem phụ kiện ô tô nổi bật", "Tôi muốn đặt phụ kiện")
                : (res.getMaDonHang() != null
                        ? List.of("Kiểm tra thanh toán đơn " + res.getMaDonHang(), "Tôi muốn đặt thêm phụ kiện")
                        : List.of("Tôi muốn đặt phụ kiện", "Xem toàn bộ phụ kiện ô tô đang có sẵn"));

        return AiExecutionResult.builder()
                .aiAnswerText(res.getMessage())
                .retrievedContext(res.getMessage())
                .uiBlockType("NONE")
                .recommendedAccessory(null)
                .recommendedVehicle(null)
                .suggestedPrompts(prompts)
                .build();
    }

    private AiExecutionResult handleAddToCart(String prompt, AiChatRequest request) {
        int qty = extractQuantity(prompt);
        String cleanKeyword = sanitizeAccessoryKeyword(prompt);
        if (cleanKeyword.isBlank() && request != null && request.getContextAccessoryName() != null) {
            cleanKeyword = request.getContextAccessoryName();
        }
        CartActionResult res = accessoryOrderTool.addAccessoryToCart(cleanKeyword, qty, null);

        List<AccessoryDetail> matchedList = accessoryCompatibilityTool.searchCompatibleAccessories(cleanKeyword);
        AccessoryDetail top = matchedList.isEmpty() ? null : matchedList.get(0);
        AiChatMessageDto.AiRecommendedAccessoryDto cardDto = top != null ? buildAccessoryDto(top) : null;

        if (res.isSuccess()) {
            String replyText = String.format(
                    """
                    🛒 **ĐÃ THÊM PHỤ KIỆN VÀO GIỎ HÀNG THÀNH CÔNG!**

                    • 🔧 **Sản phẩm:** **%s**
                    • 🔢 **Số lượng hiện có trong giỏ:** **%d**
                    • 💵 **Đơn giá:** %s
                    • 💰 **Tạm tính dòng hàng:** **%s**

                    👉 Quý khách có thể tiếp tục mua thêm, mở trang **Giỏ hàng & Thanh toán**, hoặc nhắn đặt hàng trực tiếp ngay tại đây!
                    """.trim(),
                    res.getTenPhuKien(), res.getSoLuong(), res.getDonGia(), res.getTongTienTamTinh());

            return AiExecutionResult.builder()
                    .aiAnswerText(replyText)
                    .retrievedContext(replyText)
                    .uiBlockType(cardDto != null ? "ACCESSORY_LIST" : "NONE")
                    .recommendedAccessory(cardDto)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of(
                            "Đặt hàng ngay " + res.getTenPhuKien(),
                            "Đặt " + res.getTenPhuKien() + " về địa chỉ mặc định (SEPAY)",
                            "Xem thêm phụ kiện ô tô khác"))
                    .build();
        }

        return AiExecutionResult.builder()
                .aiAnswerText(res.getMessage())
                .retrievedContext(res.getMessage())
                .uiBlockType(cardDto != null ? "ACCESSORY_LIST" : "NONE")
                .recommendedAccessory(cardDto)
                .recommendedVehicle(null)
                .suggestedPrompts(top != null
                        ? List.of("Đặt hàng ngay " + top.getTenPhuKien(), "Xem thêm phụ kiện ô tô khác")
                        : List.of("Xem toàn bộ phụ kiện ô tô đang có sẵn", "Tôi muốn đặt phụ kiện"))
                .build();
    }

    private AiExecutionResult handleOrderCreation(String prompt, String pLower, AiChatRequest request) {
        NumberFormat nf = NumberFormat.getInstance(VI_LOCALE);
        ParsedOrderInput parsed = parseOrderInput(prompt, pLower, request);

        // Chưa xác định được sản phẩm phụ kiện cụ thể (VD: "tôi muốn đặt phụ kiện")
        if (parsed.matchedAccessory == null) {
            List<AccessoryDetail> catalog = accessoryCompatibilityTool.searchCompatibleAccessories("");
            StringBuilder sb = new StringBuilder();
            sb.append("🛒 **CHỌN PHỤ KIỆN ĐỂ ĐẶT HÀNG TẠI AUTOHUB:**\n\n");
            if (!catalog.isEmpty()) {
                sb.append("Dưới đây là các phụ kiện chính hãng đang sẵn kho:\n");
                for (int i = 0; i < Math.min(catalog.size(), 5); i++) {
                    AccessoryDetail item = catalog.get(i);
                    sb.append(i + 1).append(". **").append(item.getTenPhuKien()).append("** — **")
                            .append(item.getGiaBan() != null ? nf.format(item.getGiaBan()) + " VNĐ" : "Liên hệ")
                            .append("** (").append(item.getTrangThaiTon()).append(")\n");
                }
            }
            sb.append("\n👉 **Quý khách muốn đặt sản phẩm nào?** Có thể chọn nhanh bên dưới hoặc nhắn theo mẫu:\n");
            sb.append("`Đặt [Tên phụ kiện] x[Số lượng], [Họ tên], [SĐT 10 số], [Địa chỉ giao hàng], [COD hoặc SEPAY]`\n");
            sb.append("*(Ví dụ: `Đặt Bộ gối tựa đầu x1, Nguyễn Văn A, 0912345678, 123 Lê Lợi Q1 TP.HCM, SEPAY`)*");

            List<String> prompts = new ArrayList<>();
            for (int i = 0; i < Math.min(catalog.size(), 3); i++) {
                prompts.add("Đặt hàng ngay " + catalog.get(i).getTenPhuKien());
            }
            prompts.add("Kiểm tra thanh toán đơn AH-ACC");

            return AiExecutionResult.builder()
                    .aiAnswerText(sb.toString().trim())
                    .retrievedContext(sb.toString().trim())
                    .uiBlockType("NONE")
                    .recommendedAccessory(null)
                    .recommendedVehicle(null)
                    .suggestedPrompts(prompts)
                    .build();
        }

        PhuKien matchedItem = parsed.matchedAccessory;
        AccessoryDetail cardDetail = accessoryCompatibilityTool
                .searchCompatibleAccessories(matchedItem.getTenPhuKien())
                .stream()
                .findFirst()
                .orElse(null);
        AiChatMessageDto.AiRecommendedAccessoryDto cardDto = cardDetail != null ? buildAccessoryDto(cardDetail) : null;

        NguoiDung currentUser = accessoryOrderTool.resolveUserOrNull(parsed.phone);
        SoDiaChi defaultAddr = currentUser != null ? accessoryOrderTool.findDefaultAddress(currentUser.getId()) : null;
        String defaultAddrStr = accessoryOrderTool.formatFullAddress(defaultAddr);

        boolean hasEnoughToSubmit = parsed.phone != null
                || (currentUser != null && parsed.useDefaultAddress && defaultAddrStr != null);

        if (!hasEnoughToSubmit) {
            StringBuilder askSb = new StringBuilder();
            askSb.append("📦 **THÔNG TIN ĐẶT HÀNG PHỤ KIỆN:**\n\n");
            askSb.append("• 🔧 **Sản phẩm đã chọn:** **").append(matchedItem.getTenPhuKien()).append("** (x")
                    .append(parsed.quantity).append(")\n");
            askSb.append("• 💰 **Đơn giá:** **")
                    .append(matchedItem.getGiaBan() != null ? nf.format(matchedItem.getGiaBan()) + " VNĐ" : "Liên hệ")
                    .append("** (Tồn kho: ").append(matchedItem.getSoLuongTon()).append(")\n\n");
            askSb.append("Để chốt đơn ngay, quý khách vui lòng cung cấp giúp AI các thông tin nhận hàng sau:\n");
            askSb.append("1. 👤 **Họ & tên người nhận**\n");
            askSb.append("2. 📱 **Số điện thoại liên hệ** (10 chữ số)\n");
            askSb.append("3. 📍 **Địa chỉ giao hàng chi tiết**\n");
            askSb.append("4. 💳 **Phương thức thanh toán:** `COD` (tiền mặt khi nhận) hoặc `SEPAY` (quét mã VietQR)\n\n");

            List<String> prompts = new ArrayList<>();
            if (currentUser != null && defaultAddrStr != null) {
                askSb.append("✨ *Hệ thống nhận thấy tài khoản của bạn đã có địa chỉ mặc định: **")
                        .append(defaultAddrStr).append("**. Bạn có thể bấm nút bên dưới để đặt nhanh!*\n\n");
                prompts.add("Đặt " + matchedItem.getTenPhuKien() + " về địa chỉ mặc định (COD)");
                prompts.add("Đặt " + matchedItem.getTenPhuKien() + " về địa chỉ mặc định (SEPAY)");
            } else {
                prompts.add("Thêm " + matchedItem.getTenPhuKien() + " vào giỏ hàng");
                prompts.add("Đặt " + matchedItem.getTenPhuKien() + ", Nguyễn Văn A, 0912345678, 123 Lê Lợi Q1 TP.HCM, COD");
                prompts.add("Đặt " + matchedItem.getTenPhuKien() + ", Nguyễn Văn A, 0912345678, 123 Lê Lợi Q1 TP.HCM, SEPAY");
            }
            askSb.append("*(Ví dụ nhắn nhanh: `Đặt ").append(matchedItem.getTenPhuKien())
                    .append(", Nguyễn Văn A, 0912345678, 123 Lê Lợi Q1 TP.HCM, SEPAY`)*");

            return AiExecutionResult.builder()
                    .aiAnswerText(askSb.toString().trim())
                    .retrievedContext(askSb.toString().trim())
                    .uiBlockType(cardDto != null ? "ACCESSORY_LIST" : "NONE")
                    .recommendedAccessory(cardDto)
                    .recommendedVehicle(null)
                    .suggestedPrompts(prompts)
                    .build();
        }

        String resolvedDeliveryAddress = parsed.deliveryAddress != null
                ? parsed.deliveryAddress
                : (parsed.useDefaultAddress && defaultAddrStr != null ? defaultAddrStr : "địa chỉ mặc định");
        String resolvedPaymentMethod = parsed.paymentMethod != null ? parsed.paymentMethod : "SEPAY";
        boolean isConfirmed = request != null && Boolean.TRUE.equals(request.getTransactionConfirmed());

        if (!isConfirmed) {
            String resolvedRecipient = (parsed.recipientName != null && !parsed.recipientName.isBlank())
                    ? parsed.recipientName
                    : (currentUser != null && currentUser.getHoTen() != null && !currentUser.getHoTen().isBlank()
                            ? currentUser.getHoTen()
                            : "Khách hàng AutoHub");
            String actionPrompt = String.format(
                    "Đặt %s x%d, %s, %s, %s, %s",
                    matchedItem.getTenPhuKien(),
                    parsed.quantity,
                    resolvedRecipient,
                    parsed.phone,
                    resolvedDeliveryAddress,
                    resolvedPaymentMethod);
            String paymentDisplay = "SEPAY".equalsIgnoreCase(resolvedPaymentMethod)
                    ? "Chuyển khoản tự động SePay (VietQR)"
                    : resolvedPaymentMethod;
            String summary = matchedItem.getTenPhuKien() + " (x" + parsed.quantity + ") • "
                    + resolvedRecipient + " • " + parsed.phone + " • " + paymentDisplay;
            String confirmMessage = "🔐 **XÁC NHẬN GIAO DỊCH ĐẶT HÀNG PHỤ KIỆN**\n\n"
                    + "• **Sản phẩm:** " + matchedItem.getTenPhuKien() + " (x" + parsed.quantity + ")\n"
                    + "• **Người nhận:** " + resolvedRecipient + " — **" + parsed.phone + "**\n"
                    + "• **Địa chỉ giao hàng:** " + resolvedDeliveryAddress + "\n"
                    + "• **Phương thức thanh toán:** " + paymentDisplay + "\n\n"
                    + "**Bạn có chắc chắn muốn xác nhận giao dịch này không?**";

            return AiExecutionResult.builder()
                    .aiAnswerText(confirmMessage)
                    .retrievedContext(confirmMessage)
                    .uiBlockType("NONE")
                    .pendingTransaction(AiChatMessageDto.PendingTransactionDto.builder()
                            .transactionType("ACCESSORY_ORDER")
                            .title("Xác nhận đặt hàng phụ kiện")
                            .question("Bạn có chắc chắn muốn xác nhận giao dịch này không?")
                            .summary(summary)
                            .actionPrompt(actionPrompt)
                            .build())
                    .recommendedAccessory(cardDto)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of("Xác nhận", "Hủy"))
                    .build();
        }

        // Gọi Tool chốt đơn thực tế vào CSDL sau khi khách hàng đã xác nhận
        OrderActionResult orderRes = accessoryOrderTool.createAccessoryOrder(
                matchedItem.getTenPhuKien(),
                parsed.quantity,
                parsed.recipientName,
                parsed.phone,
                parsed.deliveryAddress != null ? parsed.deliveryAddress : (parsed.useDefaultAddress ? "địa chỉ mặc định" : null),
                resolvedPaymentMethod,
                "Đặt hàng trực tiếp qua Trợ lý AI AutoHub");

        if (!orderRes.isSuccess()) {
            return AiExecutionResult.builder()
                    .aiAnswerText("⚠️ " + orderRes.getMessage())
                    .retrievedContext(orderRes.getMessage())
                    .uiBlockType(cardDto != null ? "ACCESSORY_LIST" : "NONE")
                    .recommendedAccessory(cardDto)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of(
                            "Thêm " + matchedItem.getTenPhuKien() + " vào giỏ hàng",
                            "Xem toàn bộ phụ kiện ô tô đang có sẵn"))
                    .build();
        }

        StringBuilder confirmSb = new StringBuilder();
        confirmSb.append("🎉 **ĐẶT HÀNG PHỤ KIỆN THÀNH CÔNG!**\n\n");
        confirmSb.append("• 🔖 **Mã đơn hàng:** **#").append(orderRes.getMaDonHang()).append("**\n");
        confirmSb.append("• 🔧 **Sản phẩm:** **").append(orderRes.getTenPhuKien()).append("** × ")
                .append(orderRes.getSoLuong()).append("\n");
        confirmSb.append("• 💵 **Đơn giá:** ").append(orderRes.getDonGia()).append("\n");
        confirmSb.append("• 🚚 **Vận chuyển:** ").append(orderRes.getShippingMethodName())
                .append(" — **").append(orderRes.getPhiVanChuyen()).append("**\n");
        confirmSb.append("• 💰 **Tổng thanh toán:** **").append(orderRes.getTongTien()).append("**\n");
        confirmSb.append("• 👤 **Người nhận:** ").append(orderRes.getTenNguoiNhan())
                .append(" (`").append(orderRes.getSoDienThoai()).append("`)\n");
        confirmSb.append("• 📍 **Địa chỉ giao hàng:** ").append(orderRes.getDiaChiGiao()).append("\n");
        confirmSb.append("• 💳 **Phương thức thanh toán:** ").append(orderRes.getPhuongThucThanhToan()).append("\n");
        confirmSb.append("• 🔑 **Trạng thái:** **").append(orderRes.getTrangThai()).append("**\n");

        List<String> nextPrompts;
        if (orderRes.getVietQrUrl() != null) {
            confirmSb.append("\n📲 **QUÉT MÃ VIETQR SEPAY ĐỂ THANH TOÁN TỰ ĐỘNG:**\n");
            confirmSb.append("• ⏳ **Hạn thanh toán:** ").append(orderRes.getHanThanhToan()).append("\n");
            confirmSb.append("• 🧪 **Số tiền test Sandbox (scale 1/1000):** **")
                    .append(nf.format(orderRes.getSoTienThanhToanQr())).append(" đ**\n");
            confirmSb.append("• 📝 **Nội dung chuyển khoản (bắt buộc):** `")
                    .append(orderRes.getNoiDungChuyenKhoan()).append("`\n\n");
            confirmSb.append("![Mã VietQR Thanh Toán SePay](").append(orderRes.getVietQrUrl()).append(")\n\n");
            confirmSb.append("🔄 *Sau khi chuyển khoản, bấm **Tôi đã chuyển khoản đơn "
                    + orderRes.getMaDonHang() + "** để AI xác nhận trạng thái PAID ngay!*");
            nextPrompts = List.of(
                    "Tôi đã chuyển khoản đơn " + orderRes.getMaDonHang(),
                    "Xem thêm phụ kiện ô tô khác");
        } else {
            confirmSb.append("\n✅ *Đơn hàng COD đã được ghi nhận vào hệ thống AutoHub Logistics. Nhân viên kho sẽ sớm liên hệ xác nhận giao hàng!*");
            nextPrompts = List.of(
                    "Kiểm tra trạng thái đơn " + orderRes.getMaDonHang(),
                    "Tôi muốn đặt thêm phụ kiện");
        }

        String finalMsg = confirmSb.toString().trim();
        return AiExecutionResult.builder()
                .aiAnswerText(finalMsg)
                .retrievedContext(finalMsg)
                .uiBlockType("NONE")
                .recommendedAccessory(null)
                .recommendedVehicle(null)
                .suggestedPrompts(nextPrompts)
                .build();
    }

    private AiExecutionResult handleCatalogSearch(String prompt) {
        log.info("[AccessoryExecutor] Tìm kiếm phụ kiện/dụng cụ cho prompt: {}", prompt);
        List<AccessoryDetail> accs = accessoryCompatibilityTool.searchCompatibleAccessories(prompt);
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
                    .retrievedContext("Không tìm thấy phụ kiện/dụng cụ khớp trực tiếp từ khóa: " + prompt
                            + ". Tuyệt đối KHÔNG gợi ý ô tô hoặc bịa sản phẩm không có trong danh mục.")
                    .uiBlockType("NONE")
                    .recommendedAccessory(null)
                    .recommendedVehicle(null)
                    .suggestedPrompts(List.of(
                            "Xem toàn bộ phụ kiện ô tô đang có sẵn",
                            "Tìm cảm biến áp suất lốp TPMS Solar",
                            "Tôi muốn đặt phụ kiện"))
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
        sb.append("Quý khách có thể nhấn **Thêm vào giỏ hàng** ở thẻ sản phẩm bên dưới hoặc nhắn **Đặt hàng ngay "
                + accs.get(0).getTenPhuKien() + "** để AI hỗ trợ chốt đơn.");

        AccessoryDetail top = accs.get(0);
        AiChatMessageDto.AiRecommendedAccessoryDto accessoryDto = buildAccessoryDto(top);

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
                        "Đặt hàng ngay " + top.getTenPhuKien(),
                        "Kiểm tra tồn kho " + top.getTenPhuKien()))
                .build();
    }

    private AiChatMessageDto.AiRecommendedAccessoryDto buildAccessoryDto(AccessoryDetail top) {
        String sku = (top.getId() != null && top.getId() == 1L)
                ? "AH-WBX-22K-GTE"
                : String.format("AH-ACC-%03d", top.getId() != null ? top.getId() : 0L);

        String description = (top.getQuyCachLapDat() != null && !top.getQuyCachLapDat().isBlank())
                ? top.getQuyCachLapDat()
                : "Dụng cụ & phụ kiện chính hãng được kiểm định chất lượng tại hệ thống AutoHub.";

        String brandLabel = (top.getThuongHieu() != null && !top.getThuongHieu().isBlank())
                ? top.getThuongHieu()
                : "AutoHub Official";

        return AiChatMessageDto.AiRecommendedAccessoryDto.builder()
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
    }

    private boolean isPaymentCheckRequest(String pLower, String rawPrompt, AiChatRequest request) {
        if (PHONE_PATTERN.matcher(rawPrompt).find()) {
            return false;
        }
        boolean hasOrderCode = ORDER_CODE_PATTERN.matcher(rawPrompt).find();
        boolean hasContextOrderCode = request != null && request.getContextAccessoryOrderCode() != null
                && !request.getContextAccessoryOrderCode().isBlank();
        boolean hasCheckPhrase = pLower.contains("kiểm tra thanh toán")
                || pLower.contains("check thanh toán")
                || pLower.contains("xác nhận thanh toán")
                || pLower.contains("thanh toán thành công chưa")
                || pLower.contains("đã chuyển khoản")
                || pLower.contains("vừa chuyển khoản")
                || pLower.contains("đã ck")
                || pLower.contains("vừa ck")
                || pLower.contains("kiểm tra trạng thái đơn")
                || pLower.contains("kiểm tra đơn");
        return (hasOrderCode && !pLower.contains("cọc"))
                || (hasCheckPhrase && (hasContextOrderCode || pLower.contains("đơn") || pLower.contains("phụ kiện") || hasOrderCode));
    }

    private boolean isAddToCartRequest(String pLower) {
        if (pLower.contains("vào giỏ") || pLower.contains("thêm giỏ")
                || pLower.contains("cho vào giỏ") || pLower.contains("add to cart")) {
            return true;
        }
        return pLower.contains("giỏ hàng") && (pLower.contains("thêm") || pLower.contains("bỏ") || pLower.contains("cho"));
    }

    private boolean isOrderCreationRequest(String prompt, String pLower, AiChatRequest request) {
        if (pLower.contains("tồn kho") || pLower.contains("xem toàn bộ") || pLower.contains("xem thêm")
                || pLower.contains("bao lâu") || pLower.contains("mấy ngày")) {
            return false;
        }
        if (pLower.contains("đặt hàng") || pLower.contains("đặt mua") || pLower.contains("đặt phụ kiện")
                || pLower.contains("mua ngay") || pLower.contains("chốt đơn") || pLower.contains("giao hàng")
                || pLower.contains("địa chỉ mặc định") || pLower.contains("ship")
                || pLower.contains("cod") || pLower.contains("sepay") || pLower.contains("vnpay")
                || pLower.startsWith("đặt ") || pLower.contains("muốn đặt")) {
            return true;
        }
        if (PHONE_PATTERN.matcher(prompt).find()) {
            return true;
        }
        if (request != null && Boolean.TRUE.equals(request.getAwaitingAccessoryOrder())
                && !pLower.contains("thôi") && !pLower.contains("hủy") && !pLower.contains("không đặt")) {
            return true;
        }
        return false;
    }

    private ParsedOrderInput parseOrderInput(String prompt, String pLower, AiChatRequest request) {
        int qty = extractQuantity(prompt);
        String paymentMethod = extractPaymentMethod(pLower);
        boolean useDefaultAddress = pLower.contains("địa chỉ mặc định") || pLower.contains("mặc định");

        Matcher phoneMatcher = PHONE_PATTERN.matcher(prompt);
        String phone = null;
        String recipientName = null;
        String deliveryAddress = null;
        PhuKien matchedAccessory = null;

        if (phoneMatcher.find()) {
            phone = phoneMatcher.group(1);
            String beforePhone = prompt.substring(0, phoneMatcher.start()).trim();
            String afterPhone = prompt.substring(phoneMatcher.end()).trim();

            String[] beforeParts = beforePhone.split("[,;\\n]+");
            List<String> cleanBefore = new ArrayList<>();
            for (String part : beforeParts) {
                String t = part.trim();
                if (!t.isBlank()) {
                    cleanBefore.add(t);
                }
            }

            if (cleanBefore.size() >= 2) {
                matchedAccessory = accessoryOrderTool.findMatchingAccessory(sanitizeAccessoryKeyword(cleanBefore.get(0)));
                String candidateName = cleanBefore.get(cleanBefore.size() - 1);
                if (!isPaymentOrFiller(candidateName)) {
                    recipientName = candidateName;
                }
            } else if (cleanBefore.size() == 1) {
                matchedAccessory = accessoryOrderTool.findMatchingAccessory(sanitizeAccessoryKeyword(cleanBefore.get(0)));
                if (matchedAccessory == null) {
                    recipientName = cleanBefore.get(0);
                }
            }

            if (matchedAccessory == null) {
                matchedAccessory = accessoryOrderTool.findMatchingAccessory(sanitizeAccessoryKeyword(prompt));
            }

            String cleanedAfter = cleanAddressRemainder(afterPhone);
            if (!cleanedAfter.isBlank() && !AccessoryCompatibilityTool.normalizeText(cleanedAfter).contains("mac dinh")) {
                deliveryAddress = cleanedAfter;
            }
        } else {
            String cleaned = sanitizeAccessoryKeyword(prompt);
            matchedAccessory = accessoryOrderTool.findMatchingAccessory(cleaned);
            if (matchedAccessory == null) {
                matchedAccessory = accessoryOrderTool.findMatchingAccessory(prompt);
            }
        }

        // Fallback về ngữ cảnh phụ kiện đang chọn ở lượt chat trước nếu khách không lặp lại tên sản phẩm
        if (matchedAccessory == null && request != null) {
            if (request.getContextAccessoryId() != null) {
                matchedAccessory = accessoryOrderTool.findAccessoryById(request.getContextAccessoryId());
            }
            if (matchedAccessory == null && request.getContextAccessoryName() != null
                    && !request.getContextAccessoryName().isBlank()) {
                matchedAccessory = accessoryOrderTool.findMatchingAccessory(request.getContextAccessoryName());
            }
        }

        return new ParsedOrderInput(matchedAccessory, qty, recipientName, phone, deliveryAddress, paymentMethod, useDefaultAddress);
    }

    private String cleanAddressRemainder(String rawAfterPhone) {
        if (rawAfterPhone == null || rawAfterPhone.isBlank()) {
            return "";
        }
        String trimmed = rawAfterPhone.replaceAll("^[,;\\-\\s]+", "").trim();
        trimmed = trimmed.replaceAll("(?i)\\(\\s*(?:cod|sepay|vnpay)\\s*\\)", " ").trim();
        trimmed = trimmed.replaceAll(
                "(?i)[,;\\-\\s]*(?:\\b(?:thanh toán|tt|hình thức|phương thức|bằng|qua|với|theo)\\b\\s*)*\\b(?:cod|sepay|vnpay|chuyển khoản|chuyen khoan|vietqr|qr|tiền mặt|tien mat)\\b(?:\\s*\\b(?:khi nhận|trực tiếp|tự động|ngân hàng)\\b)*[,;\\-\\s.]*$",
                "");
        trimmed = trimmed.replaceAll(
                "(?i)^(?:tôi ở|mình ở|em ở|anh ở|chị ở|nhà ở|ở tại|giao tới|giao đến|giao về|giao hàng tới|giao hàng tại|nhận tại|địa chỉ(?: giao hàng)?\\s*:?)\\s+",
                "");
        trimmed = trimmed.replaceAll("^[,;\\-\\s]+|[,;\\-\\s]+$", "").trim();
        return trimmed;
    }

    private boolean isPaymentOrFiller(String text) {
        String norm = AccessoryCompatibilityTool.normalizeText(text);
        return norm.isBlank() || norm.equals("cod") || norm.equals("sepay") || norm.equals("vnpay");
    }

    private String sanitizeAccessoryKeyword(String prompt) {
        if (prompt == null) {
            return "";
        }
        return prompt
                .replaceAll("(?i)\\b(?:thêm|them|đặt hàng ngay|đặt ngay|đặt mua|đặt hàng|đặt|mua ngay|giao về địa chỉ mặc định|về địa chỉ mặc định|địa chỉ mặc định|vào giỏ hàng|vào giỏ|giỏ hàng|thanh toán|chuyển khoản|sepay|vnpay|cod|ship)\\b", " ")
                .replaceAll("(?i)(?:số lượng|sl|x|\\*)\\s*\\d{1,2}\\b", " ")
                .replaceAll("\\b0[0-9]{9}\\b", " ")
                .replaceAll("[()]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private int extractQuantity(String text) {
        if (text == null || text.isBlank()) {
            return 1;
        }
        Matcher m1 = QTY_EXPLICIT_PATTERN.matcher(text);
        if (m1.find()) {
            return parseBoundedQty(m1.group(1));
        }
        Matcher m2 = QTY_UNIT_PATTERN.matcher(text);
        if (m2.find()) {
            return parseBoundedQty(m2.group(1));
        }
        return 1;
    }

    private int parseBoundedQty(String raw) {
        try {
            int val = Integer.parseInt(raw);
            return (val >= 1 && val <= 20) ? val : 1;
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    private String extractPaymentMethod(String pLower) {
        if (pLower.contains("sepay") || pLower.contains("chuyển khoản") || pLower.contains("chuyen khoan")
                || pLower.contains("vietqr") || pLower.contains(" qr")) {
            return "SEPAY";
        }
        if (pLower.contains("vnpay")) {
            return "VNPAY";
        }
        if (pLower.contains("cod") || pLower.contains("tiền mặt") || pLower.contains("khi nhận")) {
            return "COD";
        }
        return null;
    }

    private record ParsedOrderInput(
            PhuKien matchedAccessory,
            int quantity,
            String recipientName,
            String phone,
            String deliveryAddress,
            String paymentMethod,
            boolean useDefaultAddress) {
    }
}

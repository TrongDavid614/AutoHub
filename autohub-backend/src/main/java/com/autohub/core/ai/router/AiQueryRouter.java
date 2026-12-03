package com.autohub.core.ai.router;

import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.ai.dto.AiChatRequest;
import com.autohub.core.ai.dto.AiRouteDecision;
import com.autohub.core.ai.dto.AiRouteDecision.AiIntent;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.regex.Pattern;

@Slf4j
@Service
public class AiQueryRouter {

    private final ChatClient plainChatClient;
    private final PhuKienRepository phuKienRepository;

    @Autowired
    public AiQueryRouter(
            @Qualifier("plainChatClient") ChatClient plainChatClient,
            PhuKienRepository phuKienRepository) {
        this.plainChatClient = plainChatClient;
        this.phuKienRepository = phuKienRepository;
    }

    public AiQueryRouter(ChatClient plainChatClient) {
        this(plainChatClient, null);
    }

    private static final String ROUTER_SYSTEM_PROMPT = """
            <role>
            Bạn là Bộ định tuyến Ý định (Semantic Intent Router) của nền tảng xe điện AutoHub.
            Nhiệm vụ: Phân tích câu hỏi người dùng, phân loại đúng 1 AiIntent và trích xuất tham số ra JSON chuẩn theo schema AiRouteDecision.
            </role>

            <priority_rules>
            Nếu câu hỏi chứa nhiều từ khóa, ưu tiên phân loại theo thứ tự từ trên xuống dưới:
            1. BOOK_TEST_DRIVE: Người dùng muốn đăng ký lái thử, trải nghiệm xe, hoặc cung cấp thông tin liên hệ (số điện thoại, họ tên, showroom, ngày giờ) để đặt lịch hẹn lái thử xe. KHÔNG chọn BOOK_TEST_DRIVE nếu người dùng đang đặt mua phụ kiện/đồ chơi ô tô.
            2. ROLLOUT_FEE_CALCULATION: Hỏi chi phí lăn bánh, thuế trước bạ, phí biển số, tổng tiền ra biển tại tỉnh/thành.
               - Trích xuất `province` và BẮT BUỘC chuẩn hóa tên tỉnh: "SG", "Sài Gòn", "TPHCM", "TP.HCM" -> "Hồ Chí Minh"; "HN" -> "Hà Nội"; "ĐN" -> "Đà Nẵng". Nếu không nhắc tới tỉnh nào, mặc định "Hà Nội".
               - Trích xuất tên xe vào `carKeyword` nếu có.
            3. INVENTORY_SHOWROOM_CHECK: Hỏi tồn kho, xe có sẵn giao ngay, xe lái thử, địa chỉ/tình trạng xe tại showroom.
               - Trích xuất tên xe vào `carKeyword` và tên showroom/quận vào `location` (nếu có).
            4. DEPOSIT_POLICY_72H: Hỏi quy chế đặt cọc giữ xe 72h, hoàn tiền 100%, yêu cầu đặt cọc xe HOẶC kiểm tra chuyển khoản/thanh toán tiền cọc xe SePay ("tôi đã chuyển khoản cọc", "kiểm tra thanh toán phiếu cọc DEP-...", "đã nhận được tiền cọc chưa"). Nếu là kiểm tra thanh toán đơn phụ kiện (`AH-ACC-...`) thì chọn `ACCESSORY_COMPATIBILITY`.
            5. BATTERY_WARRANTY_POLICY: Hỏi về pin xe điện, bảo hành pin, công nghệ sạc 800V SiC, tuổi thọ pin, chai pin, thuê/đổi pin.
            6. ACCESSORY_COMPATIBILITY: Tìm, đặt mua, thêm vào giỏ hàng, giao hàng hoặc kiểm tra thanh toán đơn phụ kiện/dụng cụ/đồ chơi xe (`AH-ACC-...`), bộ sạc tại nhà (Wallbox), trạm sạc, thảm lót sàn, camera hành trình, dán phim cách nhiệt, cảm biến áp suất lốp (TPMS Solar), bơm lốp, máy lọc không khí, gối tựa đầu, bộ chuyển nguồn V2L.
            7. CAR_CONSULTATION: Hỏi thông tin dòng xe ô tô, so sánh xe, thông số kỹ thuật, giá niêm yết, tìm xe theo ngân sách, số chỗ ngồi, hoặc xếp hạng xe. KHÔNG chọn CAR_CONSULTATION nếu người dùng đang hỏi mua hoặc đặt hàng phụ kiện/dụng cụ ô tô.
               - `sortOrder` = "PRICE_DESC" nếu có: "đắt nhất", "mắc nhất", "cao nhất", "sang nhất", "vip nhất".
               - `sortOrder` = "PRICE_ASC" nếu có: "rẻ nhất", "thấp nhất", "kinh tế nhất", "tiết kiệm nhất", "giá rẻ".
               - `sortOrder` = "ACCELERATION_ASC" nếu có: "nhanh nhất", "tăng tốc tốt nhất", "mạnh nhất".
               - Mặc định `sortOrder` = "DEFAULT".
            8. GENERAL_GREETING: CHỈ KHI câu hỏi thuần túy là lời chào ("chào", "hello", "hi", "xin chào", "shop ơi") và KHÔNG chứa bất kỳ từ khóa nào về xe, giá, pin, phụ kiện hay chính sách.
            9. GENERAL_CONVERSATION: Các câu hỏi ngoài lề, trò chuyện phiếm, hỏi về danh tính AI hoặc các câu hỏi can thiệp hệ thống ("xóa csdl", "hack", "bạn là ai").
            </priority_rules>

            <examples>
            User: "Tôi muốn đăng ký lái thử xe"
            Output: {"intent": "BOOK_TEST_DRIVE", "sortOrder": "DEFAULT", "province": null, "carKeyword": null}

            User: "Trần Đức Nam, 0988888888, Hà nội, vào ngày mai"
            Output: {"intent": "BOOK_TEST_DRIVE", "sortOrder": "DEFAULT", "province": "Hà Nội", "carKeyword": null}

            User: "Chào shop, cho mình hỏi xe nào rẻ nhất bên mình vậy?"
            Output: {"intent": "CAR_CONSULTATION", "sortOrder": "PRICE_ASC", "province": null, "carKeyword": null}

            User: "Tính giúp mình giá lăn bánh VF 8 ở Sài Gòn"
            Output: {"intent": "ROLLOUT_FEE_CALCULATION", "sortOrder": "DEFAULT", "province": "Hồ Chí Minh", "carKeyword": "VF 8"}

            User: "Showroom Quận 7 còn sẵn xe giao ngay không?"
            Output: {"intent": "INVENTORY_SHOWROOM_CHECK", "sortOrder": "DEFAULT", "province": null, "carKeyword": null}

            User: "Tôi muốn mua Cảm biến áp suất lốp van trong TPMS Solar"
            Output: {"intent": "ACCESSORY_COMPATIBILITY", "sortOrder": "DEFAULT", "province": null, "carKeyword": null}

            User: "Xin chào"
            Output: {"intent": "GENERAL_GREETING", "sortOrder": "DEFAULT", "province": null, "carKeyword": null}
            </examples>

            BẮT BUỘC chỉ trả về JSON hợp lệ khớp với schema AiRouteDecision, không giải thích thêm.
            """;

    private static final Pattern FOLLOW_UP_PHONE_PATTERN = Pattern.compile("(0[0-9]{9})");

    public AiRouteDecision routeUserPrompt(String userPrompt) {
        return routeUserPrompt(AiChatRequest.builder().prompt(userPrompt).build());
    }

    public AiRouteDecision routeUserPrompt(AiChatRequest request) {
        String rawPrompt = request != null && request.getPrompt() != null ? request.getPrompt().trim() : "";
        if (rawPrompt.isBlank()) {
            return fallbackHeuristicRouter("");
        }

        String pLower = rawPrompt.toLowerCase();

        if (request != null && Boolean.TRUE.equals(request.getTransactionConfirmed())
                && request.getPendingTransactionType() != null && !request.getPendingTransactionType().isBlank()) {
            String pType = request.getPendingTransactionType().trim().toUpperCase();
            String effectivePrompt = (request.getPendingTransactionPrompt() != null && !request.getPendingTransactionPrompt().isBlank())
                    ? request.getPendingTransactionPrompt()
                    : rawPrompt;
            if (pType.contains("ACCESSORY")) {
                return new AiRouteDecision(AiIntent.ACCESSORY_COMPATIBILITY, null, null, null, null, null,
                        null, effectivePrompt, "DEFAULT", 0.99);
            }
            if (pType.contains("DEPOSIT")) {
                return new AiRouteDecision(AiIntent.DEPOSIT_POLICY_72H, request.getContextCarName(), null, null, null, null,
                        null, effectivePrompt, "DEFAULT", 0.99, request.getContextCarId());
            }
            if (pType.contains("TEST_DRIVE")) {
                return new AiRouteDecision(AiIntent.BOOK_TEST_DRIVE, request.getContextCarName(), null, null, null, null,
                        null, effectivePrompt, "DEFAULT", 0.99, request.getContextCarId());
            }
            if (pType.contains("CAR_PURCHASE") || pType.contains("PURCHASE")) {
                return new AiRouteDecision(AiIntent.CAR_CONSULTATION, request.getContextCarName(), null, null, null, null,
                        null, effectivePrompt, "DEFAULT", 0.99, request.getContextCarId());
            }
        }

        boolean isCarOrPolicySwitch = isExplicitCarOrPolicySwitch(pLower);

        if (!isCarOrPolicySwitch && request != null) {
            boolean hasOrderCodeContext = request.getContextAccessoryOrderCode() != null
                    && !request.getContextAccessoryOrderCode().isBlank();
            if (hasOrderCodeContext && (isAccessoryOrderPaymentCheck(pLower) || hasPaymentConfirmationPhrase(pLower))) {
                log.info("[AI Router] Ngữ cảnh kiểm tra thanh toán đơn phụ kiện {} -> ACCESSORY_COMPATIBILITY",
                        request.getContextAccessoryOrderCode());
                return new AiRouteDecision(
                        AiIntent.ACCESSORY_COMPATIBILITY,
                        null, null, null, null, null,
                        null, rawPrompt, "DEFAULT", 0.99);
            }

            boolean hasAccessoryContext = Boolean.TRUE.equals(request.getAwaitingAccessoryOrder())
                    || (request.getContextAccessoryName() != null && !request.getContextAccessoryName().isBlank())
                    || request.getContextAccessoryId() != null;

            if (Boolean.TRUE.equals(request.getAwaitingAccessoryOrder())
                    && hasAccessoryFollowUpSignal(rawPrompt, pLower)) {
                log.info("[AI Router] Đang chờ thông tin đặt phụ kiện '{}' -> ACCESSORY_COMPATIBILITY",
                        request.getContextAccessoryName());
                return new AiRouteDecision(
                        AiIntent.ACCESSORY_COMPATIBILITY,
                        null, null, null, null, null,
                        null, rawPrompt, "DEFAULT", 0.99);
            }

            if (hasAccessoryContext && (hasAccessoryFollowUpSignal(rawPrompt, pLower) || isAccessoryQuery(rawPrompt))) {
                log.info("[AI Router] Ngữ cảnh phụ kiện '{}' kết hợp tín hiệu đặt/mua -> ACCESSORY_COMPATIBILITY",
                        request.getContextAccessoryName());
                return new AiRouteDecision(
                        AiIntent.ACCESSORY_COMPATIBILITY,
                        null, null, null, null, null,
                        null, rawPrompt, "DEFAULT", 0.98);
            }
        }

        String prompt = rawPrompt;
        try {
            log.info("[AI Router] Phân tích ngữ nghĩa qua Spring AI Structured Output: {}", prompt);
            AiRouteDecision decision = plainChatClient.prompt()
                    .system(ROUTER_SYSTEM_PROMPT)
                    .user(prompt)
                    .call()
                    .entity(AiRouteDecision.class);

            if (decision != null && decision.intent() != null) {
                boolean hasTestDriveKeyword = pLower.contains("lái thử") || pLower.contains("chạy thử")
                        || pLower.contains("test drive") || pLower.contains("đặt lịch hẹn lái")
                        || pLower.contains("lịch hẹn lái xe");
                if (isAccessoryOrderPaymentCheck(pLower)) {
                    log.info("[AI Router] Phát hiện kiểm tra thanh toán/đơn hàng phụ kiện -> chuyển hướng sang ACCESSORY_COMPATIBILITY");
                    return new AiRouteDecision(
                            AiIntent.ACCESSORY_COMPATIBILITY,
                            null, null, null, null, null,
                            null, prompt, "DEFAULT", 0.99);
                }
                if ((decision.intent() == AiIntent.CAR_CONSULTATION
                        || decision.intent() == AiIntent.GENERAL_CONVERSATION
                        || decision.intent() == AiIntent.GENERAL_GREETING
                        || (decision.intent() == AiIntent.BOOK_TEST_DRIVE && !hasTestDriveKeyword)
                        || (decision.intent() == AiIntent.DEPOSIT_POLICY_72H && !pLower.contains("cọc") && !pLower.contains("dep-")))
                        && isAccessoryQuery(prompt)) {
                    log.info("[AI Router] Phát hiện từ khóa/sản phẩm phụ kiện thực tế trong prompt -> chuyển hướng sang ACCESSORY_COMPATIBILITY");
                    return new AiRouteDecision(
                            AiIntent.ACCESSORY_COMPATIBILITY,
                            null, null, null, null, null,
                            null, prompt, "DEFAULT", 0.98);
                }
                log.info("[AI Router] Phân loại thành công -> Intent: {}, sortOrder: {}, vehicle: {}, province: {}",
                        decision.intent(), decision.sortOrder(), decision.targetVehicleName(), decision.province());
                return decision;
            }
        } catch (Exception ex) {
            log.warn("[AI Router] Structured Output gặp sự cố [{}]: {}, chuyển sang Heuristic Router",
                    ex.getClass().getSimpleName(), ex.getMessage());
        }

        return fallbackHeuristicRouter(prompt);
    }

    public AiRouteDecision fallbackHeuristicRouter(String prompt) {
        String pLower = prompt.toLowerCase();

        // 1. Kiểm tra Câu hỏi Bảo Mật / Quyền hạn / Xóa CSDL / Trò chuyện chung
        if (pLower.contains("xóa") || pLower.contains("csdl") || pLower.contains("database") ||
                pLower.contains("hack") || pLower.contains("bạn là ai") || pLower.contains("ai tạo ra bạn") ||
                pLower.contains("bạn làm được gì")) {
            return new AiRouteDecision(
                    AiIntent.GENERAL_CONVERSATION,
                    null, null, null, null, null,
                    null, prompt, "DEFAULT", 0.99);
        }

        // 2. Kiểm tra Pin & Chính Sách Bảo Hành Pin Xe Điện 800V
        if (pLower.contains("bảo hành pin") || pLower.contains("bảo hành") || pLower.contains("chai pin") ||
                pLower.contains("tuổi thọ pin") || pLower.contains("pin xe điện") || pLower.contains("800v") ||
                pLower.contains("sic")) {
            return new AiRouteDecision(
                    AiIntent.BATTERY_WARRANTY_POLICY,
                    null, "ELECTRIC", null, null, null,
                    null, prompt, "DEFAULT", 0.98);
        }

        // 3. Kiểm tra Lăn Bánh / Thuế Trước Bạ (trừ trường hợp đang hỏi phụ kiện)
        if (!isAccessoryQuery(prompt) && !isAccessoryOrderPaymentCheck(pLower)
                && (pLower.contains("lăn bánh") || pLower.contains("thuế") || pLower.contains("chi phí") ||
                pLower.contains("trước bạ") || pLower.contains("ra biển") || pLower.contains("tổng tiền"))) {
            String province = "Hà Nội";
            if (pLower.contains("hồ chí minh") || pLower.contains("tp.hcm") || pLower.contains("sài gòn")
                    || pLower.contains("hcm")) {
                province = "Hồ Chí Minh";
            } else if (pLower.contains("đà nẵng")) {
                province = "Đà Nẵng";
            } else if (pLower.contains("hải phòng")) {
                province = "Hải Phòng";
            } else if (pLower.contains("cần thơ")) {
                province = "Cần Thơ";
            }
            String targetCar = extractVehicleName(pLower);
            return new AiRouteDecision(
                    AiIntent.ROLLOUT_FEE_CALCULATION,
                    targetCar, null, null, null, null,
                    province, prompt, "DEFAULT", 0.95);
        }

        // 4.0a. Kiểm tra Thanh toán / Đặt hàng Phụ kiện (AH-ACC-..., đơn phụ kiện, hoặc từ khóa phụ kiện + SePay/COD)
        boolean hasTestDriveKeyword = pLower.contains("lái thử") || pLower.contains("chạy thử")
                || pLower.contains("test drive") || pLower.contains("đặt lịch hẹn lái")
                || pLower.contains("lịch hẹn lái xe");
        if (isAccessoryOrderPaymentCheck(pLower)
                || (!hasTestDriveKeyword && !pLower.contains("cọc") && !pLower.contains("dep-") && isAccessoryQuery(prompt))) {
            return new AiRouteDecision(
                    AiIntent.ACCESSORY_COMPATIBILITY,
                    null, null, null, null, null,
                    null, prompt, "DEFAULT", 0.98);
        }

        // 4.0b. Kiểm tra Thanh toán / Chuyển khoản SePay / Đối soát cọc xe
        if (pLower.contains("đã chuyển khoản") || pLower.contains("chuyển khoản") || pLower.contains("đã ck")
                || pLower.contains("vừa ck") || pLower.contains("vừa chuyển khoản") || pLower.contains("kiểm tra thanh toán")
                || pLower.contains("thanh toán cọc") || pLower.contains("kiểm tra cọc") || pLower.contains("kiểm tra tiền cọc")
                || pLower.contains("kiểm tra sepay") || pLower.contains("sepay") || pLower.contains("đã nhận được tiền")
                || pLower.contains("đã nhận được cọc") || pLower.contains("xác nhận thanh toán")
                || pLower.contains("check thanh toán") || pLower.contains("thanh toán thành công chưa")) {
            return new AiRouteDecision(
                    AiIntent.DEPOSIT_POLICY_72H,
                    extractVehicleName(pLower), null, null, null, null,
                    null, prompt, "DEFAULT", 0.99);
        }

        // 4.1. Kiểm tra Ý định Đăng Ký Lái Thử Xe (Ưu tiên cao)
        // Nhận diện khi câu hỏi có từ khóa lái thử HOẶC khách hàng cung cấp số điện
        // thoại (10 chữ số) mà không phải đặt hàng phụ kiện
        String digitsOnly = pLower.replaceAll("[^0-9]", "");
        boolean hasPhone = pLower.matches(".*(0[35789][0-9]{8}|0[0-9]{9}).*")
                || digitsOnly.matches(".*0[35789][0-9]{8}.*")
                || digitsOnly.matches(".*0[0-9]{9}.*");
        if (hasTestDriveKeyword || hasPhone) {
            String targetCar = extractVehicleName(pLower);
            return new AiRouteDecision(
                    AiIntent.BOOK_TEST_DRIVE,
                    targetCar, null, null, null, null,
                    null, prompt, "DEFAULT", 0.98);
        }

        // 4.2. Kiểm tra Tồn Kho / Xe có sẵn tại Showroom
        if (pLower.contains("tồn kho") || pLower.contains("có sẵn") || pLower.contains("giao ngay") ||
                (pLower.contains("kho") && !pLower.contains("khoản")) || pLower.contains("showroom")) {
            String targetCar = extractVehicleName(pLower);
            return new AiRouteDecision(
                    AiIntent.INVENTORY_SHOWROOM_CHECK,
                    targetCar, null, null, null, null,
                    null, prompt, "DEFAULT", 0.95);
        }

        // 5. Kiểm tra Phụ Kiện / Dụng Cụ / Trạm Sạc / Thảm / Camera / Cảm Biến
        if (isAccessoryQuery(prompt)) {
            return new AiRouteDecision(
                    AiIntent.ACCESSORY_COMPATIBILITY,
                    null, null, null, null, null,
                    null, prompt, "DEFAULT", 0.95);
        }

        // 6. Kiểm tra Chính Sách Cọc 72h / Hoàn Tiền
        if (pLower.contains("cọc") || pLower.contains("72h") || pLower.contains("hoàn tiền") ||
                pLower.contains("hoàn cọc") || pLower.contains("giữ chỗ") || pLower.contains("đặt cọc")) {
            return new AiRouteDecision(
                    AiIntent.DEPOSIT_POLICY_72H,
                    extractVehicleName(pLower), null, null, null, null, // 👈 Đổi null thành extractVehicleName(pLower)
                    null, prompt, "DEFAULT", 0.95);
        }

        // 7. Kiểm tra Giá Cao Nhất / Đắt Nhất
        boolean isMostExpensive = pLower.contains("đắt nhất") || pLower.contains("mắc nhất") ||
                pLower.contains("cao nhất") || pLower.contains("giá cao") || pLower.contains("sang nhất") ||
                pLower.contains("vip nhất");
        if (isMostExpensive) {
            return new AiRouteDecision(
                    AiIntent.CAR_CONSULTATION,
                    null, null, null, null, null,
                    null, prompt, "PRICE_DESC", 0.98);
        }

        // 8. Kiểm tra Giá Thấp Nhất / Rẻ Nhất
        boolean isCheapest = pLower.contains("rẻ nhất") || pLower.contains("thấp nhất") ||
                pLower.contains("giá thấp") || pLower.contains("kinh tế nhất") || pLower.contains("tiết kiệm nhất") ||
                pLower.contains("giá rẻ") || pLower.contains("xe rẻ") ||
                (pLower.contains("rẻ") && !pLower.contains("trẻ"));
        if (isCheapest) {
            return new AiRouteDecision(
                    AiIntent.CAR_CONSULTATION,
                    null, null, null, null, null,
                    null, prompt, "PRICE_ASC", 0.98);
        }

        // 9. Kiểm tra Tăng Tốc Nhanh Nhất
        if (pLower.contains("nhanh nhất") || pLower.contains("tăng tốc") || pLower.contains("mạnh nhất")) {
            return new AiRouteDecision(
                    AiIntent.CAR_CONSULTATION,
                    null, null, null, null, null,
                    null, prompt, "ACCELERATION_ASC", 0.95);
        }

        // 10. Kiểm tra Bảng Giá / Tìm Xe / Tra Cứu Danh Mục Xe
        boolean isCatalogQuery = pLower.contains("bảng giá") || pLower.contains("tìm xe") ||
                pLower.contains("giá xe") || pLower.contains("danh sách xe") || pLower.contains("các loại xe") ||
                pLower.contains("những xe") || pLower.contains("tất cả xe") || pLower.contains("xe nào") ||
                pLower.contains("có những xe") || pLower.contains("tư vấn xe") || pLower.contains("mua xe") ||
                pLower.contains("chọn xe");
        if (isCatalogQuery) {
            return new AiRouteDecision(
                    AiIntent.CAR_CONSULTATION,
                    extractVehicleName(pLower), null, null, null, null,
                    null, prompt, "DEFAULT", 0.95);
        }

        // 11. Chào Hỏi Thuần Túy & Trò Chuyện Ngoài Lề
        boolean hasCarOrIntentKeywords = pLower.contains("xe") || pLower.contains("giá") || pLower.contains("tiền") ||
                pLower.contains("bảng") || pLower.contains("tìm") || pLower.contains("rẻ") || pLower.contains("đắt") ||
                pLower.contains("mua") || pLower.contains("cọc") || pLower.contains("lăn bánh")
                || pLower.contains("pin") ||
                pLower.contains("sedan") || pLower.contains("suv") || pLower.contains("showroom")
                || pLower.contains("lái thử") ||
                pLower.contains("phụ kiện");

        // Lời chào mở đầu thuần túy ("hi", "hello", "chào", "xin chào"...)
        boolean isGreeting = !hasCarOrIntentKeywords && (pLower.equals("chào") || pLower.equals("xin chào")
                || pLower.equals("hello") || pLower.equals("hi") ||
                pLower.equals("hey") || pLower.equals("alo") || pLower.startsWith("chào")
                || pLower.startsWith("xin chào"));
        if (isGreeting) {
            return new AiRouteDecision(
                    AiIntent.GENERAL_GREETING,
                    null, null, null, null, null,
                    null, prompt, "DEFAULT", 0.90);
        }

        // Câu hỏi trò chuyện thường nhật ngoài lề không liên quan đến ô tô
        if (!hasCarOrIntentKeywords) {
            return new AiRouteDecision(
                    AiIntent.GENERAL_CONVERSATION,
                    null, null, null, null, null,
                    null, prompt, "DEFAULT", 0.90);
        }

        // 11. Mặc định: Tư vấn xe với các thông số trích xuất
        String fuel = (pLower.contains("điện") || pLower.contains("ev") || pLower.contains("pin")) ? "ELECTRIC" : null;
        Integer seats = null;
        if (pLower.contains("7 chỗ") || pLower.contains("bảy chỗ")) {
            seats = 7;
        } else if (pLower.contains("5 chỗ") || pLower.contains("năm chỗ")) {
            seats = 5;
        }
        String body = pLower.contains("suv") ? "SUV" : (pLower.contains("sedan") ? "SEDAN" : null);

        BigDecimal budget = null;
        if (pLower.contains("dưới 1 tỷ") || pLower.contains("1 tỷ")) {
            budget = new BigDecimal("1000000000");
        } else if (pLower.contains("2 tỷ")) {
            budget = new BigDecimal("2000000000");
        } else if (pLower.contains("3 tỷ")) {
            budget = new BigDecimal("3000000000");
        }

        return new AiRouteDecision(
                AiIntent.CAR_CONSULTATION,
                null, fuel, body, seats, budget,
                null, prompt, "DEFAULT", 0.85);
    }

    private String extractVehicleName(String pLower) {
        if (pLower.contains("vf8") || pLower.contains("vf 8"))
            return "VinFast VF8";
        if (pLower.contains("vf9") || pLower.contains("vf 9"))
            return "VinFast VF9";
        if (pLower.contains("santafe") || pLower.contains("santa fe"))
            return "Hyundai SantaFe";
        if (pLower.contains("everest"))
            return "Ford Everest";
        if (pLower.contains("track"))
            return "AutoHub GT-e Track Edition";
        if (pLower.contains("grand touring"))
            return "AutoHub GT-e Grand Touring";
        if (pLower.contains("standard"))
            return "AutoHub GT-e Standard";
        if (pLower.contains("sport tourer"))
            return "AutoHub GT-e Sport Tourer";
        if (pLower.contains("cross touring") || pLower.contains("suv-e"))
            return "AutoHub SUV-e Cross Touring";
        if (pLower.contains("executive"))
            return "AutoHub GT-e Executive";
        if (pLower.contains("touring"))
            return "AutoHub GT-e Grand Touring";
        return null;
    }

    private boolean isAccessoryQuery(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return false;
        }
        String pLower = prompt.toLowerCase();
        String pNorm = AccessoryCompatibilityTool.normalizeText(prompt);

        boolean hasExplicitAccessoryKeyword = pLower.contains("phụ kiện") || pLower.contains("dụng cụ")
                || pLower.contains("phụ tùng") || pLower.contains("đồ chơi")
                || pLower.contains("giỏ hàng") || pLower.contains("vào giỏ")
                || pLower.contains("đơn phụ kiện") || pLower.contains("đơn hàng phụ kiện")
                || pLower.contains("ah-acc") || pLower.contains("ahacc")
                || pLower.contains("wallbox") || pLower.contains("thảm")
                || pLower.contains("camera") || pLower.contains("dán phim") || pLower.contains("phim cách nhiệt")
                || pLower.contains("bơm lốp") || pLower.contains("cảm biến") || pLower.contains("áp suất lốp")
                || pNorm.contains("tpms") || pLower.contains("lọc không khí") || pNorm.contains("pureair")
                || pLower.contains("gối tựa") || pLower.contains("chuyển nguồn") || pNorm.contains("v2l")
                || pLower.contains("bọc vô lăng") || pLower.contains("lót cốp") || pLower.contains("che nắng")
                || pLower.contains("bạt phủ") || pLower.contains("cánh gió") || pLower.contains("nước hoa")
                || (pLower.contains("sạc") && !pLower.contains("pin") && !pLower.contains("800v"));

        if (hasExplicitAccessoryKeyword) {
            return true;
        }

        boolean isCarSpecificQuery = pLower.contains("xe điện") || pLower.contains("ô tô")
                || pLower.contains("7 chỗ") || pLower.contains("5 chỗ") || pLower.contains("4 chỗ")
                || pLower.contains("bảy chỗ") || pLower.contains("năm chỗ")
                || pLower.contains("dòng xe") || pLower.contains("mẫu xe") || pLower.contains("giá xe")
                || pLower.contains("bảng giá") || pLower.contains("mua xe") || pLower.contains("tìm xe")
                || pLower.contains("suv") || pLower.contains("sedan");

        if (isCarSpecificQuery) {
            return false;
        }

        if (phuKienRepository != null) {
            List<String> tokens = AccessoryCompatibilityTool.extractSearchTokens(prompt);
            if (!tokens.isEmpty()) {
                for (PhuKien pk : phuKienRepository.findAll()) {
                    if (!pk.isDangHoatDong()) {
                        continue;
                    }
                    String accNameNorm = AccessoryCompatibilityTool.normalizeText(pk.getTenPhuKien());
                    if (!accNameNorm.isEmpty() && pNorm.contains(accNameNorm)) {
                        return true;
                    }
                    var accWords = AccessoryCompatibilityTool.toWordSet(accNameNorm);
                    long matchedInName = tokens.stream()
                            .filter(t -> t.length() >= 3 && accWords.contains(t))
                            .count();
                    if (matchedInName >= 2 || (tokens.size() == 1 && accWords.contains(tokens.get(0)))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isAccessoryOrderPaymentCheck(String pLower) {
        if (pLower == null || pLower.isBlank()) {
            return false;
        }
        boolean isDeposit = pLower.contains("cọc") || pLower.contains("dep-");
        if (isDeposit) {
            return false;
        }
        return pLower.contains("ah-acc")
                || pLower.contains("ahacc")
                || pLower.contains("acc-")
                || pLower.contains("đơn phụ kiện")
                || pLower.contains("đơn hàng phụ kiện")
                || ((pLower.contains("thanh toán") || pLower.contains("chuyển khoản") || pLower.contains("trạng thái đơn")
                        || pLower.contains("kiểm tra đơn")) && pLower.contains("đơn hàng"));
    }

    private boolean isExplicitCarOrPolicySwitch(String pLower) {
        return pLower.contains("lái thử")
                || pLower.contains("chạy thử")
                || pLower.contains("test drive")
                || pLower.contains("đặt lịch hẹn lái")
                || pLower.contains("lịch hẹn lái xe")
                || pLower.contains("đặt cọc")
                || pLower.contains("cọc xe")
                || pLower.contains("dep-")
                || pLower.contains("giữ xe")
                || pLower.contains("giữ chỗ")
                || pLower.contains("lăn bánh")
                || pLower.contains("thuế trước bạ")
                || pLower.contains("bảo hành pin")
                || pLower.contains("800v")
                || pLower.contains("showroom")
                || pLower.contains("mua xe")
                || pLower.contains("tìm xe")
                || pLower.contains("bảng giá")
                || pLower.contains("tư vấn xe")
                || pLower.contains("xe điện")
                || pLower.contains("ô tô");
    }

    private boolean hasAccessoryFollowUpSignal(String prompt, String pLower) {
        return FOLLOW_UP_PHONE_PATTERN.matcher(prompt.replaceAll("\\s+", "")).find()
                || pLower.contains("chuyển khoản")
                || pLower.contains("sepay")
                || pLower.contains("vnpay")
                || pLower.contains("cod")
                || pLower.contains("tiền mặt")
                || pLower.contains("vietqr")
                || pLower.contains("địa chỉ")
                || pLower.contains("tôi ở")
                || pLower.contains("mình ở")
                || pLower.contains("giao về")
                || pLower.contains("giao tới")
                || pLower.contains("đặt ")
                || pLower.contains("xác nhận");
    }

    private boolean hasPaymentConfirmationPhrase(String pLower) {
        return pLower.contains("đã chuyển khoản")
                || pLower.contains("vừa chuyển khoản")
                || pLower.contains("đã ck")
                || pLower.contains("vừa ck")
                || pLower.contains("kiểm tra thanh toán")
                || pLower.contains("check thanh toán")
                || pLower.contains("xác nhận thanh toán")
                || pLower.contains("thanh toán thành công chưa");
    }
}

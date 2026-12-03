package com.autohub.core.ai.tools;

import com.autohub.common.security.CurrentUserResolver;
import com.autohub.common.util.PaymentSandboxHelper;
import com.autohub.core.accessory.entity.ChiTietDonHang;
import com.autohub.core.accessory.entity.ChiTietGioHang;
import com.autohub.core.accessory.entity.ChiTietGioHangId;
import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.entity.GioHang;
import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.entity.PhuongThucVanChuyen;
import com.autohub.core.accessory.repository.ChiTietDonHangRepository;
import com.autohub.core.accessory.repository.ChiTietGioHangRepository;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.GioHangRepository;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.accessory.repository.PhuongThucVanChuyenRepository;
import com.autohub.core.enums.PhuongThucThanhToan;
import com.autohub.core.enums.TrangThaiDonHang;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.entity.SoDiaChi;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.core.user.repository.SoDiaChiRepository;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Component
@RequiredArgsConstructor
public class AccessoryOrderTool {

    private final PhuKienRepository phuKienRepository;
    private final GioHangRepository gioHangRepository;
    private final ChiTietGioHangRepository chiTietGioHangRepository;
    private final DonHangPhuKienRepository donHangPhuKienRepository;
    private final ChiTietDonHangRepository chiTietDonHangRepository;
    private final NguoiDungRepository nguoiDungRepository;
    private final CurrentUserResolver currentUserResolver;
    private final SoDiaChiRepository soDiaChiRepository;
    private final PhuongThucVanChuyenRepository phuongThucVanChuyenRepository;
    private final AccessoryCompatibilityTool accessoryCompatibilityTool;

    @Value("${sepay.account-number:962470372816614}")
    private String sepayAccountNumber;

    @Value("${sepay.bank-brand-name:BIDV}")
    private String sepayBankBrandName;

    private static final NumberFormat VND_FORMAT = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy");
    private static final Pattern SKU_ID_PATTERN = Pattern.compile("(?i)(?:AH-ACC-|PK-)(?!20\\d{2}-)0*(\\d{1,6})\\b");
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(?i)(#?(?:AH[-_\\s]*ACC[-_\\s]*[A-Z0-9\\-_]+|ACC[-_\\s]*\\d+))");

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CartActionResult {
        private boolean success;
        private Long accessoryId;
        private String message;
        private String tenPhuKien;
        private Integer soLuong;
        private String donGia;
        private String tongTienTamTinh;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrderActionResult {
        private boolean success;
        private Long accessoryId;
        private String maDonHang;
        private String message;
        private String tenNguoiNhan;
        private String soDienThoai;
        private String diaChiGiao;
        private String tenPhuKien;
        private Integer soLuong;
        private String donGia;
        private String phiVanChuyen;
        private String shippingMethodName;
        private String tongTien;
        private String phuongThucThanhToan;
        private String trangThai;
        private String hanThanhToan;
        private String vietQrUrl;
        private Long soTienThanhToanQr;
        private String noiDungChuyenKhoan;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccessoryPaymentCheckResult {
        private boolean found;
        private boolean isPaid;
        private String maDonHang;
        private String trangThai;
        private String tongTien;
        private String thoiGianThanhToan;
        private String vietQrUrl;
        private String message;
    }

    /**
     * 1. TOOL THÊM PHỤ KIỆN VÀO GIỎ HÀNG
     */
    @Tool(description = "Thêm linh kiện hoặc phụ kiện ô tô vào giỏ hàng mua sắm của khách hàng trong bảng dbo.gio_hang và dbo.chi_tiet_gio_hang")
    @Transactional
    public CartActionResult addAccessoryToCart(
            @ToolParam(description = "Tên hoặc từ khóa phụ kiện cần thêm vào giỏ (ví dụ: cảm biến TPMS, bộ gối tựa đầu, sạc tại nhà...)") String accessoryKeyword,
            @ToolParam(description = "Số lượng muốn mua (mặc định là 1 nếu khách không chỉ rõ)") Integer quantity,
            @ToolParam(description = "Số điện thoại hoặc email của khách hàng để nhận diện giỏ hàng") String userIdentifier) {
        log.info("[Spring AI Tool] addAccessoryToCart: item={}, qty={}, user={}", accessoryKeyword, quantity,
                userIdentifier);

        try {
            int qty = (quantity == null || quantity <= 0) ? 1 : quantity;

            // 1. Tìm phụ kiện trong kho
            PhuKien item = findMatchingAccessory(accessoryKeyword);
            if (item == null) {
                return CartActionResult.builder()
                        .success(false)
                        .message("Không tìm thấy phụ kiện phù hợp với từ khóa: " + accessoryKeyword)
                        .build();
            }

            int availableStock = item.getSoLuongTon() != null ? item.getSoLuongTon() : 0;
            if (availableStock <= 0) {
                return CartActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message("Sản phẩm **" + item.getTenPhuKien() + "** hiện đang tạm hết hàng trong kho AutoHub.")
                        .build();
            }

            // 2. Xác định người dùng sở hữu giỏ hàng (ưu tiên tài khoản đang đăng nhập)
            NguoiDung user = resolveUserOrNull(userIdentifier);
            if (user == null) {
                return CartActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .donGia(VND_FORMAT.format(item.getGiaBan()))
                        .message("Quý khách vui lòng đăng nhập tài khoản AutoHub để lưu giỏ hàng đồng bộ trên hệ thống, hoặc bấm nút **Thêm vào giỏ hàng** ngay trên thẻ sản phẩm bên dưới nhé!")
                        .build();
            }

            // 3. Lấy hoặc khởi tạo giỏ hàng cho người dùng
            GioHang cart = gioHangRepository.findByNguoiDungId(user.getId())
                    .orElseGet(() -> gioHangRepository.save(GioHang.builder()
                            .nguoiDung(user)
                            .ngayCapNhat(LocalDateTime.now())
                            .build()));

            // 4. Kiểm tra tồn kho trước khi cộng dồn số lượng
            ChiTietGioHangId itemKey = new ChiTietGioHangId(cart.getId(), item.getId());
            ChiTietGioHang cartItem = chiTietGioHangRepository.findById(itemKey)
                    .orElse(ChiTietGioHang.builder()
                            .id(itemKey)
                            .gioHang(cart)
                            .phuKien(item)
                            .soLuong(0)
                            .donGiaTamTinh(item.getGiaBan())
                            .build());

            int newQty = cartItem.getSoLuong() + qty;
            if (newQty > availableStock) {
                return CartActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message("Sản phẩm **" + item.getTenPhuKien() + "** chỉ còn **" + availableStock
                                + "** bộ trong kho (giỏ hàng hiện đã có " + cartItem.getSoLuong() + ").")
                        .build();
            }

            cartItem.setSoLuong(newQty);
            cartItem.setDonGiaTamTinh(item.getGiaBan());
            chiTietGioHangRepository.save(cartItem);

            cart.setNgayCapNhat(LocalDateTime.now());
            gioHangRepository.save(cart);

            BigDecimal subTotal = item.getGiaBan().multiply(BigDecimal.valueOf(cartItem.getSoLuong()));

            return CartActionResult.builder()
                    .success(true)
                    .accessoryId(item.getId())
                    .message("Đã thêm thành công sản phẩm vào giỏ hàng của bạn!")
                    .tenPhuKien(item.getTenPhuKien())
                    .soLuong(cartItem.getSoLuong())
                    .donGia(VND_FORMAT.format(item.getGiaBan()))
                    .tongTienTamTinh(VND_FORMAT.format(subTotal))
                    .build();

        } catch (Exception ex) {
            log.error("[Spring AI Tool] Lỗi thêm vào giỏ hàng: {}", ex.getMessage(), ex);
            return CartActionResult.builder()
                    .success(false)
                    .message("Lỗi hệ thống khi thêm vào giỏ hàng: " + ex.getMessage())
                    .build();
        }
    }

    /**
     * 2. TOOL TỰ ĐỘNG CHỐT ĐƠN ĐẶT HÀNG PHỤ KIỆN TRỰC TIẾP (Hỗ trợ COD & SePay VietQR)
     */
    @Tool(description = "Tự động tạo đơn đặt hàng linh kiện/phụ kiện chính hãng cho khách hàng và lưu vào bảng dbo.don_hang_phu_kien và dbo.chi_tiet_don_hang. Hỗ trợ COD và SEPAY (sinh mã VietQR thanh toán).")
    @Transactional
    public OrderActionResult createAccessoryOrder(
            @ToolParam(description = "Tên hoặc từ khóa phụ kiện khách muốn đặt (ví dụ: bộ gối tựa đầu, cảm biến TPMS, sạc treo tường...)") String accessoryKeyword,
            @ToolParam(description = "Số lượng đặt (mặc định là 1)") Integer quantity,
            @ToolParam(description = "Họ và tên người nhận hàng") String recipientName,
            @ToolParam(description = "Số điện thoại người nhận hàng (10 chữ số, bắt đầu bằng số 0)") String phoneNumber,
            @ToolParam(description = "Địa chỉ chi tiết nhận hàng (số nhà, đường, phường/xã, quận/huyện, tỉnh/thành)") String deliveryAddress,
            @ToolParam(description = "Phương thức thanh toán: 'COD' (Thanh toán khi nhận), 'SEPAY' (Chuyển khoản QR tự động) hoặc 'VNPAY'") String paymentMethod,
            @ToolParam(description = "Ghi chú giao hàng nếu có") String note) {
        log.info("[Spring AI Tool] createAccessoryOrder: item={}, qty={}, recipient={}, phone={}, method={}",
                accessoryKeyword, quantity, recipientName, phoneNumber, paymentMethod);

        try {
            int qty = (quantity == null || quantity <= 0) ? 1 : quantity;

            // 1. Tìm phụ kiện & kiểm tra tồn kho
            PhuKien item = findMatchingAccessory(accessoryKeyword);
            if (item == null) {
                return OrderActionResult.builder()
                        .success(false)
                        .message("Không tìm thấy phụ kiện phù hợp với yêu cầu: " + accessoryKeyword)
                        .build();
            }

            int availableStock = item.getSoLuongTon() != null ? item.getSoLuongTon() : 0;
            if (availableStock < qty) {
                return OrderActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message(availableStock == 0
                                ? "Sản phẩm **" + item.getTenPhuKien() + "** hiện đã tạm hết hàng trong kho."
                                : "Sản phẩm **" + item.getTenPhuKien() + "** hiện chỉ còn **" + availableStock
                                        + "** sản phẩm trong kho (không đủ số lượng " + qty + ").")
                        .build();
            }

            // 2. Xác định khách hàng (tài khoản đang đăng nhập hoặc SĐT/Email đã đăng ký)
            NguoiDung user = resolveUserOrNull(phoneNumber);
            if (user == null) {
                return OrderActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message("Quý khách vui lòng đăng nhập tài khoản thành viên AutoHub (hoặc cung cấp SĐT đã đăng ký tài khoản) để đặt hàng và theo dõi đơn hàng trên hệ thống.")
                        .build();
            }

            SoDiaChi defaultAddr = findDefaultAddress(user.getId());

            String resolvedRecipient = (recipientName != null && !recipientName.isBlank())
                    ? recipientName.trim()
                    : (defaultAddr != null && defaultAddr.getHoTenNguoiNhan() != null && !defaultAddr.getHoTenNguoiNhan().isBlank()
                            ? defaultAddr.getHoTenNguoiNhan().trim()
                            : user.getHoTen());

            String rawPhone = (phoneNumber != null && !phoneNumber.isBlank())
                    ? phoneNumber.replaceAll("[^0-9]", "")
                    : (defaultAddr != null && defaultAddr.getSoDienThoai() != null && !defaultAddr.getSoDienThoai().isBlank()
                            ? defaultAddr.getSoDienThoai().replaceAll("[^0-9]", "")
                            : (user.getSoDienThoai() != null ? user.getSoDienThoai().replaceAll("[^0-9]", "") : ""));

            if (!rawPhone.matches("0[0-9]{9}")) {
                return OrderActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message("Số điện thoại nhận hàng phải gồm đúng 10 chữ số và bắt đầu bằng số 0 (ví dụ: 0912345678).")
                        .build();
            }

            String normalizedInputAddr = deliveryAddress != null ? AccessoryCompatibilityTool.normalizeText(deliveryAddress) : "";
            boolean useDefaultAddress = deliveryAddress == null || deliveryAddress.isBlank()
                    || normalizedInputAddr.contains("dia chi mac dinh")
                    || normalizedInputAddr.equals("mac dinh");
            String resolvedAddress = !useDefaultAddress
                    ? deliveryAddress.trim()
                    : formatFullAddress(defaultAddr);

            if (resolvedAddress == null || resolvedAddress.isBlank()) {
                return OrderActionResult.builder()
                        .success(false)
                        .accessoryId(item.getId())
                        .tenPhuKien(item.getTenPhuKien())
                        .message("Quý khách chưa có địa chỉ mặc định. Vui lòng cung cấp địa chỉ giao hàng chi tiết (ví dụ: 123 Lê Lợi, Q.1, TP.HCM).")
                        .build();
            }

            // 3. Phương thức vận chuyển & tổng tiền (khớp bảng dbo.phuong_thuc_van_chuyen)
            PhuongThucVanChuyen shippingMethod = resolveShippingMethod(resolvedAddress, note);
            BigDecimal shippingFee = (shippingMethod != null && shippingMethod.getChiPhi() != null)
                    ? shippingMethod.getChiPhi()
                    : BigDecimal.ZERO;
            String shippingName = shippingMethod != null && shippingMethod.getTenPhuongThuc() != null
                    ? shippingMethod.getTenPhuongThuc()
                    : "Giao hàng tiêu chuẩn AutoHub Logistics";

            BigDecimal unitPrice = item.getGiaBan() != null ? item.getGiaBan() : BigDecimal.ZERO;
            BigDecimal subTotal = unitPrice.multiply(BigDecimal.valueOf(qty));
            BigDecimal totalAmount = subTotal.add(shippingFee);

            // 4. Xác định phương thức thanh toán & trạng thái đơn
            PhuongThucThanhToan method = parsePaymentMethod(paymentMethod);
            LocalDateTime now = LocalDateTime.now();
            TrangThaiDonHang initialStatus = (method == PhuongThucThanhToan.SEPAY || method == PhuongThucThanhToan.VNPAY)
                    ? TrangThaiDonHang.PENDING_PAYMENT
                    : TrangThaiDonHang.PENDING;
            LocalDateTime paymentDeadline = (method == PhuongThucThanhToan.SEPAY || method == PhuongThucThanhToan.VNPAY)
                    ? now.plusMinutes(15)
                    : null;

            // 5. Trừ tồn kho thực tế trong kho
            item.setSoLuongTon(availableStock - qty);
            phuKienRepository.save(item);

            // 6. Tạo mã đơn hàng chuẩn hệ thống: AH-ACC-YYYY-XXXX
            String orderCode = generateUniqueOrderCode();

            DonHangPhuKien order = DonHangPhuKien.builder()
                    .maDonHang(orderCode)
                    .nguoiDung(user)
                    .phuongThucVanChuyen(shippingMethod)
                    .donViVanChuyen(shippingName)
                    .hoTenNguoiNhan(resolvedRecipient)
                    .soDienThoaiNhan(rawPhone)
                    .diaChiGiaoHang(resolvedAddress)
                    .ghiChuKhachHang(note != null && !note.isBlank() ? note.trim() : "Đặt hàng nhanh qua Trợ lý AI AutoHub")
                    .phuongThucThanhToan(method)
                    .phiVanChuyen(shippingFee)
                    .soTienGiamVoucher(BigDecimal.ZERO)
                    .tongTien(totalAmount)
                    .hanThanhToan(paymentDeadline)
                    .trangThai(initialStatus)
                    .ngayDat(now)
                    .build();

            DonHangPhuKien savedOrder = donHangPhuKienRepository.save(order);

            ChiTietDonHang orderDetail = ChiTietDonHang.builder()
                    .donHang(savedOrder)
                    .phuKien(item)
                    .soLuong(qty)
                    .donGia(unitPrice)
                    .build();
            chiTietDonHangRepository.save(orderDetail);

            log.info("[Spring AI Tool] Chốt đơn phụ kiện thành công! Mã đơn={}, PTTT={}, Tổng={} đ",
                    orderCode, method, totalAmount);

            String qrUrl = null;
            Long qrSandboxAmount = null;
            String transferContent = null;
            if (method == PhuongThucThanhToan.SEPAY) {
                qrSandboxAmount = PaymentSandboxHelper.calculateSandboxTestAmount(totalAmount, false);
                transferContent = orderCode;
                qrUrl = buildSepayQrUrl(qrSandboxAmount, transferContent);
            }

            String paymentLabel = switch (method) {
                case SEPAY -> "Chuyển khoản tự động SePay (VietQR 24/7)";
                case VNPAY -> "Cổng thanh toán VNPay";
                case COD -> "Thanh toán tiền mặt khi nhận hàng (COD)";
            };

            String statusLabel = switch (initialStatus) {
                case PENDING_PAYMENT -> "PENDING_PAYMENT (Chờ thanh toán trong 15 phút)";
                default -> "PENDING (Chờ xác nhận & đóng gói)";
            };

            return OrderActionResult.builder()
                    .success(true)
                    .accessoryId(item.getId())
                    .maDonHang(orderCode)
                    .message(method == PhuongThucThanhToan.SEPAY
                            ? "Khởi tạo đơn hàng thành công! Quý khách vui lòng quét mã VietQR để hoàn tất thanh toán trong 15 phút."
                            : "Đặt hàng thành công! Đơn hàng phụ kiện chính hãng đã được chuyển tới bộ phận điều phối.")
                    .tenNguoiNhan(resolvedRecipient)
                    .soDienThoai(rawPhone)
                    .diaChiGiao(resolvedAddress)
                    .tenPhuKien(item.getTenPhuKien())
                    .soLuong(qty)
                    .donGia(VND_FORMAT.format(unitPrice))
                    .phiVanChuyen(shippingFee.compareTo(BigDecimal.ZERO) == 0 ? "Miễn phí (0 ₫)" : VND_FORMAT.format(shippingFee))
                    .shippingMethodName(shippingName)
                    .tongTien(VND_FORMAT.format(totalAmount))
                    .phuongThucThanhToan(paymentLabel)
                    .trangThai(statusLabel)
                    .hanThanhToan(paymentDeadline != null ? paymentDeadline.format(TIME_FMT) : null)
                    .vietQrUrl(qrUrl)
                    .soTienThanhToanQr(qrSandboxAmount)
                    .noiDungChuyenKhoan(transferContent)
                    .build();

        } catch (Exception ex) {
            log.error("[Spring AI Tool] Lỗi tạo đơn đặt hàng: {}", ex.getMessage(), ex);
            return OrderActionResult.builder()
                    .success(false)
                    .message("Không thể khởi tạo đơn hàng: " + ex.getMessage())
                    .build();
        }
    }

    /**
     * 3. TOOL KIỂM TRA TRẠNG THÁI THANH TOÁN ĐƠN PHỤ KIỆN SEPAY
     */
    @Tool(description = "Kiểm tra trạng thái thanh toán SePay hoặc trạng thái xử lý của đơn hàng phụ kiện trong bảng dbo.don_hang_phu_kien")
    @Transactional(readOnly = true)
    public AccessoryPaymentCheckResult checkAccessoryOrderPayment(
            @ToolParam(description = "Mã đơn hàng phụ kiện (ví dụ: AH-ACC-2026-1943 hoặc chuỗi chứa mã đơn)") String orderCodeOrPrompt) {
        log.info("[Spring AI Tool] checkAccessoryOrderPayment: input={}", orderCodeOrPrompt);

        DonHangPhuKien order = resolveAccessoryOrderForCheck(orderCodeOrPrompt);
        if (order == null) {
            return AccessoryPaymentCheckResult.builder()
                    .found(false)
                    .isPaid(false)
                    .message("Hệ thống chưa tìm thấy đơn hàng phụ kiện tương ứng. Quý khách vui lòng cung cấp mã đơn hàng (ví dụ: **AH-ACC-2026-1943**) để AI kiểm tra ngay.")
                    .build();
        }

        String code = order.getMaDonHang();
        String totalFormatted = VND_FORMAT.format(order.getTongTien() != null ? order.getTongTien() : BigDecimal.ZERO);
        TrangThaiDonHang status = order.getTrangThai();

        if (status == TrangThaiDonHang.PAID || status == TrangThaiDonHang.PROCESSING
                || status == TrangThaiDonHang.SHIPPING || status == TrangThaiDonHang.DELIVERED) {
            String paidAt = order.getThoiGianThanhToan() != null ? order.getThoiGianThanhToan().format(TIME_FMT) : "Đã ghi nhận";
            String msg = String.format(
                    """
                    🎉 **XÁC NHẬN THANH TOÁN ĐƠN PHỤ KIỆN THÀNH CÔNG!**

                    • 🔖 **Mã đơn hàng:** **#%s**
                    • 👤 **Người nhận:** %s (%s)
                    • 💰 **Tổng giá trị đơn hàng:** **%s**
                    • ⏱️ **Thời gian thanh toán:** %s
                    • 🔑 **Trạng thái hiện tại:** **%s**

                    🚚 Đơn hàng của quý khách đã được xác nhận và đang được AutoHub Logistics xử lý giao hàng.
                    """.trim(),
                    code, order.getHoTenNguoiNhan(), order.getSoDienThoaiNhan(), totalFormatted, paidAt, status.name());

            return AccessoryPaymentCheckResult.builder()
                    .found(true)
                    .isPaid(true)
                    .maDonHang(code)
                    .trangThai(status.name())
                    .tongTien(totalFormatted)
                    .thoiGianThanhToan(paidAt)
                    .message(msg)
                    .build();
        }

        if (status == TrangThaiDonHang.PENDING_PAYMENT && order.getPhuongThucThanhToan() == PhuongThucThanhToan.SEPAY) {
            long sandboxAmount = PaymentSandboxHelper.calculateSandboxTestAmount(order.getTongTien(), false);
            String qrUrl = buildSepayQrUrl(sandboxAmount, code);
            String bankAcc = (sepayAccountNumber != null && !sepayAccountNumber.isBlank()) ? sepayAccountNumber : "962470372816614";
            String bankBrand = (sepayBankBrandName != null && !sepayBankBrandName.isBlank()) ? sepayBankBrandName : "BIDV";

            String msg = String.format(
                    """
                    ⏳ **ĐƠN HÀNG PHỤ KIỆN ĐANG CHỜ THANH TOÁN SEPAY**

                    Đơn hàng **#%s** hiện đang ở trạng thái **PENDING_PAYMENT**.
                    • 🏦 **Ngân hàng:** %s | **STK:** **%s**
                    • 💵 **Tổng giá trị đơn:** %s
                    • 🧪 **Số tiền chuyển khoản QR (Sandbox test):** **%s**
                    • 📝 **Nội dung chuyển khoản:** `%s`

                    ![Mã VietQR Thanh Toán SePay](%s)

                    🔄 Ngay sau khi chuyển khoản, SePay sẽ tự động xác nhận trạng thái **PAID** trong vài giây!
                    """.trim(),
                    code, bankBrand, bankAcc, totalFormatted, VND_FORMAT.format(sandboxAmount), code, qrUrl);

            return AccessoryPaymentCheckResult.builder()
                    .found(true)
                    .isPaid(false)
                    .maDonHang(code)
                    .trangThai(status.name())
                    .tongTien(totalFormatted)
                    .vietQrUrl(qrUrl)
                    .message(msg)
                    .build();
        }

        String msg = String.format(
                "📦 Đơn hàng **#%s** (%s) hiện có trạng thái **%s**, tổng tiền **%s**.",
                code,
                order.getPhuongThucThanhToan() != null ? order.getPhuongThucThanhToan().name() : "COD",
                status != null ? status.name() : "PENDING",
                totalFormatted);

        return AccessoryPaymentCheckResult.builder()
                .found(true)
                .isPaid(false)
                .maDonHang(code)
                .trangThai(status != null ? status.name() : "PENDING")
                .tongTien(totalFormatted)
                .message(msg)
                .build();
    }

    // --- HÀM TRỢ GIÚP (HELPER METHODS) ---

    public PhuKien findAccessoryById(Long accessoryId) {
        if (accessoryId == null) {
            return null;
        }
        return phuKienRepository.findById(accessoryId).filter(PhuKien::isDangHoatDong).orElse(null);
    }

    public PhuKien findMatchingAccessory(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        Matcher skuMatcher = SKU_ID_PATTERN.matcher(keyword);
        if (skuMatcher.find()) {
            try {
                long accId = Long.parseLong(skuMatcher.group(1));
                Optional<PhuKien> byId = phuKienRepository.findById(accId).filter(PhuKien::isDangHoatDong);
                if (byId.isPresent()) {
                    return byId.get();
                }
            } catch (NumberFormatException ignored) {
            }
        }

        List<String> tokens = AccessoryCompatibilityTool.extractSearchTokens(keyword);
        if (tokens.isEmpty()) {
            return null;
        }

        List<AccessoryCompatibilityTool.AccessoryDetail> matches = accessoryCompatibilityTool.searchCompatibleAccessories(keyword);
        if (matches == null || matches.isEmpty()) {
            return null;
        }

        Long topId = matches.get(0).getId();
        return phuKienRepository.findById(topId).filter(PhuKien::isDangHoatDong).orElse(null);
    }

    public NguoiDung resolveUserOrNull(String identifier) {
        NguoiDung current = currentUserResolver != null ? currentUserResolver.findAuthenticatedUserOrNull() : null;
        if (current != null && !current.isDeleted()) {
            return current;
        }
        if (identifier != null && !identifier.isBlank()) {
            String trimmed = identifier.trim();
            Optional<NguoiDung> byPhone = nguoiDungRepository.findBySoDienThoai(trimmed);
            if (byPhone.isPresent() && !byPhone.get().isDeleted()) {
                return byPhone.get();
            }
            Optional<NguoiDung> byEmail = nguoiDungRepository.findByEmail(trimmed);
            if (byEmail.isPresent() && !byEmail.get().isDeleted()) {
                return byEmail.get();
            }
        }
        return null;
    }

    public SoDiaChi findDefaultAddress(Long userId) {
        if (userId == null || soDiaChiRepository == null) {
            return null;
        }
        List<SoDiaChi> addresses = soDiaChiRepository.findByNguoiDungId(userId);
        if (addresses == null || addresses.isEmpty()) {
            return null;
        }
        return addresses.stream().filter(SoDiaChi::isMacDinh).findFirst().orElse(addresses.get(0));
    }

    public String formatFullAddress(SoDiaChi addr) {
        if (addr == null) {
            return null;
        }
        return Stream.of(addr.getDiaChiChiTiet(), addr.getPhuongXa(), addr.getQuanHuyen(), addr.getTinhThanh())
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .collect(Collectors.joining(", "));
    }

    private PhuongThucVanChuyen resolveShippingMethod(String address, String note) {
        if (phuongThucVanChuyenRepository == null) {
            return null;
        }
        String combined = ((address != null ? address : "") + " " + (note != null ? note : "")).toLowerCase();
        if (combined.contains("hỏa tốc") || combined.contains("hoa toc") || combined.contains("lắp đặt tận nơi")) {
            Optional<PhuongThucVanChuyen> express = phuongThucVanChuyenRepository.findByMaPhuongThucIgnoreCase("EXPRESS_TECHNICIAN");
            if (express.isPresent()) {
                return express.get();
            }
        }
        return phuongThucVanChuyenRepository.findByMaPhuongThucIgnoreCase("STANDARD")
                .or(() -> phuongThucVanChuyenRepository.findByDangHoatDongTrueAndIsDeletedFalseOrderByThuTuAsc().stream().findFirst())
                .orElse(null);
    }

    private PhuongThucThanhToan parsePaymentMethod(String paymentMethod) {
        if (paymentMethod == null || paymentMethod.isBlank()) {
            return PhuongThucThanhToan.COD;
        }
        String upper = AccessoryCompatibilityTool.normalizeText(paymentMethod).toUpperCase();
        if (upper.contains("SEPAY") || upper.contains("CHUYEN KHOAN") || upper.contains("VIETQR") || upper.contains("QR")
                || upper.equals("CK")) {
            return PhuongThucThanhToan.SEPAY;
        }
        if (upper.contains("VNPAY")) {
            return PhuongThucThanhToan.VNPAY;
        }
        return PhuongThucThanhToan.COD;
    }

    private String generateUniqueOrderCode() {
        int year = Year.now().getValue();
        for (int attempt = 0; attempt < 8; attempt++) {
            int num = 1000 + ThreadLocalRandom.current().nextInt(9000);
            String candidate = "AH-ACC-" + year + "-" + num;
            if (donHangPhuKienRepository.findByMaDonHang(candidate).isEmpty()) {
                return candidate;
            }
        }
        return "AH-ACC-" + year + "-" + (System.currentTimeMillis() % 100000L);
    }

    private String buildSepayQrUrl(long sandboxAmount, String orderCode) {
        String bankAcc = (sepayAccountNumber != null && !sepayAccountNumber.isBlank()) ? sepayAccountNumber : "962470372816614";
        String bankBrand = (sepayBankBrandName != null && !sepayBankBrandName.isBlank()) ? sepayBankBrandName : "BIDV";
        return "https://qr.sepay.vn/img?acc=" + bankAcc + "&bank=" + bankBrand + "&amount=" + sandboxAmount + "&des=" + orderCode;
    }

    private DonHangPhuKien resolveAccessoryOrderForCheck(String codeOrPrompt) {
        if (codeOrPrompt != null && !codeOrPrompt.isBlank()) {
            Matcher matcher = ORDER_CODE_PATTERN.matcher(codeOrPrompt);
            if (matcher.find()) {
                String extracted = matcher.group(1).trim().replace("#", "").replaceAll("\\s+", "-");
                Optional<DonHangPhuKien> opt = donHangPhuKienRepository.findByMaDonHang(extracted);
                if (opt.isPresent()) return opt.get();

                String alphaNum = extracted.replaceAll("[^A-Za-z0-9]", "").toUpperCase();
                if (alphaNum.startsWith("AHACC") && alphaNum.length() > 9) {
                    String reconstructed = "AH-ACC-" + alphaNum.substring(5, 9) + "-" + alphaNum.substring(9);
                    opt = donHangPhuKienRepository.findByMaDonHang(reconstructed);
                    if (opt.isPresent()) return opt.get();
                }
            }
        }
        NguoiDung current = currentUserResolver != null ? currentUserResolver.findAuthenticatedUserOrNull() : null;
        if (current != null) {
            List<DonHangPhuKien> userOrders = donHangPhuKienRepository.findByNguoiDungIdOrderByNgayDatDesc(current.getId());
            if (userOrders != null && !userOrders.isEmpty()) {
                return userOrders.stream()
                        .filter(o -> o.getTrangThai() == TrangThaiDonHang.PENDING_PAYMENT)
                        .findFirst()
                        .orElse(userOrders.get(0));
            }
        }
        return null;
    }
}
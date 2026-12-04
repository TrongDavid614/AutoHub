package com.autohub.core.car.service;

import com.autohub.core.car.entity.HinhAnhXe;
import com.autohub.core.car.entity.MauSac;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.entity.XeDinhDanh;
import com.autohub.core.car.repository.HinhAnhXeRepository;
import com.autohub.core.car.repository.MauSacRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.car.repository.XeDinhDanhRepository;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.TrangThaiXeVIN;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.TonKhoXe;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.TonKhoXeRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;

/**
 * Ensures every active PhienBanXe has valid TonKhoXe stock, ISO-3779 valid XeDinhDanh VINs (CK_xdd_vin),
 * and XeDemo records so deposit checkout, VIN assignment, and test drives work for all models.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CarInventoryProvisioningService {

    private static final String VIN_ALPHABET = "ABCDEFGHJKLMNPRSTUVWXYZ0123456789"; // Excludes I, O, Q per CK_xdd_vin
    private static final int DEFAULT_STOCK_PER_SHOWROOM = 3;
    private static final int MIN_AVAILABLE_VINS_PER_VARIANT = 2;

    private final PhienBanXeRepository phienBanXeRepository;
    private final MauSacRepository mauSacRepository;
    private final ShowroomRepository showroomRepository;
    private final TonKhoXeRepository tonKhoXeRepository;
    private final XeDinhDanhRepository xeDinhDanhRepository;
    private final XeDemoRepository xeDemoRepository;
    private final HinhAnhXeRepository hinhAnhXeRepository;

    /**
     * Resolves matching TonKhoXe for a specific PhienBanXe (never falls back to a different car model).
     * If the variant has no stock row yet for the requested showroom/color, provisions one automatically.
     */
    @Transactional
    public TonKhoXe resolveOrProvisionStock(PhienBanXe variant, String preferredShowroomName, String preferredColorName) {
        if (variant == null) {
            return null;
        }

        List<TonKhoXe> variantStocks = tonKhoXeRepository.findAll().stream()
                .filter(tk -> tk.getPhienBanXe() != null && variant.getId().equals(tk.getPhienBanXe().getId()))
                .toList();

        Showroom targetShowroom = resolveShowroom(preferredShowroomName);
        MauSac targetColor = resolveColor(preferredColorName, variant);

        // 1. Exact match on variant + showroom + color (when color explicitly requested)
        if (targetShowroom != null && preferredColorName != null && !preferredColorName.isBlank() && targetColor != null) {
            for (TonKhoXe tk : variantStocks) {
                if (tk.getShowroom() != null && targetShowroom.getId().equals(tk.getShowroom().getId())
                        && tk.getMauSac() != null && targetColor.getId().equals(tk.getMauSac().getId())) {
                    ensureAtLeastOneAvailableVin(variant, tk);
                    return tk;
                }
            }

            // Check DB unique constraint before creating a new (variant, color, showroom) row
            Optional<TonKhoXe> existing = tonKhoXeRepository.findByPhienBanXeIdAndMauSacIdAndShowroomId(
                    variant.getId(), targetColor.getId(), targetShowroom.getId());
            if (existing.isPresent()) {
                ensureAtLeastOneAvailableVin(variant, existing.get());
                return existing.get();
            }

            TonKhoXe provisioned = tonKhoXeRepository.save(TonKhoXe.builder()
                    .phienBanXe(variant)
                    .mauSac(targetColor)
                    .showroom(targetShowroom)
                    .soLuongKhaDung(DEFAULT_STOCK_PER_SHOWROOM)
                    .soLuongDangGiuCho(0)
                    .build());
            ensureAtLeastOneAvailableVin(variant, provisioned);
            return provisioned;
        }

        // 2. Match variant + preferred showroom
        if (targetShowroom != null) {
            for (TonKhoXe tk : variantStocks) {
                if (tk.getShowroom() != null && targetShowroom.getId().equals(tk.getShowroom().getId())) {
                    ensureAtLeastOneAvailableVin(variant, tk);
                    return tk;
                }
            }
        }

        // 3. Match variant + preferred color
        if (targetColor != null) {
            for (TonKhoXe tk : variantStocks) {
                if (tk.getMauSac() != null && targetColor.getId().equals(tk.getMauSac().getId())) {
                    ensureAtLeastOneAvailableVin(variant, tk);
                    return tk;
                }
            }
        }

        // 4. Any existing stock of this exact variant
        if (!variantStocks.isEmpty()) {
            TonKhoXe chosen = variantStocks.get(0);
            ensureAtLeastOneAvailableVin(variant, chosen);
            return chosen;
        }

        // 5. No stock exists yet for this variant -> provision for this exact PhienBanXe
        if (targetShowroom == null || targetColor == null) {
            return null;
        }

        TonKhoXe created = tonKhoXeRepository.save(TonKhoXe.builder()
                .phienBanXe(variant)
                .mauSac(targetColor)
                .showroom(targetShowroom)
                .soLuongKhaDung(DEFAULT_STOCK_PER_SHOWROOM)
                .soLuongDangGiuCho(0)
                .build());
        ensureAtLeastOneAvailableVin(variant, created);
        return created;
    }

    /**
     * Provisions TonKhoXe (across active showrooms), CO_SAN XeDinhDanh VINs, and SAN_SANG XeDemo
     * for a newly created car variant.
     */
    @Transactional
    public void provisionInitialStockAndVinsForVariant(PhienBanXe variant, boolean seedDemoCarIfNeeded) {
        if (variant == null || variant.getId() == null) {
            return;
        }
        List<MauSac> allColors = ensureDefaultColorsExist();
        List<Showroom> showrooms = resolveActiveShowrooms();
        if (allColors.isEmpty() || showrooms.isEmpty()) {
            return;
        }

        MauSac defaultColor = pickDefaultColorForVariant(variant, allColors, null);
        Set<String> usedVins = loadExistingVins();
        List<TonKhoXe> createdOrExisting = new ArrayList<>();

        for (Showroom sr : showrooms) {
            Optional<TonKhoXe> existing = tonKhoXeRepository.findByPhienBanXeIdAndMauSacIdAndShowroomId(
                    variant.getId(), defaultColor.getId(), sr.getId());
            TonKhoXe stock = existing.orElseGet(() -> tonKhoXeRepository.save(TonKhoXe.builder()
                    .phienBanXe(variant)
                    .mauSac(defaultColor)
                    .showroom(sr)
                    .soLuongKhaDung(DEFAULT_STOCK_PER_SHOWROOM)
                    .soLuongDangGiuCho(0)
                    .build()));
            createdOrExisting.add(stock);
        }

        for (int i = 0; i < Math.min(MIN_AVAILABLE_VINS_PER_VARIANT, createdOrExisting.size()); i++) {
            String vin = generateUniqueValidVin(variant, i + 1, usedVins);
            xeDinhDanhRepository.save(XeDinhDanh.builder()
                    .tonKhoXe(createdOrExisting.get(i))
                    .soKhungVIN(vin)
                    .trangThai(TrangThaiXeVIN.CO_SAN)
                    .build());
            usedVins.add(vin);
        }

        if (seedDemoCarIfNeeded && xeDemoRepository.findByPhienBanXeId(variant.getId()).isEmpty()) {
            createDemoCar(variant, showrooms.get(0));
        }
    }

    /**
     * Idempotent startup seeder ensuring every active PhienBanXe in AutoHubDB has TonKhoXe,
     * CO_SAN XeDinhDanh VINs, and at least one SAN_SANG XeDemo for demo readiness.
     */
    @Transactional
    public int seedMissingInventoryForAllActiveCars() {
        List<MauSac> allColors = ensureDefaultColorsExist();
        List<Showroom> showrooms = resolveActiveShowrooms();
        if (allColors.isEmpty() || showrooms.isEmpty()) {
            log.warn("[CarInventorySeeder] Missing MauSac or Showroom data, skipping car inventory provisioning.");
            return 0;
        }

        List<PhienBanXe> activeVariants = phienBanXeRepository.findAll().stream()
                .filter(v -> !v.isDeleted() && v.isDangHoatDong())
                .toList();

        List<TonKhoXe> allStocks = tonKhoXeRepository.findAll();
        List<XeDinhDanh> allVins = xeDinhDanhRepository.findAll();
        List<XeDemo> allDemos = xeDemoRepository.findAll();
        List<HinhAnhXe> allImages = hinhAnhXeRepository.findAll();

        Set<String> usedVins = new HashSet<>();
        for (XeDinhDanh v : allVins) {
            if (v.getSoKhungVIN() != null) {
                usedVins.add(v.getSoKhungVIN().trim().toUpperCase(Locale.ROOT));
            }
        }

        int provisionedCount = 0;

        for (PhienBanXe variant : activeVariants) {
            Long variantId = variant.getId();
            List<TonKhoXe> variantStocks = new ArrayList<>(allStocks.stream()
                    .filter(tk -> tk.getPhienBanXe() != null && variantId.equals(tk.getPhienBanXe().getId()))
                    .toList());

            MauSac defaultColor = pickDefaultColorForVariant(variant, allColors, allImages);

            // 1. Ensure each active showroom has at least 1 TonKhoXe row for this variant
            for (Showroom sr : showrooms) {
                boolean existsAtShowroom = variantStocks.stream()
                        .anyMatch(tk -> tk.getShowroom() != null && sr.getId().equals(tk.getShowroom().getId()));
                if (!existsAtShowroom) {
                    Optional<TonKhoXe> exactDup = tonKhoXeRepository.findByPhienBanXeIdAndMauSacIdAndShowroomId(
                            variantId, defaultColor.getId(), sr.getId());
                    TonKhoXe stock = exactDup.orElseGet(() -> tonKhoXeRepository.save(TonKhoXe.builder()
                            .phienBanXe(variant)
                            .mauSac(defaultColor)
                            .showroom(sr)
                            .soLuongKhaDung(DEFAULT_STOCK_PER_SHOWROOM)
                            .soLuongDangGiuCho(0)
                            .build()));
                    variantStocks.add(stock);
                    allStocks.add(stock);
                    provisionedCount++;
                }
            }

            // 2. Ensure at least MIN_AVAILABLE_VINS_PER_VARIANT CO_SAN VINs for this variant
            long availableVinCount = allVins.stream()
                    .filter(v -> v.getTrangThai() == TrangThaiXeVIN.CO_SAN
                            && v.getTonKhoXe() != null
                            && v.getTonKhoXe().getPhienBanXe() != null
                            && variantId.equals(v.getTonKhoXe().getPhienBanXe().getId()))
                    .count();

            int seq = 1;
            int stockIdx = 0;
            while (availableVinCount < MIN_AVAILABLE_VINS_PER_VARIANT && !variantStocks.isEmpty()) {
                TonKhoXe targetStock = variantStocks.get(stockIdx % variantStocks.size());
                String vin = generateUniqueValidVin(variant, seq++, usedVins);
                XeDinhDanh savedVin = xeDinhDanhRepository.save(XeDinhDanh.builder()
                        .tonKhoXe(targetStock)
                        .soKhungVIN(vin)
                        .trangThai(TrangThaiXeVIN.CO_SAN)
                        .build());
                usedVins.add(vin);
                allVins.add(savedVin);
                availableVinCount++;
                stockIdx++;
                provisionedCount++;
            }

            // 3. Ensure at least 1 SAN_SANG XeDemo exists for this variant
            boolean hasReadyDemo = allDemos.stream()
                    .anyMatch(d -> d.getPhienBanXe() != null
                            && variantId.equals(d.getPhienBanXe().getId())
                            && d.isDangHoatDong()
                            && d.getTrangThai() == TrangThaiXeDemo.SAN_SANG);
            if (!hasReadyDemo) {
                XeDemo demo = createDemoCar(variant, showrooms.get((int) (variantId % showrooms.size())));
                allDemos.add(demo);
                provisionedCount++;
            }
        }

        return provisionedCount;
    }

    private void ensureAtLeastOneAvailableVin(PhienBanXe variant, TonKhoXe stock) {
        if (stock == null || variant == null || variant.getId() == null) {
            return;
        }
        boolean hasAvailableVin = xeDinhDanhRepository.findByTrangThai(TrangThaiXeVIN.CO_SAN).stream()
                .anyMatch(v -> v.getTonKhoXe() != null
                        && v.getTonKhoXe().getPhienBanXe() != null
                        && variant.getId().equals(v.getTonKhoXe().getPhienBanXe().getId()));
        if (!hasAvailableVin) {
            Set<String> usedVins = loadExistingVins();
            String vin = generateUniqueValidVin(variant, 1, usedVins);
            xeDinhDanhRepository.save(XeDinhDanh.builder()
                    .tonKhoXe(stock)
                    .soKhungVIN(vin)
                    .trangThai(TrangThaiXeVIN.CO_SAN)
                    .build());
        }
    }

    private XeDemo createDemoCar(PhienBanXe variant, Showroom sr) {
        int baseNum = (int) (10000 + ((variant.getId() * 137) % 89000));
        String prefix = (sr.getId() != null && sr.getId() == 1L) ? "30K-" : (sr.getId() != null && sr.getId() == 3L) ? "43A-" : "51K-";
        String plate = formatPlate(prefix, baseNum);
        while (xeDemoRepository.existsByBienSoIgnoreCase(plate)) {
            baseNum = (baseNum + 17) % 90000 + 10000;
            plate = formatPlate(prefix, baseNum);
        }
        return xeDemoRepository.save(XeDemo.builder()
                .showroom(sr)
                .phienBanXe(variant)
                .bienSo(plate)
                .soOdoHienTai(950)
                .trangThai(TrangThaiXeDemo.SAN_SANG)
                .dangHoatDong(true)
                .build());
    }

    private String formatPlate(String prefix, int fiveDigits) {
        int head = fiveDigits / 100;
        int tail = fiveDigits % 100;
        return String.format("%s%03d.%02d", prefix, head, tail);
    }

    private Set<String> loadExistingVins() {
        Set<String> used = new HashSet<>();
        for (XeDinhDanh v : xeDinhDanhRepository.findAll()) {
            if (v.getSoKhungVIN() != null) {
                used.add(v.getSoKhungVIN().trim().toUpperCase(Locale.ROOT));
            }
        }
        return used;
    }

    /**
     * Generates a 17-character VIN using only [A-HJ-NPR-Z0-9] to satisfy SQL Server CK_xdd_vin.
     */
    private String generateUniqueValidVin(PhienBanXe variant, int startSeq, Set<String> usedVins) {
        String brandName = variant.getDongXe() != null && variant.getDongXe().getHangXe() != null
                ? variant.getDongXe().getHangXe().getTenHangXe()
                : "AH";
        String sanitizedPrefix = sanitizeForVin(brandName + variant.getTenPhienBan(), 3);

        int seq = Math.max(1, startSeq);
        while (true) {
            long idPart = variant.getId() != null ? variant.getId() : 1L;
            String rawSuffix = String.format("26%05d%05d", idPart % 100000, seq % 100000);
            String candidate = ("AH" + sanitizedPrefix + rawSuffix).substring(0, 17);
            if (!usedVins.contains(candidate) && xeDinhDanhRepository.findBySoKhungVIN(candidate).isEmpty()) {
                return candidate;
            }
            seq++;
        }
    }

    private String sanitizeForVin(String input, int length) {
        StringBuilder sb = new StringBuilder();
        if (input != null) {
            String normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
                    .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                    .toUpperCase(Locale.ROOT);
            for (char c : normalized.toCharArray()) {
                if (VIN_ALPHABET.indexOf(c) >= 0) {
                    sb.append(c);
                    if (sb.length() == length) {
                        break;
                    }
                }
            }
        }
        while (sb.length() < length) {
            sb.append('X');
        }
        return sb.toString();
    }

    private List<Showroom> resolveActiveShowrooms() {
        List<Showroom> all = showroomRepository.findAllByOrderByIdAsc();
        List<Showroom> active = all.stream().filter(Showroom::isDangHoatDong).toList();
        return active.isEmpty() ? all : active;
    }

    private Showroom resolveShowroom(String preferredShowroomName) {
        List<Showroom> showrooms = resolveActiveShowrooms();
        if (showrooms.isEmpty()) {
            return null;
        }
        if (preferredShowroomName != null && !preferredShowroomName.isBlank()) {
            String needle = normalizeText(preferredShowroomName);
            for (Showroom sr : showrooms) {
                if (sr.getTenShowroom() != null) {
                    String candidate = normalizeText(sr.getTenShowroom());
                    if (needle.contains(candidate) || candidate.contains(needle)) {
                        return sr;
                    }
                }
            }
            // Match common city/district aliases ("Q7", "Thủ Đức", "Hà Nội", "Đà Nẵng")
            for (Showroom sr : showrooms) {
                String candidate = normalizeText(sr.getTenShowroom() + " " + sr.getDiaChi());
                if ((needle.contains("q7") || needle.contains("quan 7")) && candidate.contains("quan 7")) {
                    return sr;
                }
                if (needle.contains("thu duc") && candidate.contains("thu duc")) {
                    return sr;
                }
                if ((needle.contains("ha noi") || needle.contains("my dinh")) && candidate.contains("ha noi")) {
                    return sr;
                }
                if (needle.contains("da nang") && candidate.contains("da nang")) {
                    return sr;
                }
            }
        }
        return showrooms.get(0);
    }

    private MauSac resolveColor(String preferredColorName, PhienBanXe variant) {
        List<MauSac> colors = ensureDefaultColorsExist();
        if (colors.isEmpty()) {
            return null;
        }
        if (preferredColorName != null && !preferredColorName.isBlank()) {
            String needle = normalizeText(preferredColorName);
            for (MauSac c : colors) {
                if (c.getTenMau() != null) {
                    String candidate = normalizeText(c.getTenMau());
                    if (candidate.equals(needle) || candidate.contains(needle) || needle.contains(candidate)) {
                        return c;
                    }
                }
            }
        }
        return pickDefaultColorForVariant(variant, colors, null);
    }

    private MauSac pickDefaultColorForVariant(PhienBanXe variant, List<MauSac> allColors, List<HinhAnhXe> preloadedImages) {
        if (variant != null && variant.getId() != null) {
            List<HinhAnhXe> imgs = preloadedImages != null
                    ? preloadedImages.stream().filter(i -> i.getPhienBanXe() != null && variant.getId().equals(i.getPhienBanXe().getId())).toList()
                    : hinhAnhXeRepository.findByPhienBanXeIdOrderByThuTuHienThiAsc(variant.getId());
            for (HinhAnhXe img : imgs) {
                if (img.getMauSac() != null) {
                    return img.getMauSac();
                }
            }
            int idx = (int) (Math.abs(variant.getId()) % allColors.size());
            return allColors.get(idx);
        }
        return allColors.get(0);
    }

    private List<MauSac> ensureDefaultColorsExist() {
        List<MauSac> colors = mauSacRepository.findAll();
        if (!colors.isEmpty()) {
            return colors;
        }
        List<MauSac> defaults = List.of(
                MauSac.builder().tenMau("Xanh Riviera").maHex("#0284C7").build(),
                MauSac.builder().tenMau("Trắng Ceramic").maHex("#F8FAFC").build(),
                MauSac.builder().tenMau("Xám Liquid").maHex("#94A3B8").build(),
                MauSac.builder().tenMau("Đen Obsidian").maHex("#0F172A").build(),
                MauSac.builder().tenMau("Đỏ Crimson").maHex("#DC2626").build(),
                MauSac.builder().tenMau("Xanh Phantom").maHex("#1E293B").build(),
                MauSac.builder().tenMau("Xanh Deep Ocean").maHex("#0A3B52").build()
        );
        return mauSacRepository.saveAll(defaults);
    }

    private String normalizeText(String input) {
        if (input == null) {
            return "";
        }
        return Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .trim();
    }
}

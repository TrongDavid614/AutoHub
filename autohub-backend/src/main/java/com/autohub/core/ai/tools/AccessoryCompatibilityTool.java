package com.autohub.core.ai.tools;

import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.repository.PhuKienRepository;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class AccessoryCompatibilityTool {

    private final PhuKienRepository phuKienRepository;

    private static final Set<String> STOP_WORDS = Set.copyOf(Arrays.asList(
            "toi", "minh", "em", "anh", "chi", "ban", "shop", "ad", "autohub",
            "muon", "mua", "can", "tim", "kiem", "xem", "hoi",
            "gia", "banh", "bao", "nhieu", "cho", "voi", "cua", "ve", "o",
            "tai", "co", "khong", "nao", "gi", "dat", "hang", "them", "vao",
            "loai", "mon", "chiec", "cai", "bo", "san", "pham",
            "dung", "cu", "phu", "kien", "tung", "thiet", "bi", "do", "choi",
            "xe", "oto", "chinh", "trong", "nay", "kia", "nhe"
    ));

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AccessoryDetail {
        private Long id;
        private Long danhMucId;
        private String tenDanhMuc;
        private String tenPhuKien;
        private String thuongHieu;
        private BigDecimal giaBan;
        private Integer soLuongTon;
        private String quyCachLapDat;
        private String hinhAnh;
        private boolean dungChung;
        private String trangThaiTon;
    }

    @Tool(description = "Tìm kiếm phụ kiện và dụng cụ ô tô chính hãng trong bảng dbo.phu_kien theo tên, loại sản phẩm hoặc dòng xe")
    public List<AccessoryDetail> searchCompatibleAccessories(
            @ToolParam(description = "Tên phụ kiện/dụng cụ hoặc từ khóa cần tìm (ví dụ: cảm biến áp suất lốp, TPMS, sạc, thảm, camera, bơm lốp)") String keyword
    ) {
        log.info("[Spring AI Tool] searchCompatibleAccessories called with keyword: {}", keyword);
        List<PhuKien> activeAccessories = phuKienRepository.findAll().stream()
                .filter(PhuKien::isDangHoatDong)
                .collect(Collectors.toList());

        List<String> queryTokens = extractSearchTokens(keyword);
        String normalizedPhrase = normalizeText(keyword);

        // If no specific product/model tokens remain (e.g. "tôi muốn mua phụ kiện"), list available catalog items
        if (queryTokens.isEmpty()) {
            return activeAccessories.stream()
                    .sorted(Comparator
                            .comparingInt((PhuKien pk) -> (pk.getSoLuongTon() != null && pk.getSoLuongTon() > 0) ? 0 : 1)
                            .thenComparing(PhuKien::getId))
                    .limit(8)
                    .map(this::toDetail)
                    .collect(Collectors.toList());
        }

        List<ScoredAccessory> scored = new ArrayList<>();
        int maxScore = 0;
        for (PhuKien pk : activeAccessories) {
            int score = scoreAccessory(pk, queryTokens, normalizedPhrase);
            if (score > 0) {
                scored.add(new ScoredAccessory(pk, score));
                if (score > maxScore) {
                    maxScore = score;
                }
            }
        }

        int finalMax = maxScore;
        int cutoff = finalMax >= 75 ? (int) Math.ceil(finalMax * 0.5) : 1;

        return scored.stream()
                .filter(s -> s.score() >= cutoff)
                .sorted(Comparator
                        .comparingInt(ScoredAccessory::score).reversed()
                        .thenComparingInt(s -> (s.accessory().getSoLuongTon() != null && s.accessory().getSoLuongTon() > 0) ? 0 : 1)
                        .thenComparing(s -> s.accessory().getId()))
                .limit(8)
                .map(s -> toDetail(s.accessory()))
                .collect(Collectors.toList());
    }

    public static List<String> extractSearchTokens(String text) {
        String normalized = normalizeText(text)
                .replaceAll("\\b(tu van|phu kien|dung cu|phu tung|do choi|o to|chinh hang|gio hang)\\b", " ")
                .trim();
        if (normalized.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(normalized.split("\\s+"))
                .map(String::trim)
                .filter(token -> token.length() >= 2 && !STOP_WORDS.contains(token))
                .distinct()
                .collect(Collectors.toList());
    }

    public static String normalizeText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'd')
                .toLowerCase();
        return decomposed.replaceAll("[^a-z0-9]+", " ").trim();
    }

    public static Set<String> toWordSet(String normalizedText) {
        if (normalizedText == null || normalizedText.isBlank()) {
            return Set.of();
        }
        return new HashSet<>(Arrays.asList(normalizedText.split("\\s+")));
    }

    public int scoreAccessory(PhuKien pk, List<String> queryTokens, String normalizedRawPrompt) {
        String nameNorm = normalizeText(pk.getTenPhuKien());
        String brandNorm = normalizeText(pk.getThuongHieu());
        String catNorm = pk.getDanhMucPhuKien() != null ? normalizeText(pk.getDanhMucPhuKien().getTenDanhMuc()) : "";
        String specNorm = normalizeText(pk.getQuyCachLapDat());
        String modelsNorm = pk.getDongXes() != null
                ? pk.getDongXes().stream().map(dx -> normalizeText(dx.getTenDongXe())).collect(Collectors.joining(" "))
                : "";

        Set<String> nameWords = toWordSet(nameNorm);
        Set<String> brandWords = toWordSet(brandNorm);
        Set<String> catWords = toWordSet(catNorm);
        Set<String> specWords = toWordSet(specNorm);
        Set<String> modelWords = toWordSet(modelsNorm);

        int score = 0;
        if (!nameNorm.isEmpty() && !normalizedRawPrompt.isEmpty() && normalizedRawPrompt.contains(nameNorm)) {
            score += 200;
        }

        int nameMatches = 0;
        int matchedTokens = 0;
        for (String token : queryTokens) {
            if (nameWords.contains(token) || (token.length() >= 4 && nameNorm.contains(token))) {
                score += nameWords.contains(token) ? 25 : 12;
                nameMatches++;
                matchedTokens++;
            } else if (brandWords.contains(token) || catWords.contains(token)) {
                score += 12;
                matchedTokens++;
            } else if (specWords.contains(token) || (token.length() >= 4 && specNorm.contains(token))) {
                score += specWords.contains(token) ? 10 : 5;
                matchedTokens++;
            } else if (modelWords.contains(token) || (token.length() >= 4 && modelsNorm.contains(token))) {
                score += 8;
                matchedTokens++;
            }
        }

        if (queryTokens.size() >= 2 && nameMatches == 0 && matchedTokens <= 1 && score < 200) {
            return 0;
        }
        if (queryTokens.size() > 1 && nameMatches == queryTokens.size()) {
            score += 50;
        }
        return score;
    }

    private AccessoryDetail toDetail(PhuKien pk) {
        int ton = pk.getSoLuongTon() != null ? pk.getSoLuongTon() : 0;
        return AccessoryDetail.builder()
                .id(pk.getId())
                .danhMucId(pk.getDanhMucPhuKien() != null ? pk.getDanhMucPhuKien().getId() : null)
                .tenDanhMuc(pk.getDanhMucPhuKien() != null ? pk.getDanhMucPhuKien().getTenDanhMuc() : null)
                .tenPhuKien(pk.getTenPhuKien())
                .thuongHieu(pk.getThuongHieu())
                .giaBan(pk.getGiaBan())
                .soLuongTon(ton)
                .quyCachLapDat(pk.getQuyCachLapDat())
                .hinhAnh(pk.getHinhAnh())
                .dungChung(pk.isDungChung())
                .trangThaiTon(ton > 0 ? "CÒN HÀNG (" + ton + " sản phẩm)" : "HẾT HÀNG TẠM THỜI")
                .build();
    }

    private record ScoredAccessory(PhuKien accessory, int score) {}
}

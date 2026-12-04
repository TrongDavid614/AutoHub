-- =============================================================================
-- AutoHub SQL Server Demo Seed: Bổ sung đầy đủ Tồn Kho Xe (dbo.ton_kho_xe),
-- Số Khung VIN sẵn sàng (dbo.xe_dinh_danh) và Xe Demo Lái Thử (dbo.xe_demo)
-- cho TOÀN BỘ phiên bản xe đang mở bán (bao gồm e:HEV RS Hybrid, v.v.)
-- An toàn khi chạy lại nhiều lần (Idempotent) trên SSMS Local & Server AutoHubDB
-- =============================================================================

USE [AutoHubDB];
GO

SET NOCOUNT ON;

-- 1. Đảm bảo có đủ bảng màu sắc cơ bản
IF NOT EXISTS (SELECT 1 FROM dbo.mau_sac)
BEGIN
    INSERT INTO dbo.mau_sac (ten_mau, ma_hex) VALUES
    (N'Xanh Riviera', '#0284C7'),
    (N'Trắng Ceramic', '#F8FAFC'),
    (N'Xám Liquid', '#94A3B8'),
    (N'Đen Obsidian', '#0F172A'),
    (N'Đỏ Crimson', '#DC2626'),
    (N'Xanh Phantom', '#1E293B'),
    (N'Xanh Deep Ocean', '#0A3B52');
END
GO

-- 2. Bổ sung Tồn Kho Xe cho mọi (Phiên Bản Xe x Showroom) chưa có hàng
DECLARE @DefaultMauSacId BIGINT;
SELECT TOP 1 @DefaultMauSacId = id FROM dbo.mau_sac ORDER BY id ASC;

INSERT INTO dbo.ton_kho_xe (phien_ban_id, mau_sac_id, showroom_id, so_luong_kha_dung, so_luong_dang_giu_cho)
SELECT
    pb.id AS phien_ban_id,
    ISNULL(
        (SELECT TOP 1 ha.mau_sac_id FROM dbo.hinh_anh_xe ha WHERE ha.phien_ban_id = pb.id AND ha.mau_sac_id IS NOT NULL ORDER BY ha.thu_tu_hien_thi ASC),
        @DefaultMauSacId
    ) AS mau_sac_id,
    sr.id AS showroom_id,
    3 AS so_luong_kha_dung,
    0 AS so_luong_dang_giu_cho
FROM dbo.phien_ban_xe pb
CROSS JOIN dbo.showroom sr
WHERE pb.is_deleted = 0
  AND pb.dang_hoat_dong = 1
  AND sr.dang_hoat_dong = 1
  AND NOT EXISTS (
      SELECT 1 FROM dbo.ton_kho_xe tk
      WHERE tk.phien_ban_id = pb.id AND tk.showroom_id = sr.id
  )
  AND NOT EXISTS (
      SELECT 1 FROM dbo.ton_kho_xe tk2
      WHERE tk2.phien_ban_id = pb.id
        AND tk2.mau_sac_id = ISNULL(
            (SELECT TOP 1 ha.mau_sac_id FROM dbo.hinh_anh_xe ha WHERE ha.phien_ban_id = pb.id AND ha.mau_sac_id IS NOT NULL ORDER BY ha.thu_tu_hien_thi ASC),
            @DefaultMauSacId
        )
        AND tk2.showroom_id = sr.id
  );
GO

-- 3. Bổ sung ít nhất 2 số khung VIN hợp lệ (17 ký tự, đúng chuẩn CK_xdd_vin không có I/O/Q)
-- cho mỗi phiên bản xe đang mở bán để Staff luôn có VIN gán khi khách đặt cọc
DECLARE @VariantId BIGINT;
DECLARE variant_cur CURSOR LOCAL FAST_FORWARD FOR
    SELECT id FROM dbo.phien_ban_xe WHERE is_deleted = 0 AND dang_hoat_dong = 1;

OPEN variant_cur;
FETCH NEXT FROM variant_cur INTO @VariantId;

WHILE @@FETCH_STATUS = 0
BEGIN
    DECLARE @AvailVinCount INT;
    SELECT @AvailVinCount = COUNT(*)
    FROM dbo.xe_dinh_danh xdd
    INNER JOIN dbo.ton_kho_xe tk ON tk.id = xdd.ton_kho_id
    WHERE tk.phien_ban_id = @VariantId AND xdd.trang_thai = N'CO_SAN';

    DECLARE @Seq INT = 1;
    WHILE @AvailVinCount < 2
    BEGIN
        DECLARE @TonKhoId BIGINT = NULL;
        SELECT TOP 1 @TonKhoId = tk.id
        FROM dbo.ton_kho_xe tk
        WHERE tk.phien_ban_id = @VariantId
        ORDER BY (SELECT COUNT(*) FROM dbo.xe_dinh_danh x WHERE x.ton_kho_id = tk.id) ASC, tk.id ASC;

        IF @TonKhoId IS NULL BREAK;

        -- Định dạng VIN 17 ký tự: AH + 4 số Variant + 26S + 4 số TonKho + 4 số Seq (chỉ dùng A,H,S và 0-9 -> luôn thỏa CK_xdd_vin)
        DECLARE @Vin CHAR(17) =
            'AH'
            + RIGHT('0000' + CAST(@VariantId AS VARCHAR(10)), 4)
            + '26S'
            + RIGHT('0000' + CAST(@TonKhoId AS VARCHAR(10)), 4)
            + RIGHT('0000' + CAST(@Seq AS VARCHAR(10)), 4);

        WHILE EXISTS (SELECT 1 FROM dbo.xe_dinh_danh WHERE so_khung_vin = @Vin)
        BEGIN
            SET @Seq = @Seq + 1;
            SET @Vin =
                'AH'
                + RIGHT('0000' + CAST(@VariantId AS VARCHAR(10)), 4)
                + '26S'
                + RIGHT('0000' + CAST(@TonKhoId AS VARCHAR(10)), 4)
                + RIGHT('0000' + CAST(@Seq AS VARCHAR(10)), 4);
        END

        INSERT INTO dbo.xe_dinh_danh (ton_kho_id, so_khung_vin, trang_thai)
        VALUES (@TonKhoId, @Vin, N'CO_SAN');

        SET @AvailVinCount = @AvailVinCount + 1;
        SET @Seq = @Seq + 1;
    END

    -- 4. Bổ sung ít nhất 1 xe Demo lái thử SAN_SANG nếu phiên bản chưa có
    IF NOT EXISTS (
        SELECT 1 FROM dbo.xe_demo xd
        WHERE xd.phien_ban_id = @VariantId AND xd.dang_hoat_dong = 1 AND xd.trang_thai = N'SAN_SANG'
    )
    BEGIN
        DECLARE @DemoShowroomId BIGINT;
        SELECT TOP 1 @DemoShowroomId = id FROM dbo.showroom WHERE dang_hoat_dong = 1 ORDER BY id ASC;

        IF @DemoShowroomId IS NOT NULL
        BEGIN
            DECLARE @PlateNum INT = 100 + CAST(@VariantId AS INT);
            DECLARE @Plate NVARCHAR(20) = N'51K-' + RIGHT('000' + CAST(@PlateNum AS VARCHAR(10)), 3) + N'.' + RIGHT('00' + CAST((@VariantId % 99) AS VARCHAR(10)), 2);
            WHILE EXISTS (SELECT 1 FROM dbo.xe_demo WHERE bien_so = @Plate)
            BEGIN
                SET @PlateNum = @PlateNum + 1;
                SET @Plate = N'51K-' + RIGHT('000' + CAST(@PlateNum AS VARCHAR(10)), 3) + N'.88';
            END

            INSERT INTO dbo.xe_demo (showroom_id, phien_ban_id, bien_so, so_odo_hien_tai, trang_thai, dang_hoat_dong)
            VALUES (@DemoShowroomId, @VariantId, @Plate, 950, N'SAN_SANG', 1);
        END
    END

    FETCH NEXT FROM variant_cur INTO @VariantId;
END

CLOSE variant_cur;
DEALLOCATE variant_cur;
GO

-- 5. Kiểm tra kết quả sau khi bổ sung
SELECT
    pb.id AS phien_ban_id,
    dx.ten_dong_xe,
    pb.ten_phien_ban,
    pb.muc_tien_coc,
    COUNT(DISTINCT tk.id) AS so_dong_ton_kho,
    ISNULL(SUM(tk.so_luong_kha_dung), 0) AS tong_xe_kha_dung,
    (SELECT COUNT(*) FROM dbo.xe_dinh_danh x INNER JOIN dbo.ton_kho_xe t ON t.id = x.ton_kho_id WHERE t.phien_ban_id = pb.id AND x.trang_thai = N'CO_SAN') AS so_vin_san_sang,
    (SELECT COUNT(*) FROM dbo.xe_demo xd WHERE xd.phien_ban_id = pb.id AND xd.dang_hoat_dong = 1 AND xd.trang_thai = N'SAN_SANG') AS so_xe_demo_san_sang
FROM dbo.phien_ban_xe pb
LEFT JOIN dbo.dong_xe dx ON dx.id = pb.dong_xe_id
LEFT JOIN dbo.ton_kho_xe tk ON tk.phien_ban_id = pb.id
WHERE pb.is_deleted = 0 AND pb.dang_hoat_dong = 1
GROUP BY pb.id, dx.ten_dong_xe, pb.ten_phien_ban, pb.muc_tien_coc
ORDER BY pb.id ASC;
GO

-- =====================================================================
-- AutoHub SQL Server Migration: Chuẩn hóa Ca Hành Chính & Chấm Công Ca Trực
-- Dành cho cả Local và Server (Idempotent - chạy lại nhiều lần không lỗi)
-- =====================================================================

-- 1. Bổ sung 5 cột chấm công & trạng thái thực vào bảng lich_truc_nhan_vien
IF COL_LENGTH('dbo.lich_truc_nhan_vien', 'trang_thai') IS NULL
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD trang_thai NVARCHAR(30) NOT NULL CONSTRAINT DF_lich_truc_trang_thai DEFAULT 'CHUA_NHAN_CA';

IF COL_LENGTH('dbo.lich_truc_nhan_vien', 'gio_check_in') IS NULL
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD gio_check_in DATETIME2 NULL;

IF COL_LENGTH('dbo.lich_truc_nhan_vien', 'gio_check_out') IS NULL
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD gio_check_out DATETIME2 NULL;

IF COL_LENGTH('dbo.lich_truc_nhan_vien', 'so_phut_tre') IS NULL
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD so_phut_tre INT NOT NULL CONSTRAINT DF_lich_truc_so_phut_tre DEFAULT 0;

IF COL_LENGTH('dbo.lich_truc_nhan_vien', 'ghi_chu_ket_ca') IS NULL
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD ghi_chu_ket_ca NVARCHAR(500) NULL;
GO

-- 2. Khử trùng lặp nếu cùng 1 nhân viên có nhiều ca (CA_SANG + CA_CHIEU...) trong cùng 1 ngày
WITH CTE AS (
    SELECT id,
           ROW_NUMBER() OVER (PARTITION BY nhan_vien_id, ngay_truc ORDER BY id DESC) AS rn
    FROM dbo.lich_truc_nhan_vien
)
DELETE FROM CTE WHERE rn > 1;
GO

-- 3. Chuẩn hóa toàn bộ ca cũ (CA_SANG, CA_CHIEU, CA_TOI, CA_FULL) thành CA_HANH_CHINH
UPDATE dbo.lich_truc_nhan_vien
SET ca_truc = 'CA_HANH_CHINH'
WHERE ca_truc <> 'CA_HANH_CHINH';
GO

-- 4. Đồng bộ trạng thái dữ liệu cũ (ngày quá khứ -> HOAN_THANH, từ hôm nay trở đi -> CHUA_NHAN_CA)
UPDATE dbo.lich_truc_nhan_vien
SET trang_thai = CASE
    WHEN ngay_truc < CAST(SYSDATETIME() AT TIME ZONE 'SE Asia Standard Time' AS DATE) THEN 'HOAN_THANH'
    ELSE 'CHUA_NHAN_CA'
END
WHERE gio_check_in IS NULL;
GO

-- 5. Ràng buộc dữ liệu: chỉ chấp nhận CA_HANH_CHINH & mỗi nhân viên 1 ca / ngày
IF NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE name = 'CK_lich_truc_ca_hanh_chinh')
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD CONSTRAINT CK_lich_truc_ca_hanh_chinh CHECK (ca_truc = 'CA_HANH_CHINH');

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = 'UQ_lich_truc_nhan_vien_ngay' AND object_id = OBJECT_ID('dbo.lich_truc_nhan_vien'))
    ALTER TABLE dbo.lich_truc_nhan_vien
        ADD CONSTRAINT UQ_lich_truc_nhan_vien_ngay UNIQUE (nhan_vien_id, ngay_truc);
GO

-- 6. Xóa bảng biên bản bàn giao ca không còn sử dụng
DROP TABLE IF EXISTS dbo.bien_ban_ban_giao_ca;
GO

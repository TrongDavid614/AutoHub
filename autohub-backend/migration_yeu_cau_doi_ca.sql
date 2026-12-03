-- =====================================================================
-- AutoHub SQL Server Migration: Tạo bảng Yêu Cầu Đổi Ca Thực Tế (yeu_cau_doi_ca)
-- Dành cho cả Local và Server (Idempotent - chạy lại nhiều lần không lỗi)
-- Áp dụng chuẩn Ca Hành Chính (08:00 - 17:30)
-- =====================================================================

IF OBJECT_ID('dbo.yeu_cau_doi_ca', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.yeu_cau_doi_ca (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        ma_yeu_cau NVARCHAR(30) NOT NULL,
        showroom_id BIGINT NOT NULL,
        nguoi_yeu_cau_id BIGINT NOT NULL,
        lich_truc_hien_tai_id BIGINT NULL,
        ngay_hien_tai DATE NOT NULL,
        ca_hien_tai NVARCHAR(30) NOT NULL CONSTRAINT DF_doi_ca_ca_hien_tai DEFAULT 'CA_HANH_CHINH',
        nguoi_doi_id BIGINT NOT NULL,
        lich_truc_doi_id BIGINT NULL,
        ngay_doi DATE NOT NULL,
        ca_doi NVARCHAR(30) NOT NULL CONSTRAINT DF_doi_ca_ca_doi DEFAULT 'CA_HANH_CHINH',
        ly_do NVARCHAR(500) NOT NULL,
        trang_thai NVARCHAR(20) NOT NULL CONSTRAINT DF_doi_ca_trang_thai DEFAULT 'PENDING',
        nguoi_duyet_id BIGINT NULL,
        ngay_duyet DATETIME2 NULL,
        ngay_tao DATETIME2 NOT NULL CONSTRAINT DF_doi_ca_ngay_tao DEFAULT GETDATE(),

        CONSTRAINT UQ_yeu_cau_doi_ca_ma UNIQUE (ma_yeu_cau),
        CONSTRAINT CK_yeu_cau_doi_ca_trang_thai CHECK (trang_thai IN ('PENDING', 'APPROVED', 'REJECTED')),
        CONSTRAINT CK_yeu_cau_doi_ca_ca CHECK (ca_hien_tai = 'CA_HANH_CHINH' AND ca_doi = 'CA_HANH_CHINH'),
        CONSTRAINT FK_doi_ca_showroom FOREIGN KEY (showroom_id) REFERENCES dbo.showroom(id),
        CONSTRAINT FK_doi_ca_nguoi_yeu_cau FOREIGN KEY (nguoi_yeu_cau_id) REFERENCES dbo.nguoi_dung(id),
        CONSTRAINT FK_doi_ca_lich_hien_tai FOREIGN KEY (lich_truc_hien_tai_id) REFERENCES dbo.lich_truc_nhan_vien(id),
        CONSTRAINT FK_doi_ca_nguoi_doi FOREIGN KEY (nguoi_doi_id) REFERENCES dbo.nguoi_dung(id),
        CONSTRAINT FK_doi_ca_lich_doi FOREIGN KEY (lich_truc_doi_id) REFERENCES dbo.lich_truc_nhan_vien(id),
        CONSTRAINT FK_doi_ca_nguoi_duyet FOREIGN KEY (nguoi_duyet_id) REFERENCES dbo.nguoi_dung(id)
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = 'IX_yeu_cau_doi_ca_showroom_status'
      AND object_id = OBJECT_ID('dbo.yeu_cau_doi_ca')
)
BEGIN
    CREATE INDEX IX_yeu_cau_doi_ca_showroom_status
        ON dbo.yeu_cau_doi_ca (showroom_id, trang_thai, ngay_tao DESC);
END
GO

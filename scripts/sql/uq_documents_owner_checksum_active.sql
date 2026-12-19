-- Chạy riêng câu SELECT trước. Xử lý dữ liệu trùng cho đến khi không còn kết quả.
SELECT uploaded_by, checksum_sha256, count(*) FROM documents
WHERE status = 'ACTIVE' AND upload_status = 'UPLOADED'
GROUP BY 1, 2 HAVING count(*) > 1;

-- Chạy riêng ngoài transaction (autocommit). Xác nhận index hợp lệ trước khi triển khai code.
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS uq_documents_owner_checksum_active
ON documents (uploaded_by, checksum_sha256)
WHERE status = 'ACTIVE' AND upload_status = 'UPLOADED';

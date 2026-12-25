-- PostgreSQL 17. Run before deploying the new application, with invoice writers stopped.
BEGIN;
ALTER TABLE invoices
    ADD COLUMN IF NOT EXISTS invoice_fingerprint varchar(64),
    ADD COLUMN IF NOT EXISTS duplicate_of_invoice_id uuid;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'invoices'::regclass
                   AND conname = 'fk_invoices_duplicate_of') THEN
        ALTER TABLE invoices ADD CONSTRAINT fk_invoices_duplicate_of
            FOREIGN KEY (duplicate_of_invoice_id) REFERENCES invoices(id);
    END IF;
END $$;

-- Match InvoiceFingerprintService: normalized seller|amount (2 places)|reviewed date + original local time.
-- Do not change historical approval states, task records, raw JSON or existing hashes.
WITH source AS (
    SELECT i.id, i.invoice_date, i.total_amount,
           er.raw_json #>> '{data,fields,timestamp,value}' AS stamp,
           btrim(regexp_replace(
               replace(upper(regexp_replace(normalize(i.seller_name, NFD) COLLATE "C",
                   U&'[\0300-\036f]', '', 'g') COLLATE "und-x-icu"), 'Đ', 'D') COLLATE "C",
               U&'[\0009-\000d\0020\0085\00a0\1680\2000-\200a\2028\2029\202f\205f\3000]+', ' ', 'g')) AS seller
    FROM invoices i JOIN extraction_results er ON er.id = i.extraction_result_id
    WHERE i.invoice_fingerprint IS NULL AND i.seller_name IS NOT NULL
      AND i.invoice_date IS NOT NULL AND i.total_amount IS NOT NULL
      AND er.raw_json #>> '{data,fields,timestamp,status}' = 'found'
)
UPDATE invoices i
SET invoice_fingerprint = encode(sha256(convert_to(
    s.seller || '|' || s.total_amount::numeric(18,2)::text || '|' || to_char(s.invoice_date, 'YYYY-MM-DD')
    || 'T' || substring(s.stamp FROM 12 FOR 5) || coalesce(nullif(substring(s.stamp FROM 17 FOR 3), ''), ':00'),
    'UTF8')), 'hex')
FROM source s
WHERE s.id = i.id AND s.seller <> ''
  AND s.stamp ~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}[Tt]([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9](\.[0-9]{1,9})?)?$'
  AND pg_input_is_valid(s.stamp, 'timestamp');

CREATE INDEX IF NOT EXISTS idx_invoices_fingerprint ON invoices (invoice_fingerprint);
COMMIT;

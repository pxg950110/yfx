-- 放宽复核池原始事件外键约束：允许 low-confidence AI 全维抽取包
-- 在无原始事件上下文（如多模态批量导入 / 医生端手工粘贴病历）时进入人工复核。
-- raw_event_id 由 NOT NULL 改为可空；既有引用完整性不受影响。

ALTER TABLE clinical.enrichment_review_queue ALTER COLUMN raw_event_id DROP NOT NULL;

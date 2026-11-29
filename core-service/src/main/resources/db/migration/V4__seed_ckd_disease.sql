INSERT INTO clinical.disease_template (code, name, version, skill_key, screening_rules_json, status)
VALUES
('CKD', '慢性肾脏病', '1.0.0', 'disease-ckd', '{"icd10Prefixes":["N18"],"autoMetrics":[{"code":"egfr","lte":60.0},{"code":"uacr","gte":30.0}]}', 'ACTIVE');

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'egfr', '预估肾小球滤过率', 'mL/min/1.73m2', 90.0, NULL, 60.0, NULL, 30.0, NULL, '{"consecutiveLow":2,"windowDays":90}'
FROM clinical.disease_template WHERE code = 'CKD';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'uacr', '尿白蛋白/肌酐比值', 'mg/g', NULL, 30.0, NULL, 30.0, NULL, 300.0, '{"consecutiveHigh":2,"windowDays":90}'
FROM clinical.disease_template WHERE code = 'CKD';

INSERT INTO clinical.metric_code_mapping (source_system, external_code, external_name, standard_metric_code, source_unit, target_unit, conversion_factor)
VALUES
('HIS_LIS', 'EGFR', '预估肾小球滤过率', 'egfr', 'mL/min/1.73m2', 'mL/min/1.73m2', 1.0),
('HIS_LIS', 'UACR', '尿微量白蛋白肌酐比', 'uacr', 'mg/g', 'mg/g', 1.0);

INSERT INTO clinical.followup_plan_template (disease_id, plan_name, schedule_rules_json, check_items_json)
SELECT id, 'CKD慢性肾脏病常规随访方案', '{"quarterlyLab":["egfr","uacr"],"annualLab":["scr","bun"]}', '["肾功能监测(eGFR)","尿白蛋白肌酐比(UACR)","低盐优质低蛋白饮食宣教"]'
FROM clinical.disease_template WHERE code = 'CKD';

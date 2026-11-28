INSERT INTO clinical.disease_template (code, name, version, skill_key, screening_rules_json, status)
VALUES
('T2DM', '2型糖尿病', '1.0.0', 'disease-t2dm', '{"icd10Prefixes":["E11"],"autoMetrics":[{"code":"hba1c","gte":6.5},{"code":"fasting_glucose","gte":7.0}]}', 'ACTIVE'),
('HTN', '原发性高血压', '1.0.0', 'disease-htn', '{"icd10Prefixes":["I10"],"autoMetrics":[{"code":"sbp","gte":140},{"code":"dbp","gte":90}]}', 'ACTIVE');

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'fasting_glucose', '空腹血糖', 'mmol/L', 3.9, 6.1, 3.9, 7.0, 3.0, 16.7, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'postprandial_glucose', '餐后2小时血糖', 'mmol/L', 4.4, 7.8, 3.9, 10.0, 3.0, 16.7, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'hba1c', '糖化血红蛋白', '%', 4.0, 6.0, NULL, 7.0, NULL, 10.0, '{"consecutiveHigh":2,"windowDays":180}'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'sbp', '收缩压', 'mmHg', 90, 120, 90, 140, 80, 180, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'dbp', '舒张压', 'mmHg', 60, 80, 60, 90, 50, 110, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_definition (disease_id, code, name, unit, normal_min, normal_max, warn_low, warn_high, critical_low, critical_high, trend_rule_json)
SELECT id, 'heart_rate', '静息心率', 'bpm', 60, 100, 50, 100, 40, 130, '{"consecutiveHigh":3,"windowDays":7}'
FROM clinical.disease_template WHERE code = 'HTN';

INSERT INTO clinical.metric_code_mapping (source_system, external_code, external_name, standard_metric_code, source_unit, target_unit, conversion_factor)
VALUES
('HIS_LIS', 'FBG', '空腹血糖', 'fasting_glucose', 'mmol/L', 'mmol/L', 1.0),
('HIS_LIS', 'GLU0', '空腹静脉血糖(mg/dL)', 'fasting_glucose', 'mg/dL', 'mmol/L', 0.0555),
('HIS_LIS', 'PBG2H', '餐后2小时血糖', 'postprandial_glucose', 'mmol/L', 'mmol/L', 1.0),
('HIS_LIS', 'GHB', '糖化血红蛋白', 'hba1c', '%', '%', 1.0),
('HOME_DEVICE', 'BP_SYS', '家用血压计收缩压', 'sbp', 'mmHg', 'mmHg', 1.0),
('HOME_DEVICE', 'BP_DIA', '家用血压计舒张压', 'dbp', 'mmHg', 'mmHg', 1.0);

INSERT INTO clinical.followup_plan_template (disease_id, plan_name, schedule_rules_json, check_items_json)
SELECT id, 'T2DM常规居家随访方案', '{"dailyMetrics":["fasting_glucose"],"weeklyMetrics":["postprandial_glucose"],"quarterlyLab":["hba1c"]}', '["空腹血糖每日打卡","每3个月复查HbA1c"]'
FROM clinical.disease_template WHERE code = 'T2DM';

INSERT INTO clinical.followup_plan_template (disease_id, plan_name, schedule_rules_json, check_items_json)
SELECT id, 'HTN常规居家随访方案', '{"dailyMetrics":["sbp","dbp"],"weeklyMetrics":["heart_rate"],"quarterlyLab":[]}', '["早晚静息血压打卡","低盐饮食宣教"]'
FROM clinical.disease_template WHERE code = 'HTN';

/**
 * 自然语言生理指标解析器。
 * 支持患者在打卡、对话或随访场景中输入口语化文本（例如“今早空腹血糖 7.8”、“餐后血糖 9.6”、“血压 135/85”），
 * 自动提取标准指标代码、数值与单位。
 */

export interface ParsedMetricSecondary {
  metricCode: string;
  value: number;
  unit: string;
  label?: string;
}

export interface ParsedMetric {
  metricCode: string;
  value: number;
  unit: string;
  label?: string;
  diseaseCode?: string;
  secondary?: ParsedMetricSecondary;
}

/**
 * 解析患者自然语言描述中的生理指标。
 *
 * @param text 患者输入的自然语言文本
 * @returns 解析出的结构化生理指标，若未识别到有效指标则返回 null
 */
export function parseNaturalLanguageMetric(text: string): ParsedMetric | null {
  if (!text || typeof text !== "string") {
    return null;
  }

  const trimmed = text.trim();
  if (!trimmed) {
    return null;
  }

  // 1. 组合血压匹配 (例如: "血压 135/85", "135/85 mmHg", "高压135 低压85")
  const bpSlashRegex = /(?:血压|bp)?\D*?(\d{2,3})\s*[\/／]\s*(\d{2,3})\s*(?:mmHg)?/i;
  const bpDualRegex = /(?:高压|收缩压)\D*?(\d{2,3})\D*?(?:低压|舒张压)\D*?(\d{2,3})/i;
  const bpSlashMatch = trimmed.match(bpSlashRegex);
  const bpDualMatch = trimmed.match(bpDualRegex);

  if (bpDualMatch) {
    const sbp = Number(bpDualMatch[1]);
    const dbp = Number(bpDualMatch[2]);
    return {
      metricCode: "sbp",
      value: sbp,
      unit: "mmHg",
      label: "收缩压",
      diseaseCode: "HTN",
      secondary: {
        metricCode: "dbp",
        value: dbp,
        unit: "mmHg",
        label: "舒张压",
      },
    };
  }

  if (bpSlashMatch && (trimmed.includes("血压") || trimmed.includes("压") || trimmed.toLowerCase().includes("bp") || trimmed.includes("/"))) {
    const sbp = Number(bpSlashMatch[1]);
    const dbp = Number(bpSlashMatch[2]);
    if (sbp >= 50 && sbp <= 260 && dbp >= 30 && dbp <= 160) {
      return {
        metricCode: "sbp",
        value: sbp,
        unit: "mmHg",
        label: "收缩压",
        diseaseCode: "HTN",
        secondary: {
          metricCode: "dbp",
          value: dbp,
          unit: "mmHg",
          label: "舒张压",
        },
      };
    }
  }

  // 2. 单独收缩压 (高压)
  const sbpRegex = /(?:收缩压|高压|sbp)\D*?(\d{2,3})\s*(?:mmHg)?/i;
  const sbpMatch = trimmed.match(sbpRegex);
  if (sbpMatch) {
    return {
      metricCode: "sbp",
      value: Number(sbpMatch[1]),
      unit: "mmHg",
      label: "收缩压",
      diseaseCode: "HTN",
    };
  }

  // 3. 单独舒张压 (低压)
  const dbpRegex = /(?:舒张压|低压|dbp)\D*?(\d{2,3})\s*(?:mmHg)?/i;
  const dbpMatch = trimmed.match(dbpRegex);
  if (dbpMatch) {
    return {
      metricCode: "dbp",
      value: Number(dbpMatch[1]),
      unit: "mmHg",
      label: "舒张压",
      diseaseCode: "HTN",
    };
  }

  // 4. 餐后血糖 (餐后2小时血糖)
  const postprandialRegex = /(?:餐后(?:2小时)?(?:血糖)?|pbg(?:2h)?)\D*?(\d+(?:\.\d+)?)\s*(?:mmol\/[lL])?/i;
  const postprandialMatch = trimmed.match(postprandialRegex);
  if (postprandialMatch) {
    return {
      metricCode: "postprandial_glucose",
      value: Number(postprandialMatch[1]),
      unit: "mmol/L",
      label: "餐后2小时血糖",
      diseaseCode: "T2DM",
    };
  }

  // 5. 空腹血糖
  const fastingRegex = /(?:空腹(?:血糖)?|fbg)\D*?(\d+(?:\.\d+)?)\s*(?:mmol\/[lL])?/i;
  const fastingMatch = trimmed.match(fastingRegex);
  if (fastingMatch) {
    return {
      metricCode: "fasting_glucose",
      value: Number(fastingMatch[1]),
      unit: "mmol/L",
      label: "空腹血糖",
      diseaseCode: "T2DM",
    };
  }

  // 6. 糖化血红蛋白 (HbA1c)
  const hba1cRegex = /(?:糖化(?:血红蛋白)?|hba1c|ghb)\D*?(\d+(?:\.\d+)?)\s*%?/i;
  const hba1cMatch = trimmed.match(hba1cRegex);
  if (hba1cMatch) {
    return {
      metricCode: "hba1c",
      value: Number(hba1cMatch[1]),
      unit: "%",
      label: "糖化血红蛋白",
      diseaseCode: "T2DM",
    };
  }

  // 7. 静息心率 / 脉搏
  const hrRegex = /(?:静息心率|心率|脉搏|heart_rate|hr)\D*?(\d{2,3})\s*(?:bpm|次\/分)?/i;
  const hrMatch = trimmed.match(hrRegex);
  if (hrMatch) {
    return {
      metricCode: "heart_rate",
      value: Number(hrMatch[1]),
      unit: "bpm",
      label: "静息心率",
      diseaseCode: "HTN",
    };
  }

  // 8. 通用血糖 (未注明空腹或餐后，默认按空腹血糖处理)
  const generalGlucoseRegex = /(?:血糖)\D*?(\d+(?:\.\d+)?)\s*(?:mmol\/[lL])?/i;
  const generalGlucoseMatch = trimmed.match(generalGlucoseRegex);
  if (generalGlucoseMatch) {
    return {
      metricCode: "fasting_glucose",
      value: Number(generalGlucoseMatch[1]),
      unit: "mmol/L",
      label: "空腹血糖",
      diseaseCode: "T2DM",
    };
  }

  return null;
}

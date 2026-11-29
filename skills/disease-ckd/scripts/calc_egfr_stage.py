"""慢性肾脏病 (CKD) KDIGO eGFR 肾功能分期评估脚本。"""

import json
import sys


def compute_egfr_stage(egfr: float | None = None, values: list[float] | None = None) -> dict:
    """根据 KDIGO 临床指南标准评估 eGFR 肾功能分期。

    分期标准 (KDIGO 2012 / 2024)：
    - G1: eGFR >= 90.0 (正常或高)
    - G2: 60.0 <= eGFR < 90.0 (轻度降低)
    - G3a: 45.0 <= eGFR < 60.0 (轻至中度降低)
    - G3b: 30.0 <= eGFR < 45.0 (中至重度降低)
    - G4: 15.0 <= eGFR < 30.0 (重度降低)
    - G5: eGFR < 15.0 (肾衰竭)

    Args:
        egfr: 单次 eGFR 测定值 (mL/min/1.73m^2)。
        values: 多个 eGFR 读数序列，若提供则根据最新值评估分期并计算历史均值。

    Returns:
        包含 count, egfr, mean_egfr, stage, description, is_critical 字段的字典。
    """
    if egfr is None and (not values):
        return {
            "count": 0,
            "egfr": None,
            "mean_egfr": None,
            "stage": None,
            "description": None,
            "is_critical": False,
        }

    if values:
        valid_vals = [float(v) for v in values if v is not None]
        if not valid_vals:
            return {
                "count": 0,
                "egfr": None,
                "mean_egfr": None,
                "stage": None,
                "description": None,
                "is_critical": False,
            }
        eval_egfr = valid_vals[-1]
        mean_egfr = round(sum(valid_vals) / len(valid_vals), 2)
        count = len(valid_vals)
    else:
        eval_egfr = float(egfr)
        mean_egfr = eval_egfr
        count = 1

    if eval_egfr >= 90.0:
        stage = "G1"
        desc = "正常或高"
    elif eval_egfr >= 60.0:
        stage = "G2"
        desc = "轻度降低"
    elif eval_egfr >= 45.0:
        stage = "G3a"
        desc = "轻至中度降低"
    elif eval_egfr >= 30.0:
        stage = "G3b"
        desc = "中至重度降低"
    elif eval_egfr >= 15.0:
        stage = "G4"
        desc = "重度降低"
    else:
        stage = "G5"
        desc = "肾衰竭"

    is_critical = eval_egfr < 30.0

    return {
        "count": count,
        "egfr": round(eval_egfr, 2),
        "mean_egfr": mean_egfr,
        "stage": stage,
        "description": desc,
        "is_critical": is_critical,
    }


def classify_egfr_stage(egfr: float) -> str:
    """根据 eGFR 数值直接返回对应 KDIGO 分期标签 (G1~G5)。

    Args:
        egfr: eGFR 测定值 (mL/min/1.73m^2)。

    Returns:
        分期标签字符串 ('G1', 'G2', 'G3a', 'G3b', 'G4', 'G5')。
    """
    res = compute_egfr_stage(egfr=egfr)
    return str(res["stage"])


if __name__ == "__main__":
    if len(sys.argv) > 1:
        arg_val = sys.argv[1].strip()
        try:
            raw = json.loads(arg_val)
        except json.JSONDecodeError:
            raw = float(arg_val)

        if isinstance(raw, list):
            result = compute_egfr_stage(values=raw)
        elif isinstance(raw, dict):
            result = compute_egfr_stage(egfr=raw.get("egfr"), values=raw.get("values"))
        else:
            result = compute_egfr_stage(egfr=float(raw))
    else:
        result = compute_egfr_stage()

    print(json.dumps(result, ensure_ascii=False, allow_nan=False))

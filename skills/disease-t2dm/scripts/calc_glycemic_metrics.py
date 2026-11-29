import json
import math
import sys


def compute_glycemic_metrics(values: list[float], tir_low: float = 3.9, tir_high: float = 10.0) -> dict:
    """计算血糖控制指标（均值、标准差、变异系数CV%、目标范围时间TIR%）。"""
    if not values:
        return {"count": 0, "mean": None, "sd": None, "cv_pct": None, "tir_pct": None}
    n = len(values)
    mean = sum(values) / n
    variance = sum((v - mean) ** 2 for v in values) / max(1, n - 1) if n > 1 else 0.0
    sd = math.sqrt(variance)
    cv_pct = (sd / mean * 100.0) if mean > 0 else 0.0
    in_range = sum(1 for v in values if tir_low <= v <= tir_high)
    return {
        "count": n,
        "mean": round(mean, 2),
        "sd": round(sd, 2),
        "cv_pct": round(cv_pct, 2),
        "tir_pct": round(in_range / n * 100.0, 2),
    }


if __name__ == "__main__":
    nums = [float(x) for x in json.loads(sys.argv[1])]
    print(json.dumps(compute_glycemic_metrics(nums)))

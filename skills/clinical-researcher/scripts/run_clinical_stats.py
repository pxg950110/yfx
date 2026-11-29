import json
import math
import sys
import numpy as np
from scipy import stats


def _safe_float(val: float | None, round_digits: int = 4) -> float | None:
    """清理浮点数值，将 NaN 和 Inf 转换为 None，确保严格符合 JSON 规范。"""
    if val is None:
        return None
    try:
        f = float(val)
        if math.isnan(f) or math.isinf(f):
            return None
        return round(f, round_digits)
    except (TypeError, ValueError):
        return None


def _kaplan_meier(times: list[float], events: list[int]) -> list[dict]:
    """计算 Kaplan-Meier 生存率分布曲线阶梯数据。"""
    paired = sorted(zip(times, events), key=lambda x: x[0])
    n_at_risk = len(paired)
    surv = 1.0
    curve = [{"time": 0.0, "survival": 1.0, "at_risk": n_at_risk}]
    i = 0
    while i < len(paired):
        t = paired[i][0]
        d = 0
        c = 0
        while i < len(paired) and paired[i][0] == t:
            if paired[i][1] == 1:
                d += 1
            else:
                c += 1
            i += 1
        if d > 0 and n_at_risk > 0:
            surv *= (1.0 - d / n_at_risk)
            curve.append({"time": float(t), "survival": round(surv, 4), "at_risk": n_at_risk})
        n_at_risk -= (d + c)
    return curve


def compute_table1_and_survival(rows: list[dict], numeric_cols: list[str], group_col: str = "group_arm") -> dict:
    """计算科研基线 Table 1 描述性统计量（均值、标准差、中位数）、组间 Welch t 检验及 Kaplan-Meier 生存曲线。"""
    groups_map: dict[str, list[dict]] = {}
    for r in rows:
        g = str(r.get(group_col, "ALL"))
        groups_map.setdefault(g, []).append(r)

    groups_out: dict[str, dict] = {}
    for g, g_rows in groups_map.items():
        col_stats = {}
        for col in numeric_cols:
            vals = [float(r[col]) for r in g_rows if r.get(col) is not None]
            if vals:
                mean_val = float(np.mean(vals))
                sd_val = float(np.std(vals, ddof=1)) if len(vals) > 1 else 0.0
                median_val = float(np.median(vals))
                col_stats[col] = {
                    "n": len(vals),
                    "mean": _safe_float(mean_val, 3),
                    "sd": _safe_float(sd_val, 3),
                    "median": _safe_float(median_val, 3),
                }
        groups_out[g] = {"n": len(g_rows), "metrics": col_stats}

    comparisons = {}
    group_names = list(groups_map.keys())
    if len(group_names) == 2:
        g1, g2 = group_names[0], group_names[1]
        for col in numeric_cols:
            v1 = [float(r[col]) for r in groups_map[g1] if r.get(col) is not None]
            v2 = [float(r[col]) for r in groups_map[g2] if r.get(col) is not None]
            if len(v1) >= 2 and len(v2) >= 2:
                stat, p_val = stats.ttest_ind(v1, v2, equal_var=False)
                clean_stat = _safe_float(stat, 4)
                clean_pval = _safe_float(p_val, 6)
                comparisons[col] = {
                    "test": "welch_t",
                    "statistic": clean_stat,
                    "p_value": clean_pval,
                }

    km = {}
    for g, g_rows in groups_map.items():
        times = [float(r["time_days"]) for r in g_rows if r.get("time_days") is not None and r.get("event") is not None]
        events = [int(r["event"]) for r in g_rows if r.get("time_days") is not None and r.get("event") is not None]
        if times:
            km[g] = _kaplan_meier(times, events)

    return {"groups": groups_out, "comparisons": comparisons, "kaplan_meier": km}


if __name__ == "__main__":
    payload = json.loads(sys.argv[1])
    res = compute_table1_and_survival(payload["rows"], payload["numeric_cols"])
    print(json.dumps(res, allow_nan=False))

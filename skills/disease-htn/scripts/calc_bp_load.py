import json
import sys


def compute_bp_load(readings: list[dict[str, float]], sbp_limit: float = 140.0, dbp_limit: float = 90.0) -> dict:
    """计算血压负荷与达标率指标（均值收缩压/舒张压、超标血压负荷比例）。"""
    if not readings:
        return {"count": 0, "mean_sbp": None, "mean_dbp": None, "elevated_load_pct": None}
    n = len(readings)
    mean_sbp = sum(float(r["sbp"]) for r in readings) / n
    mean_dbp = sum(float(r["dbp"]) for r in readings) / n
    elevated = sum(1 for r in readings if float(r["sbp"]) >= sbp_limit or float(r["dbp"]) >= dbp_limit)
    return {
        "count": n,
        "mean_sbp": round(mean_sbp, 1),
        "mean_dbp": round(mean_dbp, 1),
        "elevated_load_pct": round(elevated / n * 100.0, 2),
    }


if __name__ == "__main__":
    data = json.loads(sys.argv[1])
    print(json.dumps(compute_bp_load(data)))

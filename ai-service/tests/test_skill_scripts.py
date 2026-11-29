import importlib.util
import json
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[2]


def _load_module(rel_path: str):
    spec = importlib.util.spec_from_file_location("mod", REPO_ROOT / rel_path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def test_glycemic_and_bp_and_research_stats_scripts():
    for skill in ("data-enricher", "disease-t2dm", "disease-htn", "knowledge-curator", "patient-companion", "clinical-researcher"):
        assert (REPO_ROOT / "skills" / skill / "SKILL.md").exists()

    gly = _load_module("skills/disease-t2dm/scripts/calc_glycemic_metrics.py")
    res = gly.compute_glycemic_metrics([5.5, 6.8, 9.2, 11.5])
    assert res["count"] == 4
    assert res["tir_pct"] == 75.0
    assert res["cv_pct"] > 0

    bp = _load_module("skills/disease-htn/scripts/calc_bp_load.py")
    bp_res = bp.compute_bp_load([{"sbp": 128, "dbp": 78}, {"sbp": 146, "dbp": 92}])
    assert bp_res["elevated_load_pct"] == 50.0

    stats_mod = _load_module("skills/clinical-researcher/scripts/run_clinical_stats.py")
    rows = [
        {"group_arm": "INT", "age": 55, "hba1c": 7.1, "event": 0, "time_days": 90},
        {"group_arm": "INT", "age": 58, "hba1c": 7.3, "event": 0, "time_days": 120},
        {"group_arm": "INT", "age": 60, "hba1c": 7.0, "event": 1, "time_days": 60},
        {"group_arm": "CTRL", "age": 61, "hba1c": 8.9, "event": 1, "time_days": 40},
        {"group_arm": "CTRL", "age": 63, "hba1c": 9.2, "event": 1, "time_days": 55},
        {"group_arm": "CTRL", "age": 59, "hba1c": 8.7, "event": 0, "time_days": 100},
    ]
    summary = stats_mod.compute_table1_and_survival(rows, numeric_cols=["age", "hba1c"])
    assert summary["groups"]["INT"]["n"] == 3
    assert summary["comparisons"]["hba1c"]["p_value"] < 0.05
    assert len(summary["kaplan_meier"]["INT"]) >= 1


def test_empty_inputs_and_docstrings():
    gly = _load_module("skills/disease-t2dm/scripts/calc_glycemic_metrics.py")
    empty_gly = gly.compute_glycemic_metrics([])
    assert empty_gly["count"] == 0
    assert empty_gly["mean"] is None
    assert gly.compute_glycemic_metrics.__doc__ is not None
    json.dumps(empty_gly, allow_nan=False)

    bp = _load_module("skills/disease-htn/scripts/calc_bp_load.py")
    empty_bp = bp.compute_bp_load([])
    assert empty_bp["count"] == 0
    assert empty_bp["mean_sbp"] is None
    assert bp.compute_bp_load.__doc__ is not None
    json.dumps(empty_bp, allow_nan=False)

    stats_mod = _load_module("skills/clinical-researcher/scripts/run_clinical_stats.py")
    empty_stats = stats_mod.compute_table1_and_survival([], [])
    assert empty_stats["groups"] == {}
    assert empty_stats["comparisons"] == {}
    assert empty_stats["kaplan_meier"] == {}
    assert stats_mod.compute_table1_and_survival.__doc__ is not None
    json.dumps(empty_stats, allow_nan=False)


def test_constant_group_nan_safety_and_strict_json():
    stats_mod = _load_module("skills/clinical-researcher/scripts/run_clinical_stats.py")
    rows = [
        {"group_arm": "GRP_A", "hba1c": 7.0, "time_days": 30, "event": 0},
        {"group_arm": "GRP_A", "hba1c": 7.0, "time_days": 60, "event": 1},
        {"group_arm": "GRP_B", "hba1c": 7.0, "time_days": 40, "event": 0},
        {"group_arm": "GRP_B", "hba1c": 7.0, "time_days": 80, "event": 1},
    ]
    summary = stats_mod.compute_table1_and_survival(rows, numeric_cols=["hba1c"])
    # Welch t-test on zero-variance identical samples produces NaN, which must be converted to None
    hba1c_comp = summary["comparisons"]["hba1c"]
    assert hba1c_comp["statistic"] is None
    assert hba1c_comp["p_value"] is None

    # Strict JSON serialization must succeed with allow_nan=False
    serialized = json.dumps(summary, allow_nan=False)
    parsed = json.loads(serialized)
    assert parsed["comparisons"]["hba1c"]["statistic"] is None
    assert parsed["comparisons"]["hba1c"]["p_value"] is None


def test_cli_execution():
    gly_path = REPO_ROOT / "skills" / "disease-t2dm" / "scripts" / "calc_glycemic_metrics.py"
    proc_gly = subprocess.run(
        [sys.executable, str(gly_path), "[5.0, 6.0, 7.0]"],
        capture_output=True,
        text=True,
        check=True,
    )
    res_gly = json.loads(proc_gly.stdout)
    assert res_gly["count"] == 3
    assert res_gly["mean"] == 6.0

    bp_path = REPO_ROOT / "skills" / "disease-htn" / "scripts" / "calc_bp_load.py"
    proc_bp = subprocess.run(
        [sys.executable, str(bp_path), json.dumps([{"sbp": 120, "dbp": 80}])],
        capture_output=True,
        text=True,
        check=True,
    )
    res_bp = json.loads(proc_bp.stdout)
    assert res_bp["count"] == 1
    assert res_bp["elevated_load_pct"] == 0.0

    stats_path = REPO_ROOT / "skills" / "clinical-researcher" / "scripts" / "run_clinical_stats.py"
    proc_stats = subprocess.run(
        [
            sys.executable,
            str(stats_path),
            json.dumps({
                "rows": [
                    {"group_arm": "A", "val": 1.0, "time_days": 10, "event": 1},
                    {"group_arm": "A", "val": 2.0, "time_days": 20, "event": 0},
                    {"group_arm": "B", "val": 3.0, "time_days": 15, "event": 1},
                    {"group_arm": "B", "val": 4.0, "time_days": 25, "event": 1},
                ],
                "numeric_cols": ["val"],
            }),
        ],
        capture_output=True,
        text=True,
        check=True,
    )
    res_stats = json.loads(proc_stats.stdout)
    assert "groups" in res_stats
    assert "comparisons" in res_stats

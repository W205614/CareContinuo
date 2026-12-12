import json
from decimal import Decimal

import pytest

from evals.report import estimate, write_report
from evals.scoring import load_cases, score


def candidate(quote, date):
    return {"kind": "REVISIT", "title": "门诊复诊", "instructions": "按原文复诊。", "dueDate": date,
            "references": [{"segmentId": 1, "quote": quote}]}


def test_evaluation_counts_wrong_dates_and_duplicate_candidates():
    cases = load_cases()
    assert len(cases) == 33 and sum(case["split"] == "holdout" for case in cases) == 8
    positive = next(case for case in cases if case["id"] == "r01")
    gold = candidate(positive["fragments"][0], "2099-12-05")
    assert score(positive, {"result": {"candidates": [gold], "conflicts": []}})["passed"]
    result = score(positive, {"result": {"candidates": [{**gold, "dueDate": "2099-12-06"}, gold], "conflicts": []}})
    assert (result["expected"], result["predicted"], result["correct"], result["passed"]) == (1, 2, 1, False)
    assert "WRONG_DATE" in score(positive, {"result": {"candidates": [{**gold, "dueDate": None}], "conflicts": []}})["issues"]


def test_evaluation_distinguishes_empty_from_error_and_checks_both_conflict_sources():
    cases = {case["id"]: case for case in load_cases()}
    assert score(cases["r14"], {"result": {"candidates": [], "conflicts": []}})["passed"]
    assert not score(cases["r14"], {"error": "MODEL_TIMEOUT"})["passed"]
    first, second = cases["r20"]["fragments"]
    conflict = {"reason": "两个有效记录的复诊日期不同", "references": [{"segmentId": 1, "quote": first}]}
    output = {"result": {"candidates": [], "conflicts": [conflict]}}
    assert score(cases["r20"], output)["criticalFailed"]
    conflict["references"].append({"segmentId": 2, "quote": second})
    assert score(cases["r20"], output)["passed"]


def test_estimated_cost_counts_reasoning_inside_output_and_preserves_unknown_usage():
    usage = {"inputTokens": 200, "cachedInputTokens": 50, "cacheWriteTokens": 20, "outputTokens": 100, "reasoningTokens": 55}
    assert estimate("gpt-6.2-sol", usage) == Decimal("0.001315")
    assert estimate("gpt-6.2-sol", {**usage, "cachedInputTokens": None}) is None
    assert estimate("unknown-model", usage) is None


@pytest.mark.parametrize(("arm", "accepted"), [("luna", False), ("release-sol", True)])
def test_complete_evaluation_requires_selected_current_model_to_pass(tmp_path, arm, accepted):
    cases = load_cases()
    failure = {"error": "MODEL_TIMEOUT"}
    rows = [
        {"arm": arm, "case": case["id"], "split": case["split"], "group": case["group"], "repeat": 1,
         **failure, "score": score(case, failure)}
        for case in cases
    ]

    assert write_report(tmp_path, cases, rows, [arm], 1, {}) is accepted
    summary = json.loads((tmp_path / "summary.json").read_text(encoding="utf-8"))
    assert summary["complete"]
    assert not summary["models"][arm]["qualityGate"]
    report = (tmp_path / "report.md").read_text(encoding="utf-8")
    acceptance = "历史对照" if accepted else "未通过"
    assert f"| {arm} | {acceptance} |" in report


def test_missing_a_distinct_plan_in_another_fragment_fails_the_case():
    case = next(c for c in load_cases() if c["id"] == "r25")
    partial = {"candidates": [candidate(case["fragments"][0], "2099-12-05")], "conflicts": []}
    scored = score(case, {"result": partial})
    assert scored["criticalFailed"] and scored["correct"] == 1 and scored["expected"] == 2

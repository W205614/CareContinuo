import argparse
from collections import Counter, defaultdict
from datetime import date
from decimal import Decimal
import json
import subprocess

from evals.report import RATE_SNAPSHOT, estimate

SQL = """
begin read only;
with jobs as (
    select j.* from agent_job j
    where j.created_at >= (:'since'::date::timestamp at time zone 'Asia/Shanghai')
      and j.created_at < (:'until'::date::timestamp at time zone 'Asia/Shanghai')
), attempts as (
    select j.status, coalesce(a.returned_model, a.requested_model, j.outcome->>'model', 'unknown') as model,
           a.result_code, a.input_tokens, a.output_tokens, a.cached_input_tokens, a.cache_write_tokens, a.reasoning_tokens
    from jobs j left join agent_model_attempt a on a.job_id = j.id
    where j.started_at is not null
      and (a.job_id is not null or j.failure_code is null or j.failure_code not in ('MODEL_KEY_UNAVAILABLE', 'SOURCE_TOO_LARGE'))
), candidate_decisions as (
    select coalesce(j.outcome->>'model', 'unknown') as model, coalesce(f.decision, 'UNDECIDED') as decision, count(*) as count
    from jobs j cross join lateral jsonb_array_elements(j.outcome->'candidates') with ordinality as item(candidate, ordinal)
    left join agent_candidate_feedback f on f.job_id = j.id and f.candidate_index = item.ordinal - 1
    where j.status = 'READY'
    group by model, decision
)
select json_build_object(
    'attempts', coalesce((select json_agg(a) from attempts a), '[]'::json),
    'candidateDecisions', coalesce((select json_agg(d order by d.model, d.decision) from candidate_decisions d), '[]'::json)
);
rollback;
"""

TOKEN_COLUMNS = {"inputTokens": "input_tokens", "outputTokens": "output_tokens", "cachedInputTokens": "cached_input_tokens",
                 "cacheWriteTokens": "cache_write_tokens", "reasoningTokens": "reasoning_tokens"}


def aggregate(data: dict) -> dict:
    groups = defaultdict(list)
    for attempt in data["attempts"]:
        groups[attempt["model"]].append(attempt)
    models = {}
    for model, rows in sorted(groups.items()):
        usage = [{key: row[column] for key, column in TOKEN_COLUMNS.items()} for row in rows if row["input_tokens"] is not None]
        cost = [value for entry in usage if (value := estimate(model, entry)) is not None]
        models[model] = {"jobs": len(rows), "usageKnown": len(usage), "costKnown": len(cost),
                         "knownCostUsd": str(sum(cost, Decimal(0))),
                         "tokens": {key: sum(item[key] or 0 for item in usage) for key in TOKEN_COLUMNS},
                         "jobStates": dict(Counter(row["status"] for row in rows)),
                         "recordedCallOutcomes": dict(Counter(row["result_code"] or "NO_ATTEMPT_RECORD" for row in rows))}
    return {"models": models, "candidateDecisions": data["candidateDecisions"]}


def cli():
    parser = argparse.ArgumentParser(description="按北京时间汇总 CareContinuo Agent 用量与候选决定")
    parser.add_argument("--container", required=True)
    parser.add_argument("--since", type=date.fromisoformat, required=True)
    parser.add_argument("--until", type=date.fromisoformat, required=True)
    args = parser.parse_args()
    if args.since >= args.until:
        parser.error("--until 必须晚于 --since")
    command = ["docker", "exec", "-i", args.container, "psql", "-XqAt", "-v", "ON_ERROR_STOP=1", "-U", "carecontinuo",
               "-d", "carecontinuo", "-v", f"since={args.since}", "-v", f"until={args.until}"]
    result = subprocess.run(command, input=SQL, capture_output=True, text=True, encoding="utf-8", check=True)
    data = aggregate(json.loads(result.stdout))
    print(json.dumps({"since": str(args.since), "untilExclusive": str(args.until), "priceDate": RATE_SNAPSHOT["asOf"],
                      **data}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    cli()

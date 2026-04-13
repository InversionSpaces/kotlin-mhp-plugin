"""Shared utilities for MHP analysis tools (no heavy dependencies)."""

import gzip
import hashlib
import json
from pathlib import Path


def load_json(path: Path):
    """Load JSON from a plain .json or compressed .json.gz file."""
    if path.suffix == ".gz":
        with gzip.open(path, "rt", encoding="utf-8") as f:
            return json.load(f)
    return json.loads(path.read_text())


def finding_hash(finding: dict) -> str:
    """Deterministic hash of the full finding dict for stable identity."""
    serialized = json.dumps(finding, sort_keys=True, ensure_ascii=True)
    return hashlib.sha256(serialized.encode()).hexdigest()[:16]


def matches_exclude_var(finding: dict, exclude_substrings: list[str]) -> bool:
    """True if the finding's variable accessPath contains any of the substrings."""
    access_path = finding.get("variable", {}).get("accessPath", "")
    return any(sub in access_path for sub in exclude_substrings)


def aggregate_summaries(results: list[dict]) -> dict[str, dict]:
    """Aggregate per-model summary stats across all result entries.

    Each result is expected to have a ``verdicts`` dict keyed by model name,
    where each value contains ``verdict``, ``tokensUsed``, etc.
    """
    combined: dict[str, dict] = {}
    for r in results:
        for model_name, entry in r.get("verdicts", {}).items():
            if model_name not in combined:
                combined[model_name] = {
                    "total": 0,
                    "truePositive": 0,
                    "falsePositive": 0,
                    "uncertain": 0,
                    "failed": 0,
                    "totalInputTokens": 0,
                    "totalOutputTokens": 0,
                }
            s = combined[model_name]
            s["total"] += 1
            v = entry.get("verdict", "")
            if v == "TRUE_POSITIVE":
                s["truePositive"] += 1
            elif v == "FALSE_POSITIVE":
                s["falsePositive"] += 1
            elif v == "UNCERTAIN":
                s["uncertain"] += 1
            elif v == "FAILED":
                s["failed"] += 1
            tokens = entry.get("tokensUsed", {})
            s["totalInputTokens"] += tokens.get("input", 0)
            s["totalOutputTokens"] += tokens.get("output", 0)
    return combined

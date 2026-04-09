#!/usr/bin/env python3
"""Present AI-verified MHP findings in a human-readable format."""

import argparse
import json
import sys
import textwrap
from collections import defaultdict
from pathlib import Path

from utils import aggregate_summaries, matches_exclude_var


# ---------------------------------------------------------------------------
# Data loading
# ---------------------------------------------------------------------------


def load_results(path: Path) -> tuple[list[dict], dict]:
    """Load the AI analysis JSON file. Returns (results, full_data)."""
    data = json.loads(path.read_text())
    if not isinstance(data, dict) or "results" not in data:
        print(f"error: {path}: expected object with 'results' key", file=sys.stderr)
        sys.exit(1)
    return data["results"], data


# ---------------------------------------------------------------------------
# Filtering
# ---------------------------------------------------------------------------


def filter_results(
    results: list[dict],
    models: list[str] | None,
    verdicts: list[str] | None,
    disagreements: bool,
) -> list[dict]:
    """Filter results by model verdict and/or disagreement."""
    filtered = results

    if models and verdicts:
        verdict_set = set(verdicts)
        filtered = [
            r
            for r in filtered
            if any(
                r.get("verdicts", {}).get(m, {}).get("verdict") in verdict_set
                for m in models
            )
        ]
    elif models:
        filtered = [
            r for r in filtered if any(m in r.get("verdicts", {}) for m in models)
        ]
    elif verdicts:
        verdict_set = set(verdicts)
        filtered = [
            r
            for r in filtered
            if any(
                v.get("verdict") in verdict_set for v in r.get("verdicts", {}).values()
            )
        ]

    if disagreements:
        filtered = [r for r in filtered if _has_disagreement(r)]

    return filtered


def _has_disagreement(result: dict) -> bool:
    """True if at least two models gave different verdicts."""
    verdict_values = {
        v.get("verdict")
        for v in result.get("verdicts", {}).values()
        if v.get("verdict")
    }
    return len(verdict_values) > 1


# ---------------------------------------------------------------------------
# Formatting
# ---------------------------------------------------------------------------


def _short_file(path: str) -> str:
    """Extract just the filename from a path."""
    return Path(path).name


def _format_trace(trace: list[dict]) -> str:
    """Render a trace as a compact file:line chain."""
    if not trace:
        return "(no trace)"
    parts = []
    for entry in trace:
        loc = entry.get("location", {})
        f = loc.get("file")
        line = loc.get("startLine")
        if f and line:
            parts.append(f"{_short_file(f)}:{line}")
    if not parts:
        return "(no trace)"
    return " -> ".join(parts)


def _format_location(loc: dict | None) -> str:
    """Format a location as file:startLine."""
    if not loc:
        return "?"
    f = loc.get("file", "?")
    line = loc.get("startLine", "?")
    return f"{_short_file(f)}:{line}"


def print_finding(
    result: dict,
    index: int,
    total: int,
    models: list[str] | None,
    verbose: bool,
) -> None:
    """Print a single finding."""
    finding = result.get("finding", {})
    var = finding.get("variable", {})
    var_name = var.get("accessPath", "?")
    fq_names = var.get("fqNames", [])
    first = finding.get("first", {})
    second = finding.get("second", {})

    print(f"[{index}/{total}] {var_name}")
    print(f"  Function: {result.get('fqName', '?')}")
    print(f"  Location: {_format_location(result.get('location'))}")

    fq_str = ", ".join(fq_names) if fq_names else "?"
    print(f"  Variable: {var_name} ({fq_str})")

    print(f"  First:  {_format_trace(first.get('trace', []))}")
    print(f"  Second: {_format_trace(second.get('trace', []))}")

    # Show verdicts -- either for selected models or all
    verdicts = result.get("verdicts", {})
    display_models = models if models else sorted(verdicts.keys())
    for model_name in display_models:
        entry = verdicts.get(model_name)
        if entry is None:
            print(f"  {model_name}: (no verdict)")
            continue
        verdict = entry.get("verdict", "?")
        confidence = entry.get("confidence", "?")
        print(f"  {model_name}: {verdict} ({confidence})")
        if verbose:
            reasoning = entry.get("reasoning", "")
            if reasoning:
                wrapped = textwrap.fill(
                    reasoning,
                    width=76,
                    initial_indent="    ",
                    subsequent_indent="    ",
                )
                print(wrapped)
    print()


# ---------------------------------------------------------------------------
# Grouping
# ---------------------------------------------------------------------------


def _result_file(result: dict) -> str:
    return result.get("location", {}).get("file", "?")


def _result_var(result: dict) -> str:
    return result.get("finding", {}).get("variable", {}).get("accessPath", "?")


def _result_line(result: dict) -> int:
    return result.get("location", {}).get("startLine", 0)


_IMPORTANCE_RANK: dict[tuple[str, str], int] = {
    ("TRUE_POSITIVE", "HIGH"): 0,
    ("TRUE_POSITIVE", "MEDIUM"): 1,
    ("TRUE_POSITIVE", "LOW"): 2,
    ("UNCERTAIN", "HIGH"): 3,
    ("UNCERTAIN", "MEDIUM"): 4,
    ("UNCERTAIN", "LOW"): 5,
    ("FALSE_POSITIVE", "HIGH"): 6,
    ("FALSE_POSITIVE", "MEDIUM"): 7,
    ("FALSE_POSITIVE", "LOW"): 8,
}
_IMPORTANCE_WORST = 9  # FAILED / missing / unknown


def _result_importance(result: dict, models: list[str] | None) -> int:
    """Return a numeric importance rank (lower = more important).

    When *models* is provided, uses the first model in the list that has a
    verdict for this finding.  Otherwise picks the best (lowest) rank across
    all models.
    """
    verdicts = result.get("verdicts", {})
    if not verdicts:
        return _IMPORTANCE_WORST

    if models:
        for m in models:
            entry = verdicts.get(m)
            if entry is not None:
                key = (entry.get("verdict", ""), entry.get("confidence", ""))
                return _IMPORTANCE_RANK.get(key, _IMPORTANCE_WORST)
        return _IMPORTANCE_WORST

    best = _IMPORTANCE_WORST
    for entry in verdicts.values():
        key = (entry.get("verdict", ""), entry.get("confidence", ""))
        best = min(best, _IMPORTANCE_RANK.get(key, _IMPORTANCE_WORST))
    return best


def group_results(
    results: list[dict],
    models: list[str] | None = None,
) -> list[tuple[str, list[tuple[str, list[dict]]]]]:
    """Group results by file, then by variable name.

    Within each variable group results are sorted by importance (most
    important first), then by startLine as tiebreaker.
    File groups are sorted alphabetically by short filename.
    Variable groups are sorted by the minimum startLine in the group.
    """
    by_file: dict[str, dict[str, list[dict]]] = defaultdict(lambda: defaultdict(list))
    for r in results:
        by_file[_result_file(r)][_result_var(r)].append(r)

    grouped: list[tuple[str, list[tuple[str, list[dict]]]]] = []
    for file_path in sorted(by_file, key=lambda p: Path(p).name.lower()):
        var_groups = by_file[file_path]
        sorted_vars: list[tuple[str, list[dict]]] = []
        for var_name in var_groups:
            items = sorted(
                var_groups[var_name],
                key=lambda r: (_result_importance(r, models), _result_line(r)),
            )
            sorted_vars.append((var_name, items))
        sorted_vars.sort(key=lambda pair: _result_line(pair[1][0]))
        grouped.append((file_path, sorted_vars))

    return grouped


def print_grouped_findings(
    results: list[dict],
    models: list[str] | None,
    verbose: bool,
) -> None:
    """Print findings grouped by file then by variable name."""
    grouped = group_results(results, models)
    total = len(results)
    seq = 0

    for file_path, var_groups in grouped:
        file_count = sum(len(items) for _, items in var_groups)
        short = _short_file(file_path)
        noun = "finding" if file_count == 1 else "findings"
        header = f"-- {short} ({file_count} {noun}) "
        print(header + "-" * max(0, 50 - len(header)))
        print()

        for var_name, items in var_groups:
            print(f"  > {var_name} ({len(items)})")
            print()
            for result in items:
                seq += 1
                print_finding(result, seq, total, models, verbose)


# ---------------------------------------------------------------------------
# Summary
# ---------------------------------------------------------------------------


def print_summary(results: list[dict]) -> None:
    """Print per-model summary table."""
    summary_by_model = aggregate_summaries(results)
    models = sorted(summary_by_model.keys())

    print("Verdict Summary")
    print("=" * 50)
    print(f"  Total findings: {len(results)}")
    print(f"  Models: {', '.join(models)}")

    for model_name in models:
        s = summary_by_model[model_name]
        print()
        print(f"  [{model_name}]")
        print(f"    Verified:        {s['total']}")
        print(f"    True positives:  {s['truePositive']}")
        print(f"    False positives: {s['falsePositive']}")
        print(f"    Uncertain:       {s['uncertain']}")
        print(f"    Failed:          {s['failed']}")


def _collect_var_stats(
    results: list[dict],
    models: list[str] | None,
) -> tuple[list[str], dict[str, dict[str, dict[str, int]]]]:
    """Collect per-variable, per-model verdict counts.

    Returns (model_names, stats) where stats maps
    variable_name -> model_name -> {TP, FP, UNC, FAIL, total}.
    """
    all_models: set[str] = set()
    raw: dict[str, dict[str, dict[str, int]]] = defaultdict(
        lambda: defaultdict(lambda: {"TP": 0, "FP": 0, "UNC": 0, "FAIL": 0, "total": 0})
    )

    for r in results:
        var = r.get("finding", {}).get("variable", {}).get("accessPath", "?")
        for model_name, entry in r.get("verdicts", {}).items():
            all_models.add(model_name)
            v = entry.get("verdict", "")
            bucket = raw[var][model_name]
            bucket["total"] += 1
            if v == "TRUE_POSITIVE":
                bucket["TP"] += 1
            elif v == "FALSE_POSITIVE":
                bucket["FP"] += 1
            elif v == "UNCERTAIN":
                bucket["UNC"] += 1
            elif v == "FAILED":
                bucket["FAIL"] += 1

    if models:
        display_models = [m for m in models if m in all_models]
    else:
        display_models = sorted(all_models)

    return display_models, raw


def print_stats_by_var(results: list[dict], models: list[str] | None) -> None:
    """Print per-variable verdict statistics table."""
    display_models, raw = _collect_var_stats(results, models)

    if not display_models:
        print("No model verdicts found.")
        return

    # Sort variables by total finding count (descending), then name
    var_totals: dict[str, int] = {}
    for var, by_model in raw.items():
        var_totals[var] = sum(
            by_model[m]["total"] for m in display_models if m in by_model
        )
    sorted_vars = sorted(var_totals, key=lambda v: (-var_totals[v], v))

    for model_name in display_models:
        # Compute column widths
        var_col_width = max(
            len("Variable"), max((len(v) for v in sorted_vars), default=0)
        )
        # Each stat column is 5 chars wide minimum
        col_w = 5

        title = f"Per-Variable Statistics ({model_name})"
        print(title)
        print("=" * len(title))
        print()

        header = (
            f"  {'Variable':<{var_col_width}}"
            f"  {'Total':>{col_w}}"
            f"  {'TP':>{col_w}}"
            f"  {'FP':>{col_w}}"
            f"  {'UNC':>{col_w}}"
            f"  {'FAIL':>{col_w}}"
        )
        print(header)
        print("  " + "-" * (len(header) - 2))

        totals = {"total": 0, "TP": 0, "FP": 0, "UNC": 0, "FAIL": 0}
        for var in sorted_vars:
            s = raw[var].get(
                model_name, {"TP": 0, "FP": 0, "UNC": 0, "FAIL": 0, "total": 0}
            )
            print(
                f"  {var:<{var_col_width}}"
                f"  {s['total']:>{col_w}}"
                f"  {s['TP']:>{col_w}}"
                f"  {s['FP']:>{col_w}}"
                f"  {s['UNC']:>{col_w}}"
                f"  {s['FAIL']:>{col_w}}"
            )
            for k in totals:
                totals[k] += s[k]

        print("  " + "-" * (len(header) - 2))
        print(
            f"  {'TOTAL':<{var_col_width}}"
            f"  {totals['total']:>{col_w}}"
            f"  {totals['TP']:>{col_w}}"
            f"  {totals['FP']:>{col_w}}"
            f"  {totals['UNC']:>{col_w}}"
            f"  {totals['FAIL']:>{col_w}}"
        )

        print()


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------

VERDICT_CHOICES = ["TRUE_POSITIVE", "FALSE_POSITIVE", "UNCERTAIN", "FAILED"]


def main():
    parser = argparse.ArgumentParser(
        description="Present AI-verified MHP findings in a human-readable format.",
    )
    parser.add_argument(
        "input_json",
        help="Path to the AI analysis JSON file (e.g. ai_analysis.json)",
    )
    parser.add_argument(
        "--model",
        action="append",
        metavar="MODEL",
        help="Filter/display findings for this model (can be repeated)",
    )
    parser.add_argument(
        "--verdict",
        action="append",
        metavar="STATUS",
        choices=VERDICT_CHOICES,
        help=f"Filter to findings with this verdict ({', '.join(VERDICT_CHOICES)}). Can be repeated.",
    )
    parser.add_argument(
        "--exclude-var",
        action="append",
        metavar="SUBSTRING",
        help="Exclude findings whose variable name contains SUBSTRING (can be repeated)",
    )
    parser.add_argument(
        "--disagreements",
        action="store_true",
        help="Show only findings where models disagree",
    )
    parser.add_argument(
        "--stats-by-var",
        action="store_true",
        help="Show per-variable verdict statistics table",
    )
    parser.add_argument(
        "-v",
        "--verbose",
        action="store_true",
        help="Show model reasoning for each finding",
    )
    args = parser.parse_args()

    input_path = Path(args.input_json)
    if not input_path.exists():
        print(f"error: {input_path} not found", file=sys.stderr)
        sys.exit(1)

    results, _ = load_results(input_path)
    if not results:
        print("No results found.")
        sys.exit(0)

    # Exclude findings by variable name substrings
    if args.exclude_var:
        before = len(results)
        results = [
            r
            for r in results
            if not matches_exclude_var(r.get("finding", {}), args.exclude_var)
        ]
        print(
            f"Excluded {before - len(results)}/{before} finding(s) "
            f"matching --exclude-var"
        )
        if not results:
            print("No findings remaining after --exclude-var filter.")
            sys.exit(0)

    if args.stats_by_var:
        filtered = filter_results(results, args.model, args.verdict, args.disagreements)
        print_stats_by_var(filtered, args.model)
        return

    has_filters = args.model or args.verdict or args.disagreements

    if has_filters:
        filtered = filter_results(results, args.model, args.verdict, args.disagreements)
        if not filtered:
            print("No findings match the specified filters.")
            sys.exit(0)
        print(f"{len(filtered)} finding(s) match filters\n")
        print_grouped_findings(filtered, args.model, args.verbose)
    else:
        print_summary(results)


if __name__ == "__main__":
    main()

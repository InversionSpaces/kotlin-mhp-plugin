#!/usr/bin/env python3
"""Aggregate basic statistics from MHP plugin JSON reports."""

import json
import sys
from pathlib import Path

REPORT_SUFFIX = Path("reports") / "mhp" / "report.json"
TOOL_NAME = "kotlin-mhp-plugin"


def find_reports(root: Path) -> list[Path]:
    return sorted(
        p for p in root.rglob("report.json")
        if p.parts[-3:-1] == ("reports", "mhp")
    )


def load_report(path: Path) -> dict | None:
    try:
        data = json.loads(path.read_text())
        if data.get("tool", {}).get("name") == TOOL_NAME:
            return data
    except (json.JSONDecodeError, OSError) as e:
        print(f"  warning: skipping {path}: {e}", file=sys.stderr)
    return None


def main():
    if len(sys.argv) != 2:
        print(f"usage: {sys.argv[0]} <directory>", file=sys.stderr)
        sys.exit(2)

    root = Path(sys.argv[1])
    if not root.is_dir():
        print(f"error: {root} is not a directory", file=sys.stderr)
        sys.exit(2)

    paths = find_reports(root)
    if not paths:
        print(f"No MHP reports found under {root}")
        sys.exit(1)

    total_analyzed = 0
    total_skipped = 0
    total_failed = 0
    total_findings = 0
    total_warnings = 0
    findings_by_rule: dict[str, int] = {}
    failures_by_key: dict[str, int] = {}
    warnings_by_key: dict[str, list[str]] = {}
    no_arg_details: dict[str, list[str]] = {}

    reports_loaded = 0
    for path in paths:
        print(f"Parsing report {path}...")

        data = load_report(path)
        if data is None:
            continue
        reports_loaded += 1

        summary = data.get("summary", {})
        total_analyzed += summary.get("functionsAnalyzed", 0)
        total_skipped += summary.get("functionsSkipped", 0)
        total_failed += summary.get("functionsFailed", 0)
        total_findings += summary.get("totalFindings", 0)
        total_warnings += summary.get("totalWarnings", 0)

        for finding in data.get("findings", []):
            rule = finding.get("ruleId", "UNKNOWN")
            findings_by_rule[rule] = findings_by_rule.get(rule, 0) + 1

        for warning in data.get("warnings", []):
            key = warning.get("key", "UNKNOWN")
            fq = warning.get("functionFqName", "")
            detail = warning.get("detail", "")
            label = f"{detail} in {fq}" if fq else detail
            warnings_by_key.setdefault(key, []).append(label)

        for fq_name, info in data.get("functions", {}).items():
            if info.get("status") == "failed":
                key = info.get("errorKey", "unknown")
                failures_by_key[key] = failures_by_key.get(key, 0) + 1
                if key == "NO_ARGUMENT_VALUE":
                    detail = info.get("errorDetail") or ""
                    no_arg_details.setdefault(detail, []).append(fq_name)

    if reports_loaded == 0:
        print(f"No valid MHP reports found under {root}")
        sys.exit(1)

    print("MHP Report Analysis")
    print("=" * 40)
    print(f"Reports found: {reports_loaded}")
    print()
    print("Summary")
    print("-" * 40)
    print(f"  Functions analyzed:  {total_analyzed}")
    print(f"  Functions skipped:   {total_skipped}")
    print(f"  Functions failed:    {total_failed}")
    print(f"  Total findings:      {total_findings}")
    print(f"  Total warnings:      {total_warnings}")

    if findings_by_rule:
        print()
        print("Findings by rule")
        print("-" * 40)
        for rule, count in sorted(findings_by_rule.items(), key=lambda x: -x[1]):
            print(f"  {rule}: {count}")

    if failures_by_key:
        print()
        print("Failures by error key")
        print("-" * 40)
        for key, count in sorted(failures_by_key.items(), key=lambda x: -x[1]):
            print(f"  {key}: {count}")

    if warnings_by_key:
        print()
        print("Warnings by key")
        print("-" * 40)
        for key, details in sorted(warnings_by_key.items(), key=lambda x: -len(x[1])):
            print(f"  {key} ({len(details)}):")
            top = sorted(set(details))[:100]
            for d in top:
                print(f"    {d}")

    if no_arg_details:
        print()
        print("NO_ARGUMENT_VALUE details")
        print("-" * 40)
        top = sorted(no_arg_details.items(), key=lambda x: -len(x[1]))[:100]
        for detail, fq_names in top:
            print(f"  {detail} ({len(fq_names)}):")
            for fq in sorted(fq_names):
                print(f"    {fq}")


if __name__ == "__main__":
    main()

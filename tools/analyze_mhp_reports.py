#!/usr/bin/env python3
"""Aggregate basic statistics from MHP plugin JSON reports."""

import json
import random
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
    total_warnings_test = 0
    total_warnings_nontest = 0
    findings_by_rule: dict[str, int] = {}
    failures_by_key: dict[str, int] = {}
    warnings_by_key: dict[str, list[tuple[str, str]]] = {}
    unhandled_expression_classes: dict[str, int] = {}
    unhandled_statement_classes: dict[str, int] = {}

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
            warnings_by_key.setdefault(key, []).append((fq, label))
            if "test" in fq.lower():
                total_warnings_test += 1
            else:
                total_warnings_nontest += 1

            if key == "UNHANDLED_EXPRESSION":
                cls = detail.removeprefix("expression: ") if detail.startswith("expression: ") else detail
                unhandled_expression_classes[cls] = unhandled_expression_classes.get(cls, 0) + 1
            elif key == "UNHANDLED_STATEMENT":
                cls = detail.removeprefix("statement: ") if detail.startswith("statement: ") else detail
                unhandled_statement_classes[cls] = unhandled_statement_classes.get(cls, 0) + 1

        for fq_name, info in data.get("functions", {}).items():
            if info.get("status") == "failed":
                key = info.get("errorKey", "unknown")
                failures_by_key[key] = failures_by_key.get(key, 0) + 1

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
    print(f"    (test functions):  {total_warnings_test}")
    print(f"    (non-test):        {total_warnings_nontest}")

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
        for key, entries in sorted(warnings_by_key.items(), key=lambda x: -len(x[1])):
            print(f"  {key} ({len(entries)}):")
            non_test = [label for fq, label in entries if "test" not in fq.lower()]
            unique = list(set(non_test))
            top = random.sample(unique, min(10, len(unique)))
            for d in top:
                print(f"    {d}")

    if unhandled_expression_classes:
        print()
        print("Unhandled expressions by class")
        print("-" * 40)
        for cls, count in sorted(unhandled_expression_classes.items(), key=lambda x: -x[1]):
            print(f"  {cls}: {count}")

    if unhandled_statement_classes:
        print()
        print("Unhandled statements by class")
        print("-" * 40)
        for cls, count in sorted(unhandled_statement_classes.items(), key=lambda x: -x[1]):
            print(f"  {cls}: {count}")

if __name__ == "__main__":
    main()

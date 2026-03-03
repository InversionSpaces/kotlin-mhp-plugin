#!/usr/bin/env python3
"""Aggregate basic statistics from MHP plugin JSON reports."""

import argparse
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


def show_function_info(paths: list[Path], fun_name: str) -> None:
    found = False
    for path in paths:
        data = load_report(path)
        if data is None:
            continue

        functions = data.get("functions", {})
        matches = {fq: info for fq, info in functions.items() if fun_name in fq}
        if not matches:
            continue

        findings = data.get("findings", [])
        warnings = data.get("warnings", [])

        for fq, info in sorted(matches.items()):
            found = True
            print(f"Function: {fq}")
            print(f"  Report: {path}")
            print(f"  Status: {info.get('status', 'unknown')}")

            if info.get("status") == "skipped" and info.get("skipReason"):
                print(f"  Skip reason: {info['skipReason']}")

            if info.get("status") == "failed":
                if info.get("errorKey"):
                    print(f"  Error key: {info['errorKey']}")
                if info.get("errorDetail"):
                    print(f"  Error detail: {info['errorDetail']}")

            access_tree = info.get("accessTree")
            if access_tree:
                print("  Access tree:")
                for line in access_tree.splitlines():
                    print(f"    {line}")

            fn_findings = [f for f in findings if f.get("functionFqName") == fq]
            if fn_findings:
                print(f"  Findings ({len(fn_findings)}):")
                for f in fn_findings:
                    var = f.get("variable", {})
                    var_name = var.get("name", "?")
                    rule = f.get("ruleId", "?")
                    first_loc = f.get("first", {}).get("location", {})
                    second_loc = f.get("second", {}).get("location", {})
                    first_str = f"{first_loc.get('file', '?')}:{first_loc.get('startLine', '?')}"
                    second_str = f"{second_loc.get('file', '?')}:{second_loc.get('startLine', '?')}"
                    print(f"    {rule}: {var_name} at {first_str} vs {second_str}")

            fn_warnings = [w for w in warnings if w.get("functionFqName") == fq]
            if fn_warnings:
                print(f"  Warnings ({len(fn_warnings)}):")
                for w in fn_warnings:
                    print(f"    {w.get('key', '?')}: {w.get('detail', '')}")

            print()

    if not found:
        print(f"No functions matching '{fun_name}' found in any report.")
        sys.exit(1)


def show_races(paths: list[Path]) -> None:
    total = 0
    for path in paths:
        data = load_report(path)
        if data is None:
            continue

        for finding in data.get("findings", []):
            total += 1
            var_name = finding.get("variable", {}).get("name", "?")
            func = finding.get("functionFqName", "?")
            first = finding.get("first", {})
            second = finding.get("second", {})
            first_loc = first.get("location", {})
            second_loc = second.get("location", {})
            first_link = f"{first_loc.get('file', '?')}:{first_loc.get('startLine', '?')}:{first_loc.get('startColumn', '?')}"
            second_link = f"{second_loc.get('file', '?')}:{second_loc.get('startLine', '?')}:{second_loc.get('startColumn', '?')}"

            print(f"{first_link}: POSSIBLE_DATA_RACE on '{var_name}' in {func}")
            print(f"  first:  {first_link} — {first.get('message', '')}")
            print(f"  second: {second_link} — {second.get('message', '')}")
            print()

    if total == 0:
        print("No data races found in any report.")
    else:
        print(f"Total: {total} data race(s) found.")


def show_aggregate_stats(paths: list[Path]) -> None:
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
        print(f"No valid MHP reports found under {paths[0].parent}")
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


def main():
    parser = argparse.ArgumentParser(
        description="Aggregate statistics from MHP plugin JSON reports.",
    )
    parser.add_argument("directory", help="Root directory to search for reports")
    parser.add_argument(
        "-s", "--show-function", metavar="FUN_NAME",
        help="Show info for functions whose fqName contains FUN_NAME",
    )
    parser.add_argument(
        "-r", "--races", action="store_true",
        help="List all detected data races with source links",
    )
    args = parser.parse_args()

    root = Path(args.directory)
    if not root.is_dir():
        print(f"error: {root} is not a directory", file=sys.stderr)
        sys.exit(2)

    paths = find_reports(root)
    if not paths:
        print(f"No MHP reports found under {root}")
        sys.exit(1)

    if args.show_function:
        show_function_info(paths, args.show_function)
    elif args.races:
        show_races(paths)
    else:
        show_aggregate_stats(paths)


if __name__ == "__main__":
    main()

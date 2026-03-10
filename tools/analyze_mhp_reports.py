#!/usr/bin/env python3
"""Aggregate basic statistics from MHP plugin JSON reports."""

import argparse
import json
import random
import sys
from pathlib import Path

TOOL_NAME = "kotlin-mhp-plugin"


def find_reports(root: Path) -> list[Path]:
    return sorted(
        p
        for p in root.rglob("*.json")
        if len(p.parts) >= 3 and p.parts[-3:-1] == ("reports", "mhp")
    )


def load_report(path: Path) -> dict:
    data = json.loads(path.read_text())
    tool_name = data.get("tool", {}).get("name")
    if tool_name != TOOL_NAME:
        print(
            f"error: {path}: unexpected tool name '{tool_name}', expected '{TOOL_NAME}'",
            file=sys.stderr,
        )
        sys.exit(1)
    return data


def load_all_reports(paths: list[Path]) -> list[tuple[Path, dict]]:
    reports = [(path, load_report(path)) for path in paths]

    print("Reports:")
    for path, _ in reports:
        print(f"  {path}")

    versions = {data.get("tool", {}).get("version", "unknown") for _, data in reports}
    if len(versions) > 1:
        print("error: plugin version mismatch across reports:", file=sys.stderr)
        for path, data in reports:
            version = data.get("tool", {}).get("version", "unknown")
            print(f"  {path}: {version}", file=sys.stderr)
        sys.exit(1)

    version = versions.pop()
    print(f"Loaded {len(reports)} report(s), plugin version: {version}")

    return reports


def show_function_info(reports: list[tuple[Path, dict]], fun_name: str) -> None:
    found = False
    for path, data in reports:
        functions = data.get("functions", [])
        matches = [info for info in functions if fun_name in info.get("fqName", "")]
        if not matches:
            continue

        for info in sorted(matches, key=lambda i: i.get("fqName", "")):
            found = True
            fq = info.get("fqName", "?")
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

            fn_findings = info.get("findings", [])
            if fn_findings:
                print(f"  Findings ({len(fn_findings)}):")
                for f in fn_findings:
                    var = f.get("variable", {})
                    var_name = var.get("accessPath", "?")
                    rule = f.get("ruleId", "?")
                    first_loc = f.get("first", {}).get("location", {})
                    second_loc = f.get("second", {}).get("location", {})
                    first_str = _format_link(first_loc)
                    second_str = _format_link(second_loc)
                    print(f"    {rule}: {var_name} at {first_str} vs {second_str}")

            print()

    if not found:
        print(f"No functions matching '{fun_name}' found in any report.")
        sys.exit(1)


def _format_link(loc: dict) -> str:
    start = f"{loc.get('startLine', '?')}:{loc.get('startColumn', '?')}"
    end = f"{loc.get('endLine', '?')}:{loc.get('endColumn', '?')}"
    return f"{loc.get('file', '?')}:{start}-{end}"


def _print_trace(trace: list[dict], indent: str = "    ") -> None:
    if not trace:
        return
    print(f"{indent}trace:")
    for entry in trace:
        loc = entry.get("location")
        if loc:
            link = _format_link(loc)
            print(f"{indent}  {link}")
        else:
            desc = entry.get("description", "?")
            print(f"{indent}  {desc}")


def show_races(reports: list[tuple[Path, dict]]) -> None:
    total = 0
    for path, data in reports:
        for func_info in data.get("functions", []):
            for finding in func_info.get("findings", []):
                total += 1
                var_name = finding.get("variable", {}).get("accessPath", "?")
                first = finding.get("first", {})
                second = finding.get("second", {})
                first_loc = first.get("location", {})
                second_loc = second.get("location", {})
                first_link = _format_link(first_loc)
                second_link = _format_link(second_loc)

                print(f"{first_link}: POSSIBLE_DATA_RACE on '{var_name}'")
                print(f"  first:  {first_link} — {first.get('message', '')}")
                _print_trace(first.get("trace", []))
                print(f"  second: {second_link} — {second.get('message', '')}")
                _print_trace(second.get("trace", []))
                print()

    if total == 0:
        print("No data races found in any report.")
    else:
        print(f"Total: {total} data race(s) found.")


def show_aggregate_stats(reports: list[tuple[Path, dict]]) -> None:
    total_analyzed = 0
    total_skipped = 0
    total_failed = 0
    total_findings = 0
    total_warnings = 0
    findings_by_rule: dict[str, int] = {}
    failures_by_key: dict[str, int] = {}
    warnings_by_key: dict[str, list[str]] = {}
    unhandled_expression_classes: dict[str, int] = {}
    unhandled_statement_classes: dict[str, int] = {}

    for path, data in reports:
        summary = data.get("summary", {})
        total_analyzed += summary.get("functionsAnalyzed", 0)
        total_skipped += summary.get("functionsSkipped", 0)
        total_failed += summary.get("functionsFailed", 0)
        total_findings += summary.get("totalFindings", 0)
        total_warnings += summary.get("totalWarnings", 0)

        for func_info in data.get("functions", []):
            for finding in func_info.get("findings", []):
                rule = finding.get("ruleId", "UNKNOWN")
                findings_by_rule[rule] = findings_by_rule.get(rule, 0) + 1

        for warning in data.get("warnings", []):
            key = warning.get("key", "UNKNOWN")
            detail = warning.get("detail", "")
            warnings_by_key.setdefault(key, []).append(detail)

            if key == "UNHANDLED_EXPRESSION":
                cls = (
                    detail.removeprefix("expression: ")
                    if detail.startswith("expression: ")
                    else detail
                )
                unhandled_expression_classes[cls] = (
                    unhandled_expression_classes.get(cls, 0) + 1
                )
            elif key == "UNHANDLED_STATEMENT":
                cls = (
                    detail.removeprefix("statement: ")
                    if detail.startswith("statement: ")
                    else detail
                )
                unhandled_statement_classes[cls] = (
                    unhandled_statement_classes.get(cls, 0) + 1
                )

        for func_info in data.get("functions", []):
            if func_info.get("status") == "failed":
                key = func_info.get("errorKey", "unknown")
                failures_by_key[key] = failures_by_key.get(key, 0) + 1

    print()
    print("MHP Report Analysis")
    print("=" * 40)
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
            unique = list(set(details))
            top = random.sample(unique, min(10, len(unique)))
            for d in top:
                print(f"    {d}")

    if unhandled_expression_classes:
        print()
        print("Unhandled expressions by class")
        print("-" * 40)
        for cls, count in sorted(
            unhandled_expression_classes.items(), key=lambda x: -x[1]
        ):
            print(f"  {cls}: {count}")

    if unhandled_statement_classes:
        print()
        print("Unhandled statements by class")
        print("-" * 40)
        for cls, count in sorted(
            unhandled_statement_classes.items(), key=lambda x: -x[1]
        ):
            print(f"  {cls}: {count}")


def main():
    parser = argparse.ArgumentParser(
        description="Aggregate statistics from MHP plugin JSON reports.",
    )
    parser.add_argument("directory", help="Root directory to search for reports")
    parser.add_argument(
        "-s",
        "--show-function",
        metavar="FUN_NAME",
        help="Show info for functions whose fqName contains FUN_NAME",
    )
    parser.add_argument(
        "-r",
        "--races",
        action="store_true",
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

    reports = load_all_reports(paths)

    if args.show_function:
        show_function_info(reports, args.show_function)
    elif args.races:
        show_races(reports)
    else:
        show_aggregate_stats(reports)


if __name__ == "__main__":
    main()

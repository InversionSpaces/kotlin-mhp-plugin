#!/usr/bin/env python3
"""Aggregate basic statistics from MHP plugin JSON reports."""

import argparse
import json
import logging
import random
import sys
from dataclasses import dataclass
from pathlib import Path

from utils import finding_hash

TOOL_NAME = "kotlin-mhp-plugin"

logger = logging.getLogger(__name__)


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


@dataclass
class MergedReport:
    path: Path
    data: dict
    source_count: int


def _location_key(loc: dict | None) -> tuple | None:
    if loc is None:
        return None
    return (
        loc.get("file"),
        loc.get("startLine"),
        loc.get("startColumn"),
        loc.get("endLine"),
        loc.get("endColumn"),
    )


def merge_reports(
    reports: list[tuple[Path, dict]],
) -> list[MergedReport]:
    # Group reports by parent directory
    groups: dict[Path, list[tuple[Path, dict]]] = {}
    for path, data in reports:
        parent = path.parent
        groups.setdefault(parent, []).append((path, data))

    result: list[MergedReport] = []
    for parent, group in groups.items():
        if len(group) == 1:
            path, data = group[0]
            result.append(MergedReport(path=path, data=data, source_count=1))
            continue

        # Validate version/tool/timestamp consistency within the group
        versions = {d.get("tool", {}).get("version") for _, d in group}
        tool_names = {d.get("tool", {}).get("name") for _, d in group}

        if len(versions) > 1:
            logger.error(
                "version mismatch in %s: %s",
                parent,
                versions,
            )
        if len(tool_names) > 1:
            logger.error(
                "tool name mismatch in %s: %s",
                parent,
                tool_names,
            )
        # Deduplicate FunctionInfo by (fqName, location_key)
        seen_functions: dict[tuple, dict] = {}
        dedup_func_count = 0
        for _, data in group:
            for func_info in data.get("functions", []):
                fq_name = func_info.get("fqName", "")
                loc = func_info.get("location")
                if loc is None:
                    logger.warning(
                        "function '%s' in %s has no location info",
                        fq_name,
                        parent,
                    )
                key = (fq_name, _location_key(loc))
                if key in seen_functions:
                    dedup_func_count += 1
                    existing = seen_functions[key]
                    if len(existing.get("findings", [])) != len(
                        func_info.get("findings", [])
                    ):
                        logger.error(
                            "function '%s' at %s has conflicting findings counts: "
                            "%d vs %d",
                            fq_name,
                            _location_key(loc),
                            len(existing.get("findings", [])),
                            len(func_info.get("findings", [])),
                        )
                else:
                    seen_functions[key] = func_info

        merged_functions = list(seen_functions.values())

        # Deduplicate warnings by (key, detail)
        seen_warnings: dict[tuple[str, str], dict] = {}
        dedup_warn_count = 0
        for _, data in group:
            for warning in data.get("warnings", []):
                wkey = (warning.get("key", ""), warning.get("detail", ""))
                if wkey in seen_warnings:
                    dedup_warn_count += 1
                else:
                    seen_warnings[wkey] = warning

        merged_warnings = list(seen_warnings.values())

        # Recompute summary
        func_analyzed = sum(
            1 for f in merged_functions if f.get("status") == "analyzed"
        )
        func_skipped = sum(1 for f in merged_functions if f.get("status") == "skipped")
        func_failed = sum(1 for f in merged_functions if f.get("status") == "failed")
        total_findings = sum(len(f.get("findings", [])) for f in merged_functions)
        merged_summary = {
            "totalFindings": total_findings,
            "totalWarnings": len(merged_warnings),
            "functionsAnalyzed": func_analyzed,
            "functionsSkipped": func_skipped,
            "functionsFailed": func_failed,
        }

        # Build merged report using the first report as the base
        _, base_data = group[0]
        merged_data = {
            "version": base_data.get("version"),
            "tool": base_data.get("tool"),
            "analysisTimestamp": base_data.get("analysisTimestamp"),
            "functions": merged_functions,
            "warnings": merged_warnings,
            "summary": merged_summary,
        }

        source_count = len(group)
        logger.info(
            "merged %d reports in %s: %d functions deduplicated, "
            "%d warnings deduplicated",
            source_count,
            parent,
            dedup_func_count,
            dedup_warn_count,
        )

        result.append(
            MergedReport(path=parent, data=merged_data, source_count=source_count)
        )

    _check_duplicate_findings(result)
    return result


def _check_duplicate_findings(reports: list[MergedReport]) -> None:
    """Fail if any function has exact duplicate findings."""
    for report in reports:
        for func_info in report.data.get("functions", []):
            findings = func_info.get("findings", [])
            if len(findings) <= 1:
                continue
            seen_hashes: set[str] = set()
            for finding in findings:
                h = finding_hash(finding)
                if h in seen_hashes:
                    fq_name = func_info.get("fqName", "?")
                    print(
                        f"error: duplicate finding in function '{fq_name}':",
                        file=sys.stderr,
                    )
                    print(json.dumps(finding, indent=2), file=sys.stderr)
                    sys.exit(1)
                seen_hashes.add(h)


def show_function_info(reports: list[MergedReport], fun_name: str) -> None:
    found = False
    for report in reports:
        functions = report.data.get("functions", [])
        matches = [info for info in functions if fun_name in info.get("fqName", "")]
        if not matches:
            continue

        for info in sorted(matches, key=lambda i: i.get("fqName", "")):
            found = True
            fq = info.get("fqName", "?")
            print(f"Function: {fq}")
            print(f"  Report: {report.path}")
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
    end = f"{loc.get('endLine', '?')}.{loc.get('endColumn', '?')}"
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


def show_races(reports: list[MergedReport]) -> None:
    total = 0
    for report in reports:
        for func_info in report.data.get("functions", []):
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


def show_aggregate_stats(reports: list[MergedReport]) -> None:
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

    for report in reports:
        summary = report.data.get("summary", {})
        total_analyzed += summary.get("functionsAnalyzed", 0)
        total_skipped += summary.get("functionsSkipped", 0)
        total_failed += summary.get("functionsFailed", 0)
        total_findings += summary.get("totalFindings", 0)
        total_warnings += summary.get("totalWarnings", 0)

        for func_info in report.data.get("functions", []):
            for finding in func_info.get("findings", []):
                rule = finding.get("ruleId", "UNKNOWN")
                findings_by_rule[rule] = findings_by_rule.get(rule, 0) + 1

        for warning in report.data.get("warnings", []):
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

        for func_info in report.data.get("functions", []):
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


def dump_findings(
    reports: list[MergedReport],
    output_path: Path,
    project_path: Path,
) -> None:
    all_functions = []
    for report in reports:
        for func_info in report.data.get("functions", []):
            if func_info.get("findings"):
                all_functions.append(func_info)
    output = {"projectPath": str(project_path.resolve()), "functions": all_functions}
    output_path.write_text(json.dumps(output, indent=2))
    print(f"Dumped {len(all_functions)} function(s) with findings to {output_path}")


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
    parser.add_argument(
        "-d",
        "--dump-findings",
        metavar="OUTPUT_FILE",
        help="Dump merged function infos (with findings only) as a JSON array to OUTPUT_FILE",
    )
    parser.add_argument(
        "-v",
        "--verbose",
        action="store_true",
        help="Enable verbose logging (shows merge details)",
    )
    args = parser.parse_args()

    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.WARNING,
        format="%(levelname)s: %(message)s",
    )

    root = Path(args.directory)
    if not root.is_dir():
        print(f"error: {root} is not a directory", file=sys.stderr)
        sys.exit(2)

    paths = find_reports(root)
    if not paths:
        print(f"No MHP reports found under {root}")
        sys.exit(1)

    raw_reports = load_all_reports(paths)
    reports = merge_reports(raw_reports)

    # Display merged summary
    merged_groups = [r for r in reports if r.source_count > 1]
    if merged_groups:
        print()
        print("Merged reports:")
        for r in merged_groups:
            print(f"  {r.path} ({r.source_count} reports merged)")
        print(f"Total: {len(raw_reports)} report(s) -> {len(reports)} after merging")

    if args.dump_findings:
        dump_findings(reports, Path(args.dump_findings), root)

    if args.show_function:
        show_function_info(reports, args.show_function)
    elif args.races:
        show_races(reports)
    else:
        show_aggregate_stats(reports)


if __name__ == "__main__":
    main()

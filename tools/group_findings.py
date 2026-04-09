#!/usr/bin/env python3
"""Group findings from an MHP plugin findings.json by variable name."""

import argparse
import json
import sys
from collections import defaultdict
from pathlib import Path

from utils import matches_exclude_var


def load_findings(path: Path) -> dict:
    with open(path) as f:
        return json.load(f)


def group_by_variable(
    data: dict,
    exclude_substrings: list[str] | None = None,
) -> tuple[dict[str, dict], int]:
    """Group findings by variable accessPath.

    Returns a tuple of (groups dict, excluded count).
    The groups dict is keyed by accessPath, each value containing:
      - count: number of findings
      - fqNames: set of fully-qualified name tuples seen
      - functions: set of function fqNames containing findings
      - files: set of file paths where findings occur
    """
    groups: dict[str, dict] = defaultdict(
        lambda: {
            "count": 0,
            "fqNames": set(),
            "functions": set(),
            "files": set(),
        }
    )
    excluded = 0

    for func in data.get("functions", []):
        func_name = func.get("fqName", "<unknown>")
        func_file = func.get("location", {}).get("file", "<unknown>")

        for finding in func.get("findings", []):
            if exclude_substrings and matches_exclude_var(finding, exclude_substrings):
                excluded += 1
                continue

            variable = finding.get("variable", {})
            access_path = variable.get("accessPath", "<unknown>")
            fq_names = tuple(variable.get("fqNames", []))

            g = groups[access_path]
            g["count"] += 1
            g["fqNames"].add(fq_names)
            g["functions"].add(func_name)
            g["files"].add(func_file)

    return dict(groups), excluded


def print_summary(groups: dict[str, dict], project_path: str) -> None:
    sorted_groups = sorted(groups.items(), key=lambda kv: kv[1]["count"], reverse=True)

    total_findings = sum(g["count"] for g in groups.values())
    print(f"Project: {project_path}")
    print(f"Total findings: {total_findings}")
    print(f"Unique variables: {len(groups)}")
    print()

    # Determine column widths
    access_path_width = max(
        len("Variable (accessPath)"),
        max((len(ap) for ap, _ in sorted_groups), default=0),
    )
    access_path_width = min(access_path_width, 80)  # cap for readability

    print(
        f"{'Variable (accessPath)':<{access_path_width}}  {'Count':>6}  {'Funcs':>6}  {'Files':>6}  FQ Names"
    )
    print(f"{'-' * access_path_width}  {'-' * 6}  {'-' * 6}  {'-' * 6}  {'-' * 40}")

    for access_path, g in sorted_groups:
        display_path = (
            access_path if len(access_path) <= 80 else access_path[:77] + "..."
        )

        # Show the last FQ name segment from the first fqNames tuple as a representative
        fq_display = _format_fq_names(g["fqNames"])

        print(
            f"{display_path:<{access_path_width}}  "
            f"{g['count']:>6}  "
            f"{len(g['functions']):>6}  "
            f"{len(g['files']):>6}  "
            f"{fq_display}"
        )


def _format_fq_names(fq_names_set: set[tuple[str, ...]]) -> str:
    """Format the set of fqName tuples into a readable string."""
    if not fq_names_set:
        return ""

    # Show the last element of the first tuple (the most specific name)
    # If there are multiple distinct fqName tuples, note that
    first = next(iter(fq_names_set))
    last_fq = first[-1] if first else ""

    if len(fq_names_set) == 1:
        return last_fq
    else:
        return f"{last_fq} (+{len(fq_names_set) - 1} more)"


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Group MHP plugin findings by variable name."
    )
    parser.add_argument(
        "input",
        nargs="?",
        default="findings.json",
        help="Path to findings.json (default: ./findings.json)",
    )
    parser.add_argument(
        "--exclude-var",
        action="append",
        metavar="SUBSTRING",
        help="Exclude findings whose variable name contains SUBSTRING (can be repeated)",
    )
    args = parser.parse_args()

    path = Path(args.input)
    if not path.exists():
        print(f"Error: {path} not found", file=sys.stderr)
        sys.exit(1)

    print(f"Loading {path} ...", file=sys.stderr)
    data = load_findings(path)
    print("Done.", file=sys.stderr)

    groups, excluded = group_by_variable(data, args.exclude_var)
    if excluded:
        print(f"Excluded {excluded} finding(s) matching --exclude-var", file=sys.stderr)
    print_summary(groups, data.get("projectPath", "<unknown>"))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Verify MHP data-race findings using an LLM agent with IntelliJ MCP tools."""

import argparse
import asyncio
import json
import logging
import os
import signal
import sys
import time
from datetime import datetime, timezone
from enum import Enum
from pathlib import Path

import litellm
from mcp import ClientSession
from mcp.client.sse import sse_client
from pydantic import BaseModel

logger = logging.getLogger(__name__)

# ---------------------------------------------------------------------------
# Pydantic models for structured LLM output
# ---------------------------------------------------------------------------


class VerdictType(str, Enum):
    TRUE_POSITIVE = "TRUE_POSITIVE"
    FALSE_POSITIVE = "FALSE_POSITIVE"
    UNCERTAIN = "UNCERTAIN"
    FAILED = "FAILED"


class Confidence(str, Enum):
    HIGH = "HIGH"
    MEDIUM = "MEDIUM"
    LOW = "LOW"


class Verdict(BaseModel):
    verdict: VerdictType
    confidence: Confidence
    reasoning: str


# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

DEFAULT_MCP_URL = "http://localhost:64342/sse"
DEFAULT_API_BASE = "https://litellm.labs.jb.gg"
DEFAULT_MODEL = "gemini/gemini-2.5-flash"
DEFAULT_PARALLELISM = 4
DEFAULT_MAX_OUTPUT_TOKENS = 50_000
MAX_RETRIES = 3
RETRY_BASE_DELAY = 2.0

# Read-only IntelliJ MCP tools the agent is allowed to use.
# Everything not in this set is filtered out at discovery time
# and blocked at execution time.
ALLOWED_TOOLS: frozenset[str] = frozenset({
    # File reading
    "read_file",
    "get_file_text_by_path",
    # Directory browsing
    "list_directory_tree",
    # File finding
    "find_files_by_name_keyword",
    "find_files_by_glob",
    # Content search
    "search_in_files_by_text",
    "search_in_files_by_regex",
    "search_file",
    "search_text",
    "search_regex",
    "search_symbol",
    # Symbol info
    "get_symbol_info",
    # Static analysis (read-only)
    "get_file_problems",
    # Project structure
    "get_project_modules",
    "get_project_dependencies",
    "get_all_open_file_paths",
    "get_repositories",
})

# Tool definition used to extract the structured verdict from the LLM.
# Passed as the sole tool with tool_choice forcing it, so the model
# returns its verdict as structured tool-call arguments.
VERDICT_TOOL = {
    "type": "function",
    "function": {
        "name": "submit_verdict",
        "description": (
            "Submit your final verdict on whether the data race finding "
            "is a true positive, false positive, or uncertain."
        ),
        "parameters": {
            "type": "object",
            "properties": {
                "verdict": {
                    "type": "string",
                    "enum": ["TRUE_POSITIVE", "FALSE_POSITIVE", "UNCERTAIN", "FAILED"],
                    "description": "Your classification of the finding. Use FAILED if you cannot analyze it due to errors or inaccessible code.",
                },
                "confidence": {
                    "type": "string",
                    "enum": ["HIGH", "MEDIUM", "LOW"],
                    "description": "How confident you are in this verdict.",
                },
                "reasoning": {
                    "type": "string",
                    "description": "Concise explanation of why you reached this verdict.",
                },
            },
            "required": ["verdict", "confidence", "reasoning"],
        },
    },
}

SYSTEM_PROMPT_TEMPLATE = """\
You are a concurrency expert analyzing potential data races detected by a \
static-analysis Kotlin compiler plugin ("kotlin-mhp-plugin").

The analyzed project is located at: {project_path}

You have access to IntelliJ IDE tools that let you read source files, search \
for symbols, navigate the codebase, and inspect code structure. Use these \
tools to examine the source code around the flagged locations.

All file locations in the finding below use project-relative paths. When \
calling tools, pass these paths directly — do NOT prepend the project path.

IMPORTANT: You may ONLY use read-only tools to inspect source code and project \
structure. Do NOT attempt to build the project, run commands, edit files, or \
perform any modifications. Stick to reading files, searching code, and browsing \
the directory tree.

Your task:
1. Read the source code at both access locations reported in the finding.
2. Understand the coroutine/concurrency context (scopes, dispatchers, \
   synchronization primitives).
3. Determine whether the two accesses can genuinely run in parallel on \
   different threads without proper synchronization.
4. Consider thread-confinement, mutex usage, atomic operations, \
   single-threaded dispatchers, and other concurrency safeguards.
5. Deliver a structured verdict.

Verdict categories:
- TRUE_POSITIVE  — the two accesses can genuinely race with no synchronization.
- FALSE_POSITIVE — the accesses are safe (e.g., same thread, mutex-protected, \
  atomic, confined to a single-threaded dispatcher, etc.).
- UNCERTAIN      — insufficient information to decide confidently.
- FAILED          — you were unable to analyze this finding (persistent tool errors, \
inaccessible source files, or other blockers preventing analysis).

Be thorough but concise in your reasoning.\
"""


# ---------------------------------------------------------------------------
# Data loading
# ---------------------------------------------------------------------------


def load_findings(path: Path) -> tuple[str, list[dict]]:
    """Load findings JSON and return (projectPath, functions list)."""
    data = json.loads(path.read_text())
    if not isinstance(data, dict) or "functions" not in data:
        print(
            f"error: {path}: expected object with 'projectPath' and 'functions' keys",
            file=sys.stderr,
        )
        sys.exit(1)
    project_path = data.get("projectPath", "")
    functions = data["functions"]
    if not isinstance(functions, list):
        print(f"error: {path}: 'functions' must be an array", file=sys.stderr)
        sys.exit(1)
    return project_path, functions


def flatten_findings(functions: list[dict]) -> list[dict]:
    """Flatten function infos into individual (function_info, finding) pairs."""
    result = []
    for func_info in functions:
        for finding in func_info.get("findings", []):
            result.append({"function": func_info, "finding": finding})
    return result


def load_previous_results(output_path: Path) -> dict[tuple, dict]:
    """Load previously completed results keyed by finding key tuple.

    Returns empty dict if file doesn't exist or can't be parsed.
    """
    if not output_path.exists():
        return {}
    try:
        data = json.loads(output_path.read_text())
        results = data.get("results", [])
        keyed: dict[tuple, dict] = {}
        for r in results:
            func_info = {"fqName": r.get("fqName"), "location": r.get("location")}
            finding = r.get("finding", {})
            keyed[_finding_key(func_info, finding)] = r
        return keyed
    except (json.JSONDecodeError, KeyError, TypeError):
        logger.warning("could not load previous results from %s — starting fresh", output_path)
        return {}


# ---------------------------------------------------------------------------
# MCP helpers
# ---------------------------------------------------------------------------


def mcp_tools_to_openai(mcp_tools) -> list[dict]:
    """Convert MCP tool definitions to OpenAI function-calling format."""
    result = []
    for tool in mcp_tools:
        result.append(
            {
                "type": "function",
                "function": {
                    "name": tool.name,
                    "description": tool.description or "",
                    "parameters": tool.inputSchema,
                },
            }
        )
    return result


def format_tool_result(result) -> str:
    """Extract text from an MCP tool result."""
    parts = []
    for content in result.content:
        if hasattr(content, "text"):
            parts.append(content.text)
        else:
            parts.append(str(content))
    return "\n".join(parts)


# ---------------------------------------------------------------------------
# Finding formatting
# ---------------------------------------------------------------------------


def _format_location(loc: dict, project_path: str = "") -> str:
    f = loc.get("file", "?")
    if project_path and f.startswith(project_path):
        f = f[len(project_path):]
        if f.startswith("/"):
            f = f[1:]
    sl = loc.get("startLine", "?")
    sc = loc.get("startColumn", "?")
    el = loc.get("endLine", "?")
    ec = loc.get("endColumn", "?")
    return f"{f}:{sl}:{sc}-{el}:{ec}"


def _format_trace(trace: list[dict], project_path: str = "") -> str:
    if not trace:
        return "  (no trace)"
    lines = []
    for entry in trace:
        loc = entry.get("location")
        if loc:
            lines.append(f"  {_format_location(loc, project_path)}")
        else:
            desc = entry.get("description", "?")
            lines.append(f"  {desc}")
    return "\n".join(lines)


def format_finding_message(func_info: dict, finding: dict, project_path: str = "") -> str:
    """Build the user message describing a single finding."""
    var = finding.get("variable", {})
    first = finding.get("first", {})
    second = finding.get("second", {})

    parts = [
        f"## Potential Data Race Finding",
        f"",
        f"**Function**: {func_info.get('fqName', '?')}",
    ]

    func_loc = func_info.get("location")
    if func_loc:
        parts.append(f"**Function location**: {_format_location(func_loc, project_path)}")

    parts.extend(
        [
            f"",
            f"**Variable**: {var.get('accessPath', '?')}",
            f"**Fully qualified names**: {', '.join(var.get('fqNames', []))}",
            f"",
            f"### First access",
            f"- **Location**: {_format_location(first.get('location', {}), project_path)}",
            f"- **Message**: {first.get('message', '?')}",
            f"- **Scope**: {first.get('scope', '?')}",
            f"- **Context**: {first.get('context', '?')}",
            f"- **Trace**:",
            _format_trace(first.get("trace", []), project_path),
            f"",
            f"### Second access",
            f"- **Location**: {_format_location(second.get('location', {}), project_path)}",
            f"- **Message**: {second.get('message', '?')}",
            f"- **Scope**: {second.get('scope', '?')}",
            f"- **Context**: {second.get('context', '?')}",
            f"- **Trace**:",
            _format_trace(second.get("trace", []), project_path),
        ]
    )

    access_tree = func_info.get("accessTree")
    if access_tree:
        parts.extend(
            [
                f"",
                f"### Access tree",
                f"```",
                access_tree,
                f"```",
            ]
        )

    return "\n".join(parts)


# ---------------------------------------------------------------------------
# Agent loop
# ---------------------------------------------------------------------------


async def run_agent(
    func_info: dict,
    finding: dict,
    mcp_session: ClientSession,
    openai_tools: list[dict],
    model: str,
    project_path: str,
    max_output_tokens: int,
    finding_index: int,
    total_findings: int,
) -> dict:
    """Run a single agent loop for one finding. Returns a result dict."""
    system_prompt = SYSTEM_PROMPT_TEMPLATE.format(project_path=project_path)
    user_message = format_finding_message(func_info, finding, project_path)

    messages = [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": user_message},
    ]

    output_tokens_used = 0
    input_tokens_used = 0
    turn = 0
    start_time = time.monotonic()

    var_name = finding.get("variable", {}).get("accessPath", "?")
    fq_name = func_info.get("fqName", "?")
    prefix = f"[{finding_index}/{total_findings} {var_name}]"

    logger.info("%s started — %s", prefix, fq_name)

    while output_tokens_used < max_output_tokens:
        turn += 1
        logger.info(
            "%s turn %d: calling LLM (%d output tokens used)",
            prefix, turn, output_tokens_used,
        )

        try:
            response = await _llm_call_with_retry(
                model=model,
                messages=messages,
                tools=openai_tools + [VERDICT_TOOL],
            )
        except Exception as e:
            logger.error("%s turn %d: LLM call failed after retries: %s", prefix, turn, e)
            return _make_result(
                func_info,
                finding,
                Verdict(
                    verdict=VerdictType.UNCERTAIN,
                    confidence=Confidence.LOW,
                    reasoning=f"LLM call failed: {e}",
                ),
                input_tokens_used,
                output_tokens_used,
                time.monotonic() - start_time,
            )

        usage = response.usage
        delta_output = 0
        if usage:
            delta_output = usage.completion_tokens or 0
            output_tokens_used += delta_output
            input_tokens_used += usage.prompt_tokens or 0

        logger.info(
            "%s turn %d: +%d output tokens (total: %d/%d)",
            prefix, turn, delta_output, output_tokens_used, max_output_tokens,
        )

        choice = response.choices[0]
        message = choice.message

        # If the model made tool calls, handle them
        if message.tool_calls:
            first_call = message.tool_calls[0]

            # Verdict tool → parse and return (or retry on failure)
            if first_call.function.name == "submit_verdict":
                try:
                    verdict = Verdict.model_validate_json(first_call.function.arguments)
                except Exception as e:
                    logger.error("%s failed to parse verdict: %s", prefix, e)
                    # Return parse error to LLM so it can retry
                    messages.append(message.model_dump(exclude_none=True))
                    messages.append({
                        "role": "tool",
                        "tool_call_id": first_call.id,
                        "content": f"Error: failed to parse verdict: {e}. Please retry with correct format.",
                    })
                    continue
                elapsed = time.monotonic() - start_time
                logger.info(
                    "%s done — %s %s (%.1fs, %d output tokens, %d turns)",
                    prefix, verdict.verdict.value, verdict.confidence.value,
                    elapsed, output_tokens_used, turn,
                )
                return _make_result(
                    func_info, finding, verdict, input_tokens_used,
                    output_tokens_used, elapsed,
                )

            # MCP tool calls → execute and continue
            messages.append(message.model_dump(exclude_none=True))
            tool_summaries = []
            for tool_call in message.tool_calls:
                tool_name = tool_call.function.name
                try:
                    tool_args = json.loads(tool_call.function.arguments)
                except json.JSONDecodeError:
                    tool_args = {}

                logger.debug("%s turn %d: %s args=%s", prefix, turn, tool_name, tool_args)

                tool_start = time.monotonic()
                if tool_name not in ALLOWED_TOOLS:
                    result_text = (
                        f"Tool '{tool_name}' is not allowed. "
                        "You may only use read-only tools: read files and "
                        "directory structure via the available IntelliJ tools."
                    )
                    logger.warning("%s turn %d: blocked tool call: %s", prefix, turn, tool_name)
                else:
                    try:
                        mcp_result = await mcp_session.call_tool(tool_name, tool_args)
                        result_text = format_tool_result(mcp_result)
                    except Exception as e:
                        result_text = f"Error calling tool '{tool_name}': {e}"
                        logger.warning("%s turn %d: MCP tool error: %s", prefix, turn, result_text)
                tool_elapsed = time.monotonic() - tool_start

                tool_summaries.append(f"{tool_name} ({tool_elapsed:.1f}s)")

                messages.append(
                    {
                        "role": "tool",
                        "tool_call_id": tool_call.id,
                        "content": result_text,
                    }
                )

            logger.info(
                "%s turn %d: %d tool call(s) — %s",
                prefix, turn, len(message.tool_calls), ", ".join(tool_summaries),
            )
            continue

        # No tool calls — nudge the model to submit a verdict
        messages.append(message.model_dump(exclude_none=True))
        messages.append({
            "role": "user",
            "content": "Please submit your verdict now using the submit_verdict tool.",
        })
        continue

    # Output token budget exceeded — one forced verdict call
    logger.warning(
        "%s budget exceeded (%d output tokens used after %d turns)",
        prefix, output_tokens_used, turn,
    )
    messages.append({
        "role": "user",
        "content": (
            "You have reached the output token budget. "
            "Submit your verdict NOW using the submit_verdict tool."
        ),
    })
    try:
        response = await _llm_call_with_retry(
            model=model,
            messages=messages,
            tools=[VERDICT_TOOL],
            tool_choice={"type": "function", "function": {"name": "submit_verdict"}},
        )
        message = response.choices[0].message
        if message.tool_calls:
            verdict = Verdict.model_validate_json(message.tool_calls[0].function.arguments)
        else:
            raise ValueError("No tool call in response")
    except Exception as e:
        logger.error("%s failed to extract forced verdict: %s", prefix, e)
        verdict = Verdict(
            verdict=VerdictType.UNCERTAIN,
            confidence=Confidence.LOW,
            reasoning=f"Budget exceeded, failed to extract verdict: {e}",
        )
    elapsed = time.monotonic() - start_time
    logger.info(
        "%s done (budget forced) — %s %s (%.1fs, %d output tokens, %d turns)",
        prefix, verdict.verdict.value, verdict.confidence.value,
        elapsed, output_tokens_used, turn,
    )
    return _make_result(
        func_info, finding, verdict, input_tokens_used, output_tokens_used, elapsed,
    )


async def _llm_call_with_retry(*, model: str, messages: list, **kwargs):
    """Call litellm.acompletion with exponential-backoff retries."""
    last_error = None
    for attempt in range(MAX_RETRIES):
        try:
            return await litellm.acompletion(
                model=model,
                messages=messages,
                **kwargs,
            )
        except Exception as e:
            last_error = e
            delay = RETRY_BASE_DELAY * (2 ** attempt)
            logger.warning(
                "LLM call attempt %d/%d failed: %s — retrying in %.1fs",
                attempt + 1,
                MAX_RETRIES,
                e,
                delay,
            )
            await asyncio.sleep(delay)
    raise last_error  # type: ignore[misc]


def _location_key(loc: dict | None) -> tuple | None:
    """Hashable key from a location dict."""
    if loc is None:
        return None
    return (
        loc.get("file"),
        loc.get("startLine"),
        loc.get("startColumn"),
        loc.get("endLine"),
        loc.get("endColumn"),
    )


def _finding_key(func_info: dict, finding: dict) -> tuple:
    """Stable identity key for a finding — used for deduplication on resume."""
    first_loc = finding.get("first", {}).get("location")
    second_loc = finding.get("second", {}).get("location")
    return (
        func_info.get("fqName"),
        _location_key(func_info.get("location")),
        _location_key(first_loc),
        _location_key(second_loc),
    )


def _make_result(
    func_info: dict,
    finding: dict,
    verdict: Verdict,
    input_tokens: int,
    output_tokens: int,
    elapsed_seconds: float,
) -> dict:
    return {
        "fqName": func_info.get("fqName", "?"),
        "location": func_info.get("location"),
        "finding": finding,
        "verdict": verdict.verdict.value,
        "confidence": verdict.confidence.value,
        "reasoning": verdict.reasoning,
        "tokensUsed": {
            "input": input_tokens,
            "output": output_tokens,
        },
        "elapsedSeconds": round(elapsed_seconds, 1),
    }


# ---------------------------------------------------------------------------
# Orchestrator
# ---------------------------------------------------------------------------


async def run_all(
    findings: list[dict],
    previous_results: list[dict],
    mcp_session: ClientSession,
    openai_tools: list[dict],
    model: str,
    project_path: str,
    max_output_tokens: int,
    parallelism: int,
    output_path: Path,
) -> list[dict]:
    """Run agents for all findings with bounded parallelism.

    Results are flushed to *output_path* after every agent completion so
    that progress is preserved across interruptions.
    """
    semaphore = asyncio.Semaphore(parallelism)
    all_results: list[dict] = list(previous_results)
    total_pending = len(findings)
    completed = 0
    lock = asyncio.Lock()

    async def bounded_agent(index: int, item: dict) -> dict:
        nonlocal completed
        async with semaphore:
            result = await run_agent(
                func_info=item["function"],
                finding=item["finding"],
                mcp_session=mcp_session,
                openai_tools=openai_tools,
                model=model,
                project_path=project_path,
                max_output_tokens=max_output_tokens,
                finding_index=index,
                total_findings=len(previous_results) + total_pending,
            )
        async with lock:
            all_results.append(result)
            completed += 1
            logger.info(
                "progress: %d/%d pending completed (%d total results)",
                completed, total_pending, len(all_results),
            )
            write_output(all_results, output_path, model, project_path)
        return result

    tasks = [
        asyncio.create_task(bounded_agent(idx, item))
        for idx, item in enumerate(findings, len(previous_results) + 1)
    ]
    try:
        await asyncio.gather(*tasks)
    except asyncio.CancelledError:
        logger.warning("tasks cancelled — saving partial results")
    return all_results


# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------


def write_output(
    results: list[dict],
    output_path: Path,
    model: str,
    project_path: str,
) -> None:
    total_input = sum(r["tokensUsed"]["input"] for r in results)
    total_output = sum(r["tokensUsed"]["output"] for r in results)
    verdicts = [r["verdict"] for r in results]

    output = {
        "model": model,
        "projectPath": project_path,
        "timestamp": datetime.now(timezone.utc).isoformat(),
        "results": results,
        "summary": {
            "total": len(results),
            "truePositive": verdicts.count("TRUE_POSITIVE"),
            "falsePositive": verdicts.count("FALSE_POSITIVE"),
            "uncertain": verdicts.count("UNCERTAIN"),
            "failed": verdicts.count("FAILED"),
            "totalInputTokens": total_input,
            "totalOutputTokens": total_output,
        },
    }
    output_path.write_text(json.dumps(output, indent=2))
    print(f"Wrote {len(results)} verdict(s) to {output_path}")


def print_summary(results: list[dict]) -> None:
    verdicts = [r["verdict"] for r in results]
    total_input = sum(r["tokensUsed"]["input"] for r in results)
    total_output = sum(r["tokensUsed"]["output"] for r in results)

    print()
    print("Verification Summary")
    print("=" * 40)
    print(f"  Total findings:    {len(results)}")
    print(f"  True positives:    {verdicts.count('TRUE_POSITIVE')}")
    print(f"  False positives:   {verdicts.count('FALSE_POSITIVE')}")
    print(f"  Uncertain:         {verdicts.count('UNCERTAIN')}")
    print(f"  Failed:            {verdicts.count('FAILED')}")
    print(f"  Total input tokens:  {total_input:,}")
    print(f"  Total output tokens: {total_output:,}")


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------


async def async_main(args: argparse.Namespace) -> None:
    output_path = Path(args.output_json)

    # Load findings
    project_path, functions = load_findings(Path(args.findings_json))
    all_findings = flatten_findings(functions)
    if not all_findings:
        print("No findings to verify.")
        sys.exit(0)

    print(f"Loaded {len(all_findings)} finding(s) from {len(functions)} function(s)")
    print(f"Project path: {project_path}")
    print(f"Model: {args.model}")
    print(f"Parallelism: {args.parallelism}")
    print(f"Max output tokens per agent: {args.max_output_tokens:,}")

    # Load previously completed results for resume
    previous = load_previous_results(output_path)
    previous_results = list(previous.values())
    if previous_results:
        print(f"Resuming: {len(previous_results)} finding(s) already completed")

    # Filter to only pending findings
    pending = [
        item for item in all_findings
        if _finding_key(item["function"], item["finding"]) not in previous
    ]
    if not pending:
        print("All findings already verified.")
        write_output(previous_results, output_path, args.model, project_path)
        print_summary(previous_results)
        return

    print(f"{len(pending)} finding(s) remaining")

    # Configure LiteLLM
    litellm.modify_params = True  # auto-adapt to provider constraints (e.g. Anthropic)
    if args.api_key:
        litellm.api_key = args.api_key
        
    if args.api_base:
        litellm.api_base = args.api_base
    else:
        litellm.api_base = DEFAULT_API_BASE
    logger.debug("LiteLLM API base: %s", litellm.api_base)

    # Connect to IntelliJ MCP
    print(f"Connecting to IntelliJ MCP at {args.mcp_url} ...")
    async with sse_client(url=args.mcp_url) as (read_stream, write_stream):
        async with ClientSession(read_stream, write_stream) as session:
            await session.initialize()

            # Discover tools (filtered to read-only allowlist)
            tools_response = await session.list_tools()
            all_mcp_tools = tools_response.tools
            mcp_tools = [t for t in all_mcp_tools if t.name in ALLOWED_TOOLS]
            openai_tools = mcp_tools_to_openai(mcp_tools)
            print(f"Discovered {len(all_mcp_tools)} MCP tool(s), {len(openai_tools)} allowed (read-only)")

            # Register SIGINT handler to cancel tasks gracefully
            loop = asyncio.get_running_loop()
            loop.add_signal_handler(
                signal.SIGINT,
                lambda: [t.cancel() for t in asyncio.all_tasks(loop)],
            )

            # Run agents
            interrupted = False
            print()
            print(f"Starting verification of {len(pending)} finding(s) ...")
            try:
                results = await run_all(
                    findings=pending,
                    previous_results=previous_results,
                    mcp_session=session,
                    openai_tools=openai_tools,
                    model=args.model,
                    project_path=project_path,
                    max_output_tokens=args.max_output_tokens,
                    parallelism=args.parallelism,
                    output_path=output_path,
                )
            except (asyncio.CancelledError, KeyboardInterrupt):
                interrupted = True
                logger.warning(
                    "interrupted — partial results already saved to %s",
                    output_path,
                )
                # Re-read the latest state from disk (incremental flushes
                # happened inside run_all)
                latest = load_previous_results(output_path)
                results = list(latest.values()) if latest else previous_results

    # Final write (ensures summary is up to date)
    write_output(list(results), output_path, args.model, project_path)
    if interrupted:
        print(f"\nInterrupted — partial results ({len(results)} verdicts) saved.")
    print_summary(list(results))


def main():
    parser = argparse.ArgumentParser(
        description="Verify MHP data-race findings using an LLM agent with IntelliJ MCP tools.",
    )
    parser.add_argument(
        "findings_json",
        help="Path to findings JSON dump (from analyze_mhp_reports.py --dump-findings)",
    )
    parser.add_argument(
        "output_json",
        help="Path to write verdict JSON output",
    )
    parser.add_argument(
        "--mcp-url",
        default=os.environ.get("MCP_URL", DEFAULT_MCP_URL),
        help=f"IntelliJ MCP SSE URL (default: {DEFAULT_MCP_URL})",
    )
    parser.add_argument(
        "--model",
        default=os.environ.get("LITELLM_MODEL", DEFAULT_MODEL),
        help=f"LiteLLM model identifier (default: {DEFAULT_MODEL})",
    )
    parser.add_argument(
        "--api-key",
        default=os.environ.get("LITELLM_API_KEY"),
        help="API key for LiteLLM (default: $LITELLM_API_KEY)",
    )
    parser.add_argument(
        "--api-base",
        default=os.environ.get("LITELLM_API_BASE"),
        help="LiteLLM API base URL (default: $LITELLM_API_BASE)",
    )
    parser.add_argument(
        "--parallelism",
        type=int,
        default=int(os.environ.get("VERIFY_PARALLELISM", DEFAULT_PARALLELISM)),
        help=f"Max concurrent agents (default: {DEFAULT_PARALLELISM})",
    )
    parser.add_argument(
        "--max-output-tokens",
        type=int,
        default=int(
            os.environ.get("VERIFY_MAX_OUTPUT_TOKENS", DEFAULT_MAX_OUTPUT_TOKENS),
        ),
        help=f"Output token budget per agent (default: {DEFAULT_MAX_OUTPUT_TOKENS:,})",
    )
    parser.add_argument(
        "-v",
        "--verbose",
        action="store_true",
        help="Enable verbose logging",
    )
    args = parser.parse_args()

    logging.basicConfig(
        level=logging.DEBUG if args.verbose else logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s: %(message)s",
        datefmt="%H:%M:%S",
    )
    # Suppress noisy litellm logs unless verbose
    if not args.verbose:
        logging.getLogger("LiteLLM").setLevel(logging.WARNING)
        logging.getLogger("litellm").setLevel(logging.WARNING)
        logging.getLogger("httpx").setLevel(logging.WARNING)
        logging.getLogger("httpcore").setLevel(logging.WARNING)

    asyncio.run(async_main(args))


if __name__ == "__main__":
    main()

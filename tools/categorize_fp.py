#!/usr/bin/env python3
import argparse
import asyncio
import json
import logging
import os
import signal
import sys
import time
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path
from typing import cast

import litellm
from litellm import ModelResponse
from pydantic import BaseModel
from utils import finding_hash, load_json, matches_exclude_var

logger = logging.getLogger(__name__)

# ---------------------------------------------------------------------------
# Constants
# ---------------------------------------------------------------------------

DEFAULT_MODEL = "gemini/gemini-3-flash-preview"
DEFAULT_API_BASE = "https://litellm.labs.jb.gg"
DEFAULT_PARALLELISM = 8
MAX_RETRIES = 3
RETRY_BASE_DELAY = 2.0

FP_CATEGORIES: list[dict] = [
    {
        "id": "thread_confined",
        "label": "Thread-confined access",
        "description": "Both accesses are confined to the same single thread (e.g., Dispatchers.Main, a single-threaded executor)",
    },
    {
        "id": "javascript",
        "label": "JavaScript environment",
        "description": "The code runs in a JavaScript environment (e.g., Kotlin/JS or React Native) where true parallel threads do not exist. If this is not the only reason for FALSE POSITIVE, prefer other categories",
    },
    {
        "id": "mutex_protected",
        "label": "Mutex/lock-protected",
        "description": "Accesses are guarded by a Mutex, synchronized block, ReentrantLock, or similar lock",
    },
    {
        "id": "atomic_operation",
        "label": "Atomic variable/operation",
        "description": "The variable is Atomic* type, AtomicReference, or atomic delegates. This is only for direct usage of atomic types, not for implementations using atomics to avoid races",
    },
    {
        "id": "immutable_value",
        "label": "Immutable/effectively-final value",
        "description": "Read of immutable objects or immutable fields. "
        "If a an immutable reference is passed elsewhere, but the object is possibly mutable, then this is not the right category."
        "If it is a call to possibly mutating methods of objects stored as immutable fields, then this is not the right category. "
        "If it is the implementation of the object that guarantees thread-safety, then this is not the right category."
        "THIS IS THE LOWEST PRIORITY CATEGORY - only use if NOTHING ELSE APPLIES and you are sure that"
        "this is two reads of purely immutable data (NOT A THREAD-SAFE MUTABLE OBJECT)",
    },
    {
        "id": "happens_before",
        "label": "Happens-before relationship",
        "description": "A clear happens-before edge exists between the two accesses (channel send/receive, Job.join, Deferred.await, etc.)",
    },
    {
        "id": "framework_guarantee",
        "label": "Framework/library thread-safety guarantee",
        "description": "The framework or library API guarantees thread-safe access (ConcurrentHashMap, StateFlow, thread-safe collections, lifecycle callbacks)",
    },
    {
        "id": "control_flow_guarantee",
        "label": "Control flow thread-safety guarantee",
        "description": "The control flow of the program guarantees thread-safe access, e.g. reported can not happen because it is in mutually exclusive `if`s", 
    }
]


# ---------------------------------------------------------------------------
# Pydantic model for structured output
# ---------------------------------------------------------------------------


class CategoryResult(BaseModel):
    category: str
    suggested_category: str | None = None
    reasoning: str


# ---------------------------------------------------------------------------
# LLM prompt & tool
# ---------------------------------------------------------------------------


def _build_system_prompt(categories: list[dict]) -> str:
    cat_lines = "\n".join(
        f"- **{c['id']}**: {c['description']}" for c in categories
    )
    return f"""\
You are a concurrency analysis expert. You are categorizing WHY a data-race \
finding was classified as a false positive.

You will be given the reasoning from a prior analysis that determined a \
potential data race is a false positive. Your task is to assign exactly one \
category from the predefined list below.

## Categories

{cat_lines}
- **other**: None of the predefined categories apply.

## Rules

1. Pick the SINGLE most specific category that matches the primary reason \
the finding is a false positive.
2. If multiple categories could apply, pick the one that represents the \
ROOT CAUSE of why the race cannot happen.
3. Only use "other" if none of the predefined categories genuinely fit.
4. When choosing "other", suggest a short snake_case category name that \
would describe this class of false positive.

Respond by calling the submit_category tool.\
"""


def _build_category_tool(categories: list[dict]) -> dict:
    category_ids = [c["id"] for c in categories] + ["other"]
    return {
        "type": "function",
        "function": {
            "name": "submit_category",
            "description": (
                "Submit your categorization of why this finding is a false positive."
            ),
            "parameters": {
                "type": "object",
                "properties": {
                    "category": {
                        "type": "string",
                        "enum": category_ids,
                        "description": "The category ID that best explains why this is a false positive.",
                    },
                    "suggested_category": {
                        "type": "string",
                        "description": "If category is 'other', a short snake_case name for a new category. Null otherwise.",
                    },
                    "reasoning": {
                        "type": "string",
                        "description": "Brief (1-2 sentence) explanation of why this category was chosen.",
                    },
                },
                "required": ["category", "reasoning"],
            },
        },
    }


def _build_user_message(item: dict) -> str:
    return f"""\
## False Positive Finding

**Function**: {item['fqName']}
**Variable**: {item['variable']}

## Prior Analysis Reasoning

{item['reasoning']}\
"""


# ---------------------------------------------------------------------------
# Data loading
# ---------------------------------------------------------------------------


def load_analysis(path: Path) -> dict:
    """Load ai_analysis.json."""
    data = load_json(path)
    if not isinstance(data, dict) or "results" not in data:
        print(
            f"error: {path}: expected object with 'results' key",
            file=sys.stderr,
        )
        sys.exit(1)
    return data


def extract_false_positives(results: list[dict]) -> list[dict]:
    """Extract FP findings across all verdict models.

    Returns list of dicts with keys: findingHash, verdictModel, fqName, variable, reasoning, finding.
    A finding that is FP in multiple models produces one entry per model.
    """
    fps = []
    for r in results:
        finding = r.get("finding", {})
        fh = finding_hash(finding)
        fq = r.get("fqName", "?")
        var = finding.get("variable", {}).get("accessPath", "?")
        for model_name, verdict_entry in r.get("verdicts", {}).items():
            if verdict_entry.get("verdict") != "FALSE_POSITIVE":
                continue
            fps.append(
                {
                    "findingHash": fh,
                    "verdictModel": model_name,
                    "fqName": fq,
                    "variable": var,
                    "reasoning": verdict_entry.get("reasoning", ""),
                    "finding": finding,
                }
            )
    return fps


def _fp_key(item: dict) -> str:
    """Unique key for a per-model false-positive: findingHash + verdictModel."""
    return f"{item['findingHash']}:{item['verdictModel']}"


def load_previous_categories(output_path: Path) -> dict[str, dict]:
    """Load previously saved categorizations, keyed by findingHash:verdictModel."""
    if not output_path.exists():
        return {}
    try:
        data = json.loads(output_path.read_text())
        results = data.get("results", [])
        return {_fp_key(r): r for r in results}
    except (json.JSONDecodeError, KeyError, TypeError):
        logger.warning(
            "could not load previous categories from %s — starting fresh",
            output_path,
        )
        return {}


def load_categories(categories_file: str | None) -> list[dict]:
    """Load categories from file or return built-in defaults."""
    if categories_file is None:
        return list(FP_CATEGORIES)
    path = Path(categories_file)
    data = load_json(path)
    if not isinstance(data, list):
        print(f"error: {path}: expected a JSON array of category objects", file=sys.stderr)
        sys.exit(1)
    for i, c in enumerate(data):
        if "id" not in c or "description" not in c:
            print(
                f"error: {path}: category at index {i} must have 'id' and 'description'",
                file=sys.stderr,
            )
            sys.exit(1)
    return data


# ---------------------------------------------------------------------------
# LLM classification
# ---------------------------------------------------------------------------


async def _llm_call_with_retry(
    *, model: str, messages: list, **kwargs
) -> ModelResponse:
    """Call litellm.acompletion with exponential-backoff retries."""
    last_error = None
    for attempt in range(MAX_RETRIES):
        try:
            result = await litellm.acompletion(
                model=model,
                messages=messages,
                **kwargs,
            )
            return cast(ModelResponse, result)
        except Exception as e:
            last_error = e
            delay = RETRY_BASE_DELAY * (2**attempt)
            logger.warning(
                "LLM call attempt %d/%d failed: %s — retrying in %.1fs",
                attempt + 1,
                MAX_RETRIES,
                e,
                delay,
            )
            await asyncio.sleep(delay)
    raise last_error  # type: ignore[misc]


async def classify_one(
    item: dict,
    model: str,
    system_prompt: str,
    category_tool: dict,
    index: int,
    total: int,
) -> dict | None:
    """Classify a single FP finding. Returns a result entry dict, or None on failure."""
    prefix = f"[{index}/{total} {item['variable']}]"
    logger.info("%s started — %s", prefix, item["fqName"])
    start_time = time.monotonic()

    messages: list[dict] = [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": _build_user_message(item)},
    ]

    input_tokens = 0
    output_tokens = 0
    last_error = ""

    for attempt in range(MAX_RETRIES):
        try:
            response = await _llm_call_with_retry(
                model=model,
                messages=messages,
                tools=[category_tool],
                tool_choice={"type": "function", "function": {"name": "submit_category"}},
            )
        except Exception as e:
            last_error = f"LLM call failed: {e}"
            logger.error("%s attempt %d/%d: %s", prefix, attempt + 1, MAX_RETRIES, last_error)
            continue

        usage = response.usage
        if usage:
            input_tokens += usage.prompt_tokens or 0
            output_tokens += usage.completion_tokens or 0

        message = response.choices[0].message

        if not message.tool_calls:
            last_error = "LLM did not return a tool call"
            logger.warning("%s attempt %d/%d: %s", prefix, attempt + 1, MAX_RETRIES, last_error)
            messages.append(message.model_dump(exclude_none=True))
            messages.append({
                "role": "user",
                "content": "Please submit your categorization using the submit_category tool.",
            })
            continue

        try:
            parsed = CategoryResult.model_validate_json(
                message.tool_calls[0].function.arguments
            )
        except Exception as e:
            last_error = f"Failed to parse LLM response: {e}"
            logger.warning("%s attempt %d/%d: %s", prefix, attempt + 1, MAX_RETRIES, last_error)
            messages.append(message.model_dump(exclude_none=True))
            messages.append({
                "role": "tool",
                "tool_call_id": message.tool_calls[0].id,
                "content": f"Error: {e}. Please retry with correct format.",
            })
            continue

        elapsed = time.monotonic() - start_time
        logger.info("%s done — %s (%.1fs)", prefix, parsed.category, elapsed)
        return {
            "findingHash": item["findingHash"],
            "verdictModel": item["verdictModel"],
            "fqName": item["fqName"],
            "variable": item["variable"],
            "category": parsed.category,
            "suggestedCategory": parsed.suggested_category if parsed.category == "other" else None,
            "verdictReasoning": item["reasoning"],
            "reasoning": parsed.reasoning,
            "tokensUsed": {"input": input_tokens, "output": output_tokens},
            "elapsedSeconds": round(elapsed, 1),
            "timestamp": datetime.now(timezone.utc).isoformat(),
        }

    # All retries exhausted — return None so the finding stays uncategorized
    logger.error("%s failed after %d attempts: %s", prefix, MAX_RETRIES, last_error)
    return None


# ---------------------------------------------------------------------------
# Orchestrator
# ---------------------------------------------------------------------------


async def run_all(
    items: list[dict],
    results_by_key: dict[str, dict],
    model: str,
    categories: list[dict],
    parallelism: int,
    output_path: Path,
    source_file: str,
) -> dict[str, dict]:
    """Run classification for all items with bounded parallelism."""
    semaphore = asyncio.Semaphore(parallelism)
    lock = asyncio.Lock()
    completed = 0
    total_pending = len(items)

    system_prompt = _build_system_prompt(categories)
    category_tool = _build_category_tool(categories)

    async def bounded_classify(index: int, item: dict) -> dict | None:
        nonlocal completed
        async with semaphore:
            result = await classify_one(
                item, model, system_prompt, category_tool, index, len(results_by_key) + total_pending,
            )
        async with lock:
            completed += 1
            if result is not None:
                results_by_key[_fp_key(item)] = result
                write_output(results_by_key, categories, output_path, source_file, model)
            logger.info(
                "progress: %d/%d pending completed (%d total results)",
                completed,
                total_pending,
                len(results_by_key),
            )
        return result

    tasks = [
        asyncio.create_task(bounded_classify(idx, item))
        for idx, item in enumerate(items, len(results_by_key) + 1)
    ]
    try:
        await asyncio.gather(*tasks)
    except asyncio.CancelledError:
        logger.warning("tasks cancelled — saving partial results")
    return results_by_key


# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------


def build_summary(results_by_key: dict[str, dict]) -> dict:
    """Compute summary statistics."""
    results = list(results_by_key.values())
    by_category = Counter(r["category"] for r in results)

    other_suggestions: Counter[str] = Counter()
    for r in results:
        if r["category"] == "other" and r.get("suggestedCategory"):
            other_suggestions[r["suggestedCategory"]] += 1

    return {
        "total": len(results),
        "byCategoryCount": dict(by_category.most_common()),
        "otherSuggestions": [
            {"suggestedCategory": name, "count": count}
            for name, count in other_suggestions.most_common()
        ],
    }


def write_output(
    results_by_key: dict[str, dict],
    categories: list[dict],
    output_path: Path,
    source_file: str,
    categorization_model: str,
) -> None:
    """Write the full output JSON."""
    results = list(results_by_key.values())
    output = {
        "sourceFile": source_file,
        "categorizationModel": categorization_model,
        "categories": categories,
        "results": results,
        "summary": build_summary(results_by_key),
    }
    output_path.write_text(json.dumps(output, indent=2))
    logger.debug("wrote %d result(s) to %s", len(results), output_path)


def print_summary(results_by_key: dict[str, dict]) -> None:
    """Print human-readable summary to stdout."""
    summary = build_summary(results_by_key)

    print()
    print("Categorization Summary")
    print("=" * 50)
    print(f"  Total categorized:  {summary['total']}")
    print()
    print("  By category:")
    for cat, count in summary["byCategoryCount"].items():
        pct = 100 * count / summary["total"] if summary["total"] else 0
        print(f"    {cat:30s}  {count:4d}  ({pct:5.1f}%)")

    if summary["otherSuggestions"]:
        print()
        print("  Suggested new categories (from 'other'):")
        for s in summary["otherSuggestions"]:
            print(f"    {s['suggestedCategory']:30s}  {s['count']:4d}")


# ---------------------------------------------------------------------------
# Main
# ---------------------------------------------------------------------------


async def async_main(args: argparse.Namespace) -> None:
    output_path = Path(args.output)

    # Load categories
    categories = load_categories(args.categories_file)

    # Load ai_analysis.json
    analysis = load_analysis(Path(args.input))
    results = analysis.get("results", [])

    # Extract false positives from all verdict models
    fp_items = extract_false_positives(results)

    # Apply --exclude-var filter
    if args.exclude_var:
        before = len(fp_items)
        fp_items = [
            item for item in fp_items
            if not matches_exclude_var(item["finding"], args.exclude_var)
        ]
        print(f"Excluded {before - len(fp_items)}/{before} finding(s) matching --exclude-var")

    if not fp_items:
        print("No false-positive findings found.")
        sys.exit(0)

    verdict_models = sorted({item["verdictModel"] for item in fp_items})
    print(f"Found {len(fp_items)} false-positive finding(s) from {len(verdict_models)} model(s): {', '.join(verdict_models)}")
    print(f"Categorization model: {args.model}")
    print(f"Parallelism: {args.parallelism}")
    print(f"Categories: {len(categories)} predefined + other")

    # Load previous categorizations for resume
    previous = load_previous_categories(output_path)
    if previous:
        print(f"Resuming: {len(previous)} finding(s) loaded from previous run")

    # Filter to pending items
    if args.only_other:
        pending = [
            item for item in fp_items
            if previous.get(_fp_key(item), {}).get("category") == "other"
        ]
        for item in pending:
            del previous[_fp_key(item)]
        print(f"Re-classifying {len(pending)} finding(s) previously categorized as 'other'")
    else:
        pending = [
            item for item in fp_items
            if _fp_key(item) not in previous
        ]

    if not pending:
        print("All findings already categorized.")
        print_summary(previous)
        return

    print(f"{len(pending)} finding(s) remaining to classify")

    # Configure LiteLLM
    litellm.modify_params = True
    if args.api_key:
        litellm.api_key = args.api_key
    if args.api_base:
        litellm.api_base = args.api_base
    else:
        litellm.api_base = DEFAULT_API_BASE

    # Register SIGINT handler for graceful shutdown
    loop = asyncio.get_running_loop()
    loop.add_signal_handler(
        signal.SIGINT,
        lambda: [t.cancel() for t in asyncio.all_tasks(loop)],
    )

    # Run classification
    print()
    print(f"Starting classification of {len(pending)} finding(s) ...")
    results_by_key = await run_all(
        items=pending,
        results_by_key=previous,
        model=args.model,
        categories=categories,
        parallelism=args.parallelism,
        output_path=output_path,
        source_file=args.input,
    )

    # Final output
    write_output(
        results_by_key, categories, output_path,
        args.input, args.model,
    )
    print_summary(results_by_key)


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Categorize false-positive data-race findings by reason.",
    )
    parser.add_argument(
        "--input",
        default="ai_analysis.json",
        help="Path to ai_analysis.json (default: ai_analysis.json)",
    )
    parser.add_argument(
        "--output",
        default="fp_categories.json",
        help="Path to write category output (default: fp_categories.json)",
    )
    parser.add_argument(
        "--model",
        default=DEFAULT_MODEL,
        help=f"LiteLLM model for categorization (default: {DEFAULT_MODEL})",
    )
    parser.add_argument(
        "--api-key",
        default=os.environ.get("LITELLM_API_KEY"),
        help="API key for LiteLLM (default: $LITELLM_API_KEY)",
    )
    parser.add_argument(
        "--api-base",
        default=os.environ.get("LITELLM_API_BASE"),
        help=f"LiteLLM API base URL (default: {DEFAULT_API_BASE})",
    )
    parser.add_argument(
        "--parallelism",
        type=int,
        default=DEFAULT_PARALLELISM,
        help=f"Max concurrent LLM calls (default: {DEFAULT_PARALLELISM})",
    )
    parser.add_argument(
        "--categories-file",
        default=None,
        help="Load categories from a JSON file instead of built-in defaults",
    )
    parser.add_argument(
        "--only-other",
        action="store_true",
        help="Re-process only findings currently categorized as 'other'",
    )
    parser.add_argument(
        "--exclude-var",
        action="append",
        default=[],
        help="Exclude findings whose variable name contains SUBSTRING (repeatable)",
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
        format="%(asctime)s %(levelname)-7s %(message)s",
        datefmt="%H:%M:%S",
    )
    if not args.verbose:
        logging.getLogger("LiteLLM").setLevel(logging.WARNING)
        logging.getLogger("litellm").setLevel(logging.WARNING)
        logging.getLogger("httpx").setLevel(logging.WARNING)
        logging.getLogger("httpcore").setLevel(logging.WARNING)

    asyncio.run(async_main(args))


if __name__ == "__main__":
    main()

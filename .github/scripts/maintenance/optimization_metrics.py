"""Compare optional local runtime samples independently of static findings."""

from collections import defaultdict
import math
from statistics import median

SCENARIOS = ("cold-start", "scrolling", "memory", "first-audio", "large-queue", "capped", "unlimited")
DIMENSIONS = ("scenario", "device", "build", "conditions", "metric", "unit")
LABELS = (*DIMENSIONS, "revision")


def _validate_labels(row, location):
    if not isinstance(row, dict) or set(row) != {*LABELS, "samples"}:
        raise ValueError(f"Invalid measurement fields at {location}")
    for field in LABELS:
        value = row[field]
        if not isinstance(value, str) or not value.strip() or value != value.strip():
            raise ValueError(f"Invalid {field} at {location}")
    if row["scenario"] not in SCENARIOS:
        raise ValueError(f"Unknown scenario at {location}")


def _extend_samples(groups, row, location):
    samples = row["samples"]
    if not isinstance(samples, list) or not samples:
        raise ValueError(f"Expected nonempty samples at {location}")
    key = tuple(row[field] for field in DIMENSIONS)
    for sample in samples:
        try:
            valid = type(sample) in (float, int) and sample >= 0 and math.isfinite(sample)
        except OverflowError:
            valid = False
        if not valid:
            raise ValueError(f"Invalid measurement at {location}")
        groups[key].append(sample)


def _aggregate(rows, side):
    if not isinstance(rows, list):
        raise ValueError(f"Expected a list of {side} measurements")
    revision = None
    groups = defaultdict(list)
    for index, row in enumerate(rows):
        location = f"{side}[{index}]"
        _validate_labels(row, location)
        if revision is not None and revision != row["revision"]:
            raise ValueError(f"Mixed revisions in {side} measurements")
        revision = row["revision"]
        _extend_samples(groups, row, location)

    result = {}
    for key, values in groups.items():
        try:
            middle = median(values)
        except OverflowError as error:
            raise ValueError(f"Median overflow in {side} measurements") from error
        if not math.isfinite(middle):
            raise ValueError(f"Median overflow in {side} measurements")
        result[key] = dict(revision=revision, count=len(values), median=middle)
    return result


def summarize(data=None):
    """Report each matching pair and retain unmatched measurements without a delta."""
    if data is None:
        data = {"before": [], "after": []}
    if not isinstance(data, dict) or set(data) != {"before", "after"}:
        raise ValueError("Expected before and after measurement lists")
    before = _aggregate(data["before"], "before")
    after = _aggregate(data["after"], "after")
    comparisons = []
    covered = set()
    for key in sorted(before.keys() | after.keys()):
        row = dict(zip(DIMENSIONS, key))
        row.update(before=before.get(key), after=after.get(key), delta=None, status="incomparable")
        if key in before and key in after:
            row.update(status="compared", delta=after[key]["median"] - before[key]["median"])
            covered.add(row["scenario"])
        comparisons.append(row)

    if not comparisons:
        status = "unmeasured"
    elif not covered:
        status = "incomparable"
    elif before.keys() != after.keys():
        status = "partial"
    else:
        status = "compared"
    return dict(status=status, gaps=[s for s in SCENARIOS if s not in covered], comparisons=comparisons)

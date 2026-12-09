"""Validation tests for the paired FA/EN evaluation benchmark schema and ground truth."""

import json
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
BENCHMARK_PATH = REPO_ROOT / "eval" / "queries_fa_en.json"
METADATA_PATH = REPO_ROOT / "dataset" / "metadata.json"


def test_benchmark_schema_and_ground_truth_ids():
    bench = json.loads(BENCHMARK_PATH.read_text(encoding="utf-8"))
    valid_ids = {
        img["id"] for img in json.loads(METADATA_PATH.read_text(encoding="utf-8"))["images"]
    }

    retrieval = bench["retrieval_queries"]
    no_match = bench["no_match_queries"]
    assert 20 <= len(retrieval) <= 30
    assert 5 <= len(no_match) <= 10
    assert len(bench["annotation_rules"]) >= 5

    seen = set()
    for q in retrieval:
        assert q["id"] not in seen
        seen.add(q["id"])
        assert q["en"].strip() and q["fa"].strip()
        assert len(q["relevant_ids"]) >= 1
        for img_id in q["relevant_ids"]:
            assert img_id in valid_ids, f"Unknown image id {img_id} in {q['id']}"

    for q in no_match:
        assert q["id"] not in seen
        seen.add(q["id"])
        assert q["en"].strip() and q["fa"].strip()
        assert q["relevant_ids"] == []

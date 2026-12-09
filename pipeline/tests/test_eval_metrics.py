"""Unit tests for retrieval, no-match, and threshold calibration metrics."""

from eval.metrics import (
    calibrate_threshold,
    compute_no_match_metrics,
    compute_retrieval_metrics,
)


def test_compute_retrieval_metrics_exact_values():
    ground_truth = {
        "R01": {"img_001"},
        "R02": {"img_005"},
    }
    rankings = {
        "R01": ["img_001", "img_002", "img_003"],  # rank 1 -> hit@1,5,10, rr=1.0
        "R02": ["img_002", "img_003", "img_004", "img_005"],  # rank 4 -> hit@5,10, rr=0.25
    }
    m = compute_retrieval_metrics(rankings, ground_truth)
    assert m["recall@1"] == 0.5
    assert m["recall@5"] == 1.0
    assert m["recall@10"] == 1.0
    assert m["mrr"] == 0.625


def test_compute_no_match_metrics_and_calibration():
    ret_scores = [0.35, 0.38, 0.42, 0.31]
    nm_scores = [0.18, 0.22, 0.24]
    cal = calibrate_threshold(ret_scores, nm_scores)
    assert 0.24 < cal["threshold"] < 0.31
    assert cal["balanced_accuracy"] == 1.0

    nm = compute_no_match_metrics({"N01": 0.18, "N02": 0.22, "N03": 0.30}, threshold=0.25)
    assert nm["no_match_detection_rate"] == round(2 / 3, 4)
    assert nm["false_positive_rate"] == round(1 / 3, 4)

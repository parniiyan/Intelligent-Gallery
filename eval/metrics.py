"""Retrieval and no-match evaluation metrics with benchmark-based threshold calibration."""

from __future__ import annotations

from typing import Sequence


def compute_retrieval_metrics(
    rankings: dict[str, list[str]],
    ground_truth: dict[str, set[str]],
) -> dict[str, float]:
    """Compute Recall@1, Recall@5, Recall@10 (hit-rate) and MRR over retrieval queries."""
    n = len(ground_truth)
    if n == 0:
        return {"recall@1": 0.0, "recall@5": 0.0, "recall@10": 0.0, "mrr": 0.0}

    r1 = r5 = r10 = 0
    rr_sum = 0.0
    for qid, rel in ground_truth.items():
        ranked = rankings.get(qid, [])
        if any(img_id in rel for img_id in ranked[:1]):
            r1 += 1
        if any(img_id in rel for img_id in ranked[:5]):
            r5 += 1
        if any(img_id in rel for img_id in ranked[:10]):
            r10 += 1
        for rank_idx, img_id in enumerate(ranked, start=1):
            if img_id in rel:
                rr_sum += 1.0 / rank_idx
                break

    return {
        "recall@1": round(r1 / n, 4),
        "recall@5": round(r5 / n, 4),
        "recall@10": round(r10 / n, 4),
        "mrr": round(rr_sum / n, 4),
    }


def compute_no_match_metrics(
    max_scores: dict[str, float],
    threshold: float,
) -> dict[str, float]:
    """Evaluate no-match detection and false-positive retrieval rate separately from Recall@K."""
    scores = list(max_scores.values())
    if not scores:
        return {
            "threshold": threshold,
            "no_match_detection_rate": 0.0,
            "false_positive_rate": 0.0,
            "mean_top1_score": 0.0,
            "max_top1_score": 0.0,
        }
    false_positives = sum(1 for s in scores if s >= threshold)
    n = len(scores)
    return {
        "threshold": round(threshold, 4),
        "no_match_detection_rate": round((n - false_positives) / n, 4),
        "false_positive_rate": round(false_positives / n, 4),
        "mean_top1_score": round(sum(scores) / n, 4),
        "max_top1_score": round(max(scores), 4),
    }


def calibrate_threshold(
    retrieval_top1_scores: Sequence[float],
    no_match_top1_scores: Sequence[float],
) -> dict[str, float]:
    """Find threshold maximizing balanced accuracy between retrieval and no-match top-1 scores."""
    if not retrieval_top1_scores or not no_match_top1_scores:
        return {"threshold": 0.25, "retrieval_pass_rate": 0.0, "no_match_detection_rate": 0.0, "balanced_accuracy": 0.0}

    all_scores = sorted(set(list(retrieval_top1_scores) + list(no_match_top1_scores)))
    candidates = [(a + b) / 2.0 for a, b in zip(all_scores, all_scores[1:])]
    candidates.extend([all_scores[0] - 0.01, all_scores[-1] + 0.01])

    best = {"threshold": 0.25, "retrieval_pass_rate": 0.0, "no_match_detection_rate": 0.0, "balanced_accuracy": -1.0}
    n_pos = len(retrieval_top1_scores)
    n_neg = len(no_match_top1_scores)

    for t in candidates:
        tpr = sum(1 for s in retrieval_top1_scores if s >= t) / n_pos
        tnr = sum(1 for s in no_match_top1_scores if s < t) / n_neg
        bal = 0.5 * (tpr + tnr)
        if bal > best["balanced_accuracy"]:
            best = {
                "threshold": round(t, 4),
                "retrieval_pass_rate": round(tpr, 4),
                "no_match_detection_rate": round(tnr, 4),
                "balanced_accuracy": round(bal, 4),
            }
    return best

"""Build open-vocabulary CLIP concept index (concepts.json + concepts.fp16.bin),
pre-computed caption embeddings (caption_embeddings.fp16.bin), and dynamic
content-driven categories for all 60 gallery images."""

from __future__ import annotations

import json
from pathlib import Path
import numpy as np
import onnxruntime as ort
from transformers import AutoTokenizer

from eval.metrics import calibrate_threshold, compute_no_match_metrics, compute_retrieval_metrics

REPO_ROOT = Path(__file__).resolve().parent.parent
DATASET_META = REPO_ROOT / "dataset" / "metadata.json"
IMAGE_EMBS_BIN = REPO_ROOT / "dataset" / "embeddings.fp16.bin"
CAPTION_EMBS_BIN = REPO_ROOT / "dataset" / "caption_embeddings.fp16.bin"
CONCEPTS_JSON = REPO_ROOT / "dataset" / "concepts.json"
CONCEPTS_BIN = REPO_ROOT / "dataset" / "concepts.fp16.bin"
ASSETS_DIR = REPO_ROOT / "android" / "app" / "src" / "main" / "assets"

TEXT_CKPT = "sentence-transformers/clip-ViT-B-32-multilingual-v1"
TEXT_ONNX = REPO_ROOT / "release-models" / "v1.0.0" / "text_int8.onnx"

# General-purpose open-vocabulary concept bank (not tied to any 6-folder list)
THEMES: list[str] = [
    "Animals", "Pets", "Wildlife", "Nature", "Mountains", "Water & Ocean", "Desert", "Forest",
    "Architecture", "Cityscape", "Historical", "Street", "Bridges",
    "Food & Drink", "Coffee & Cafe", "Bakery & Dessert", "Market",
    "Sports", "Outdoor Activities", "Winter Sports",
    "Art & Culture", "Sculpture", "Painting", "Music", "Textiles & Carpets", "Pottery & Crafts",
    "People & Portraits", "Vehicles & Transport", "Technology", "Flowers & Plants",
    "Night & Sunset", "Interior", "Books & Study", "Fashion", "Travel",
]

SUBJECTS: list[str] = [
    # Animals & pets
    "a domestic cat", "a dog", "a puppy", "a bird on a branch", "horses", "giraffes",
    "an elephant", "a lion", "a butterfly", "fish", "wildlife", "a rabbit", "ducks",
    # Nature & landscapes
    "a mountain lake", "mountains", "a forest path", "autumn trees", "a waterfall",
    "desert sand dunes", "ocean waves", "a sandy beach", "a river", "a canyon",
    "a sunrise or sunset", "clouds in the sky", "flowers", "a garden", "houseplants", "snowy peaks",
    # Architecture & urban
    "a historic mosque", "a church", "a bridge over a river", "a city skyline", "skyscrapers",
    "a stone castle", "a historic street", "a carved stone relief", "a modern building",
    "a house", "a park", "a library", "a cozy room", "a bedroom", "a kitchen", "an office desk",
    # Food & drink
    "a table of food", "fresh fruit", "fresh vegetables", "a cup of coffee", "a cup of tea",
    "pizza", "fresh bread", "cake and dessert", "a meal on a plate", "a salad",
    "ice cream", "pasta", "a sandwich or burger", "a drink glass", "street food",
    # Sports & activities
    "soccer players", "cyclists with bicycles", "mountain hikers", "skis and winter gear",
    "a tennis court", "a swimmer", "a runner", "a basketball game", "yoga or fitness", "camping",
    # Art, music & culture
    "ceramic pottery vases", "an oil painting", "a drawing or sketch", "a marble statue",
    "an acoustic guitar", "a piano", "a musical instrument", "a traditional patterned carpet",
    "handcrafted jewelry", "a museum exhibit", "calligraphy or handwriting",
    # People & portraits
    "a person portrait", "a smiling person", "a group of friends", "a family",
    "a child", "a person walking", "a person working", "a crowd of people",
    # Vehicles & transport
    "a car", "a motorcycle", "a bicycle", "a bus", "a train", "an airplane", "a boat or ship",
    # Technology & everyday objects
    "a laptop computer", "a smartphone", "a camera", "headphones", "a watch",
    "books and notebooks", "a backpack or bag", "shoes", "clothing and fashion",
    "eyeglasses", "a lamp", "a chair and furniture", "a document or paper", "toys",
]

SETTINGS: list[str] = [
    "outdoors", "indoors", "at sunset", "at night", "in the snow", "in a forest",
    "by the water", "in a city", "in a cafe", "at a street market", "in a museum",
    "on a wooden table", "in a zoo", "in the mountains", "on green grass",
    "on a road", "at the beach", "in a bright room", "on a desk", "in a garden",
]


def _l2_normalize(x: np.ndarray) -> np.ndarray:
    norms = np.linalg.norm(x, axis=-1, keepdims=True)
    return x / np.clip(norms, 1e-12, None)


def _encode_texts(tok, sess, texts: list[str]) -> np.ndarray:
    vecs = []
    batch = 32
    for i in range(0, len(texts), batch):
        chunk = texts[i : i + batch]
        inp = tok(chunk, padding=True, truncation=True, max_length=64, return_tensors="np")
        out = sess.run(
            None,
            {
                "input_ids": inp["input_ids"].astype(np.int64),
                "attention_mask": inp["attention_mask"].astype(np.int64),
            },
        )[0]
        vecs.append(out.astype(np.float32))
    return _l2_normalize(np.concatenate(vecs, axis=0))


def main() -> None:
    tok = AutoTokenizer.from_pretrained(TEXT_CKPT)
    sess = ort.InferenceSession(str(TEXT_ONNX), providers=["CPUExecutionProvider"])

    # 1. Encode open-vocabulary concept bank -> concepts.fp16.bin + concepts.json
    theme_prompts = [f"a photo of {t.lower()}" for t in THEMES]
    subject_prompts = [f"a photo of {s}" for s in SUBJECTS]
    setting_prompts = [f"a photo taken {e}" for e in SETTINGS]

    all_prompts = theme_prompts + subject_prompts + setting_prompts
    concept_embs = _encode_texts(tok, sess, all_prompts)
    CONCEPTS_BIN.write_bytes(concept_embs.astype(np.float16).tobytes())

    concepts_meta = {
        "version": "1.0.0",
        "dim": 512,
        "themes": THEMES,
        "subjects": SUBJECTS,
        "settings": SETTINGS,
    }
    CONCEPTS_JSON.write_text(json.dumps(concepts_meta, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Saved {len(all_prompts)} open-vocabulary concepts ({CONCEPTS_BIN.stat().st_size / 1024:.1f} KB)")

    # 2. Dynamically categorize all 60 bundled photos from actual visual embeddings (no hardcoded 6-category list!)
    meta = json.loads(DATASET_META.read_text(encoding="utf-8"))
    images = meta["images"]
    img_embs = np.frombuffer(IMAGE_EMBS_BIN.read_bytes(), dtype=np.float16).reshape(len(images), 512).astype(np.float32)
    img_embs = _l2_normalize(img_embs)

    theme_embs = concept_embs[: len(THEMES)]
    subj_embs = concept_embs[len(THEMES) : len(THEMES) + len(SUBJECTS)]
    sett_embs = concept_embs[len(THEMES) + len(SUBJECTS) :]

    stop_words = {"a", "an", "the", "of", "in", "on", "at", "by", "and", "or", "to", "with"}
    water_words = {"lake", "ocean", "river", "waterfall", "beach", "waves"}

    def _has_overlap(subj: str, sett: str) -> bool:
        import re
        s_w = {w for w in re.split(r"[^a-z]+", subj.lower()) if len(w) > 2 and w not in stop_words}
        e_w = {w for w in re.split(r"[^a-z]+", sett.lower()) if len(w) > 2 and w not in stop_words}
        if s_w & e_w:
            return True
        if "water" in e_w and (s_w & water_words):
            return True
        return False

    discovered_cats: set[str] = set()
    for idx, item in enumerate(images):
        v = img_embs[idx]
        scores = theme_embs @ v
        order = np.argsort(-scores)
        best = float(scores[order[0]])
        chosen = [THEMES[k] for k in order[:3] if float(scores[k]) >= best - 0.025 and float(scores[k]) >= 0.235]
        if not chosen:
            chosen = [THEMES[order[0]]]
        item["categories"] = chosen
        item["category"] = chosen[0]
        discovered_cats.update(chosen)

        # Generate clean caption with the exact same Option 1 open-vocabulary model as Android
        ss = subj_embs @ v
        s_idx = int(np.argmax(ss))
        subj_phrase = SUBJECTS[s_idx] if float(ss[s_idx]) >= 0.22 else chosen[0].lower()

        es = sett_embs @ v
        e_idx = int(np.argmax(es))
        sett_phrase = (
            SETTINGS[e_idx]
            if float(es[e_idx]) >= 0.245 and not _has_overlap(subj_phrase, SETTINGS[e_idx])
            else ""
        )
        item["caption"] = f"A photo of {subj_phrase} {sett_phrase}." if sett_phrase else f"A photo of {subj_phrase}."

    DATASET_META.write_text(json.dumps(meta, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Auto-categorized & captioned 60 images into {len(discovered_cats)} dynamic categories")

    # 3. Pre-compute caption embeddings (60 x 512 FP16) for Dual-Index Semantic Fusion
    captions = [item["caption"] for item in images]
    cap_embs = _encode_texts(tok, sess, captions)
    CAPTION_EMBS_BIN.write_bytes(cap_embs.astype(np.float16).tobytes())
    print(f"Saved caption_embeddings.fp16.bin ({CAPTION_EMBS_BIN.stat().st_size / 1024:.1f} KB)")

    # 4. Sync all updated semantic assets to Android assets/
    (ASSETS_DIR / "gallery_metadata.json").write_text(DATASET_META.read_text(encoding="utf-8"), encoding="utf-8")
    (ASSETS_DIR / "caption_embeddings.fp16.bin").write_bytes(CAPTION_EMBS_BIN.read_bytes())
    (ASSETS_DIR / "concepts.json").write_text(CONCEPTS_JSON.read_text(encoding="utf-8"), encoding="utf-8")
    (ASSETS_DIR / "concepts.fp16.bin").write_bytes(CONCEPTS_BIN.read_bytes())

    # 5. Empirically compare Visual-Only vs Dual-Index Semantic Fusion on locked 30-query benchmark + casual queries
    bench = json.loads((REPO_ROOT / "eval" / "queries_fa_en.json").read_text(encoding="utf-8"))
    img_ids = [x["id"] for x in images]
    gt = {q["id"]: set(q["relevant_ids"]) for q in bench["retrieval_queries"]}

    en_ret = _encode_texts(tok, sess, [q["en"] for q in bench["retrieval_queries"]])
    fa_ret = _encode_texts(tok, sess, [q["fa"] for q in bench["retrieval_queries"]])
    en_nm = _encode_texts(tok, sess, [q["en"] for q in bench["no_match_queries"]])
    fa_nm = _encode_texts(tok, sess, [q["fa"] for q in bench["no_match_queries"]])

    print("\n=== Visual-Only vs Dual-Index Semantic Fusion (Visual + Caption) ===")
    for w_cap in (0.0, 0.25, 0.35, 0.45):
        w_vis = 1.0 - w_cap
        def score_mat(q_vecs):
            # Scale visual (~0.25) and caption (~0.55) into a balanced fused score
            return w_vis * (q_vecs @ img_embs.T) + w_cap * (q_vecs @ cap_embs.T)

        def eval_q(q_vecs, q_list):
            s = score_mat(q_vecs)
            ranks, top1 = {}, {}
            for i, q in enumerate(q_list):
                ord_i = np.argsort(-s[i])
                ranks[q["id"]] = [img_ids[j] for j in ord_i]
                top1[q["id"]] = float(s[i, ord_i[0]])
            return ranks, top1

        en_r, en_t1 = eval_q(en_ret, bench["retrieval_queries"])
        fa_r, fa_t1 = eval_q(fa_ret, bench["retrieval_queries"])
        _, en_nm_t1 = eval_q(en_nm, bench["no_match_queries"])
        _, fa_nm_t1 = eval_q(fa_nm, bench["no_match_queries"])

        en_m = compute_retrieval_metrics(en_r, gt)
        fa_m = compute_retrieval_metrics(fa_r, gt)
        cal = calibrate_threshold(list(en_t1.values()) + list(fa_t1.values()), list(en_nm_t1.values()) + list(fa_nm_t1.values()))
        print(
            f"w_vis={w_vis:.2f} w_cap={w_cap:.2f} | EN R@1={en_m['recall@1']:.3f} MRR={en_m['mrr']:.3f} | "
            f"FA R@1={fa_m['recall@1']:.3f} R@5={fa_m['recall@5']:.3f} MRR={fa_m['mrr']:.3f} | "
            f"Thr={cal['threshold']:.3f} BalAcc={cal['balanced_accuracy']:.3f}"
        )

    # Check casual queries at w_vis=0.65, w_cap=0.35
    print("\n=== Casual Queries at w_vis=0.65, w_cap=0.35 ===")
    casual = ["a man standing", "مرد ایستاده", "dog", "سگ", "فرش", "cat", "گربه", "astronaut in space", "فضانورد در فضا"]
    c_vecs = _encode_texts(tok, sess, casual)
    c_scores = 0.65 * (c_vecs @ img_embs.T) + 0.35 * (c_vecs @ cap_embs.T)
    for idx, q in enumerate(casual):
        top2 = np.argsort(-c_scores[idx])[:2]
        print(f"  {q:20s} -> " + ", ".join(f"{img_ids[j]}:{c_scores[idx, j]:.3f} ({images[j]['caption'][:35]})" for j in top2))


if __name__ == "__main__":
    main()

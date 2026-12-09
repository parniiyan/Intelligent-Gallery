# Automatic Image Captioning Evaluation Log

## 1. Model Provenance & Configuration
| Field | Value |
| :--- | :--- |
| **Model Checkpoint** | `Salesforce/blip-image-captioning-base` |
| **Exact Revision (Commit SHA)** | `82a37760796d32b1411fe092ab5d4e227313294b` |
| **License** | `BSD-3-Clause` (permits academic use and offline caption generation) |
| **Decoding Settings** | Beam search (`num_beams=3`, `max_new_tokens=35`, unconditional captioning) |
| **Execution Device** | Local CPU (Windows 11, Python 3.13, PyTorch CPU) |
| **Dataset Coverage** | 60 / 60 images (`dataset/metadata.json` v1.0.0) |
| **Average Latency** | `2976.1 ms/image` (offline build-time only; 0 ms on Android) |
| **Generated Date** | `2026-12-09` |

---

## 2. Visual Audit: Generated Caption vs. Actual Image Content
Ten images spanning all 6 categories (including representative successes and observed failure modes) were visually inspected against their BLIP-base captions:

| ID | File | Category | Generated Caption | Actual Visual Content | Verdict | Notes (Omissions / Hallucinations) |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `img_008` | `nature_08.webp` | `nature` | *"The sun is setting over the sand dunes."* | Sunset glow behind distant mountains over desert sand dunes with driftwood and dark shrubs. | **Accurate** | Minor omission of driftwood, shrubs, and mountain silhouette. |
| `img_011` | `animals_01.webp` | `animals` | *"A black and white cat sitting on top of a table."* | Close-up portrait of a tabby-and-white cat under a glowing desk lamp in a dark room. | **Partial / Hallucination** | Hallucinated *"table"* (not visible); missed the prominent lamp; coat is tabby-and-white, not pure black-and-white. |
| `img_012` | `animals_02.webp` | `animals` | *"An old photograph of vegetables on a table."* | Vintage 1934 still-life photo (*"A Domestic Affair"*) of tomatoes, cucumber, radishes, lettuce, and condiments on a wooden table. | **Accurate** | Correctly described actual content despite noisy Wikimedia category tag (matched `"domestic"`). Demonstrates why visual semantics beat filename/category tags. |
| `img_014` | `animals_04.webp` | `animals` | *"Two gis in a zoo."* | Archival black-and-white photo of **two giraffes** in a zoo enclosure with visitors behind a fence. | **Failure (Token Glitch)** | Subword/decoding truncation garbled *"giraffes"* into *"gis"*; count (*two*) and setting (*zoo*) are correct. |
| `img_026` | `architecture_06.webp` | `architecture` | *"A city skyline at night with the lights on."* | Illuminated urban skyscraper skyline (Chicago) at night against a deep blue sky. | **Accurate** | Concise and faithful to scene and lighting. |
| `img_031` | `food_01.webp` | `food` | *"A table filled with plates of food and plates of food."* | Banquet table with boxed pizzas, birthday cakes, fried chicken, noodles, and cut fruit. | **Partial / Repetition** | Beam-search phrase repetition (*"plates of food and plates of food"*); omits specific dishes (pizza, cake, fried chicken). |
| `img_034` | `food_04.webp` | `food` | *"A cup of coffee on a wooden table."* | White latte cup with foam art on a saucer with a spoon on a rustic wooden table; coffee beans in paper bowls behind. | **Accurate** | Omits latte art and roasted coffee beans in background. |
| `img_041` | `sports_01.webp` | `sports` | *"A group of men playing soccer on a dirt field."* | Two youth football/soccer teams in blue and orange jerseys walking in line onto a red dirt pitch. | **Accurate** | Slight action overstatement (*walking onto pitch* vs. *playing*), but core sport and surface are right. |
| `img_048` | `sports_08.webp` | `sports` | *"A pile of skis and ski poles in the snow."* | Skis, ski poles, and a snowboard neatly racked on wooden A-frame stands in snow near a parking lot. | **Partial** | Correctly identifies skis, poles, and snow, but calls racked skis a *"pile"* and misses the snowboard. |
| `img_060` | `art_10.webp` | `art` | *"An antique rug with a floral design on the front and a floral design on the back."* | Museum photo showing both the front and folded woven reverse of an antique Persian floral carpet. | **Accurate (Minor Repetition)** | Impressive recognition of both front and reverse woven sides, with mild phrasing repetition. |

---

## 3. Summary of Observed Strengths & Limitations (For Academic Report)
- **Strengths:**
  - Reliably identifies primary subjects, environments, lighting (night/sunset), and broad scenes across diverse categories in ~3s/image on CPU with zero GPU requirement.
  - Immune to noisy source-category tags (e.g., `img_012` accurately captioned as vintage vegetables despite being fetched under `animals`).
- **Observed Limitations:**
  1. **Decoding / Token Glitches:** Occasional garbled rare nouns (`img_014`: *"Two gis"* instead of *"Two giraffes"*).
  2. **Beam-Search Repetition:** Repeated clauses in cluttered scenes (`img_031`: *"plates of food and plates of food"*).
  3. **Object Hallucination from Priors:** Infers unseen supporting surfaces (`img_011`: hallucinated *"table"* under an indoor cat portrait).
  4. **Coarse Granularity:** Summarizes complex multi-item tables (`img_031`, `img_039`) generically as *"plates of food"*, omitting fine-grained dish names.
- **Architectural Takeaway:** Auto-captions are valuable human-readable metadata in the **Image Details** screen, but **must not replace dense visual embeddings** for semantic retrieval (since captions lose fine-grained visual details and occasionally hallucinate).

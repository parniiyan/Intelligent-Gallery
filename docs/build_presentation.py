"""Generate a 14-slide presenter-style Persian (RTL) PowerPoint presentation for PixelMind.

Output: docs/PixelMind_Presentation_FA.pptx
"""

from __future__ import annotations

from pathlib import Path
import tempfile

import arabic_reshaper
from bidi.algorithm import get_display
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np
from PIL import Image, ImageOps
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.oxml import parse_xml
from pptx.util import Inches, Pt

REPO_ROOT = Path(__file__).resolve().parent.parent
IMAGES_DIR = REPO_ROOT / "dataset" / "images"
QR_PATH = REPO_ROOT / "docs" / "install_qr.png"
OUT_PPTX = REPO_ROOT / "docs" / "PixelMind_Presentation_FA.pptx"

# PixelMind visual palette (matching the app's indigo-violet identity)
NAVY = RGBColor(0x0F, 0x17, 0x2A)       # Deep slate-navy dark background
INDIGO_DARK = RGBColor(0x1E, 0x1B, 0x4B)
INDIGO = RGBColor(0x4F, 0x46, 0xE5)     # Primary brand accent
VIOLET = RGBColor(0x7C, 0x3A, 0xED)     # Secondary accent
GOLD = RGBColor(0xF5, 0x9E, 0x0B)       # Highlight / sparkle
EMERALD = RGBColor(0x10, 0xB9, 0x81)    # Winning metric / success
ROSE = RGBColor(0xE1, 0x1D, 0x48)       # Limitation / failure contrast
BG_LIGHT = RGBColor(0xF8, 0xFA, 0xFC)   # Crisp light projector background
CARD_BG = RGBColor(0xFF, 0xFF, 0xFF)
CARD_BORDER = RGBColor(0xE2, 0xE8, 0xF0)
TEXT_DARK = RGBColor(0x0F, 0x17, 0x2A)
TEXT_MUTED = RGBColor(0x47, 0x55, 0x69)
TEXT_LIGHT = RGBColor(0xF8, 0xFA, 0xFC)
TEXT_SOFT = RGBColor(0xCB, 0xD5, 0xE1)

FONT_FA = "Tahoma"


def fa_plot(text: str) -> str:
    """Reshape Persian text for matplotlib PNG charts."""
    return get_display(arabic_reshaper.reshape(text))


def set_rtl(paragraph, align=PP_ALIGN.RIGHT) -> None:
    paragraph.alignment = align
    pPr = paragraph._p.get_or_add_pPr()
    pPr.set("rtl", "1")


def set_slide_bg(slide, color: RGBColor) -> None:
    fill = slide.background.fill
    fill.solid()
    fill.fore_color.rgb = color


def add_rect(slide, left, top, width, height, fill_color: RGBColor, line_color: RGBColor | None = None, rounded: bool = True):
    shape_type = MSO_SHAPE.ROUNDED_RECTANGLE if rounded else MSO_SHAPE.RECTANGLE
    shp = slide.shapes.add_shape(shape_type, Inches(left), Inches(top), Inches(width), Inches(height))
    shp.fill.solid()
    shp.fill.fore_color.rgb = fill_color
    if line_color is not None:
        shp.line.color.rgb = line_color
        shp.line.width = Pt(1.25)
    else:
        shp.line.fill.background()
    if rounded:
        try:
            shp.adjustments[0] = 0.08
        except Exception:
            pass
    return shp


def add_rtl_textbox(
    slide,
    left,
    top,
    width,
    height,
    text: str,
    size: int = 20,
    bold: bool = False,
    color: RGBColor = TEXT_DARK,
    align=PP_ALIGN.RIGHT,
):
    tb = slide.shapes.add_textbox(Inches(left), Inches(top), Inches(width), Inches(height))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.vertical_anchor = MSO_ANCHOR.TOP
    p = tf.paragraphs[0]
    set_rtl(p, align=align)
    run = p.add_run()
    run.text = text
    run.font.name = FONT_FA
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.color.rgb = color
    return tb


def add_rtl_bullets(
    slide,
    left,
    top,
    width,
    height,
    items: list[tuple[str, str]],
    title_size: int = 18,
    body_size: int = 15,
    dark_bg: bool = False,
):
    tb = slide.shapes.add_textbox(Inches(left), Inches(top), Inches(width), Inches(height))
    tf = tb.text_frame
    tf.word_wrap = True
    title_color = TEXT_LIGHT if dark_bg else TEXT_DARK
    body_color = TEXT_SOFT if dark_bg else TEXT_MUTED

    for idx, (head, desc) in enumerate(items):
        p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
        set_rtl(p, PP_ALIGN.RIGHT)
        p.space_after = Pt(12)
        p.line_spacing = 1.25

        r_dot = p.add_run()
        r_dot.text = "●  "
        r_dot.font.name = FONT_FA
        r_dot.font.size = Pt(title_size - 2)
        r_dot.font.color.rgb = GOLD if dark_bg else INDIGO

        r_head = p.add_run()
        r_head.text = head
        r_head.font.name = FONT_FA
        r_head.font.size = Pt(title_size)
        r_head.font.bold = True
        r_head.font.color.rgb = title_color

        if desc:
            r_desc = p.add_run()
            r_desc.text = f"\n    {desc}"
            r_desc.font.name = FONT_FA
            r_desc.font.size = Pt(body_size)
            r_desc.font.color.rgb = body_color
    return tb


def add_header(slide, title: str, subtitle: str, slide_num: int, dark: bool = False) -> None:
    # Top accent bar
    add_rect(slide, 0, 0, 13.333, 0.10, INDIGO, rounded=False)
    title_col = TEXT_LIGHT if dark else TEXT_DARK
    sub_col = TEXT_SOFT if dark else TEXT_MUTED
    add_rtl_textbox(slide, 0.7, 0.32, 11.9, 0.65, title, size=28, bold=True, color=title_col)
    add_rtl_textbox(slide, 0.7, 0.92, 11.9, 0.42, subtitle, size=14, bold=False, color=sub_col)
    # Footer brand + slide number
    foot_col = TEXT_SOFT if dark else TEXT_MUTED
    add_rtl_textbox(slide, 0.5, 7.05, 3.0, 0.32, f"{slide_num} / 14", size=11, color=foot_col, align=PP_ALIGN.LEFT)
    add_rtl_textbox(slide, 9.0, 7.05, 3.8, 0.32, "PixelMind  |  پرنیان عارف", size=11, color=foot_col, align=PP_ALIGN.RIGHT)


def add_notes(slide, text: str) -> None:
    notes_slide = slide.notes_slide
    tf = notes_slide.notes_text_frame
    tf.text = text


def add_kpi_card(slide, left, top, width, height, value: str, label: str, accent: RGBColor = INDIGO, dark: bool = False):
    bg = INDIGO_DARK if dark else CARD_BG
    border = None if dark else CARD_BORDER
    add_rect(slide, left, top, width, height, bg, line_color=border, rounded=True)
    add_rect(slide, left + 0.15, top + 0.12, width - 0.30, 0.08, accent, rounded=True)
    add_rtl_textbox(slide, left + 0.12, top + 0.32, width - 0.24, 0.68, value, size=28, bold=True, color=accent, align=PP_ALIGN.CENTER)
    add_rtl_textbox(
        slide,
        left + 0.12,
        top + 1.02,
        width - 0.24,
        height - 1.10,
        label,
        size=13,
        bold=False,
        color=TEXT_SOFT if dark else TEXT_MUTED,
        align=PP_ALIGN.CENTER,
    )


def add_phone_media_placeholder(slide, left, top, width, height, media_title: str, cue: str):
    # Outer dark phone bezel
    bezel = add_rect(slide, left, top, width, height, NAVY, line_color=INDIGO, rounded=True)
    bezel.adjustments[0] = 0.09
    # Notch bar
    add_rect(slide, left + width * 0.36, top + 0.12, width * 0.28, 0.09, RGBColor(0x33, 0x41, 0x55), rounded=True)
    # Inner screen drop zone
    screen = add_rect(slide, left + 0.16, top + 0.32, width - 0.32, height - 0.52, RGBColor(0x1E, 0x29, 0x3B), line_color=VIOLET, rounded=True)
    screen.adjustments[0] = 0.05

    add_rtl_textbox(
        slide,
        left + 0.30,
        top + height * 0.30,
        width - 0.60,
        0.75,
        media_title,
        size=16,
        bold=True,
        color=GOLD,
        align=PP_ALIGN.CENTER,
    )
    add_rtl_textbox(
        slide,
        left + 0.30,
        top + height * 0.45,
        width - 0.60,
        1.7,
        cue,
        size=12,
        color=TEXT_SOFT,
        align=PP_ALIGN.CENTER,
    )


def build_dataset_collage(out_path: Path) -> None:
    sample_files = [
        "nature_01.webp", "nature_08.webp", "animals_02.webp", "architecture_06.webp",
        "food_04.webp", "art_08.webp", "sports_06.webp", "flowers_061.webp",
        "flowers_063.webp", "vehicles_081.webp", "animals_073.webp", "vehicles_087.webp",
    ]
    tile = 260
    pad = 10
    cols, rows = 4, 3
    canvas = Image.new("RGB", (cols * tile + (cols + 1) * pad, rows * tile + (rows + 1) * pad), (15, 23, 42))
    for idx, fname in enumerate(sample_files):
        p = IMAGES_DIR / fname
        if not p.exists():
            continue
        with Image.open(p) as im:
            sq = ImageOps.fit(im.convert("RGB"), (tile, tile), method=Image.Resampling.LANCZOS)
        r, c = divmod(idx, cols)
        canvas.paste(sq, (pad + c * (tile + pad), pad + r * (tile + pad)))
    canvas.save(out_path, format="PNG")


def build_model_comparison_chart(out_path: Path) -> None:
    plt.rcParams["font.family"] = "Tahoma"
    labels = [
        "SigLIP 2\n(FP32)",
        "SigLIP 2\n(INT8)",
        "DistilBERT-CLIP\n(INT8 - Selected)",
        "Translate+CLIP\n(FP32)",
    ]
    en_r1 = [100.0, 91.7, 100.0, 100.0]
    fa_r1 = [95.8, 75.0, 91.7, 29.2]

    x = np.arange(len(labels))
    w = 0.34
    fig, ax = plt.subplots(figsize=(7.6, 4.3), dpi=220)
    fig.patch.set_facecolor("#F8FAFC")
    ax.set_facecolor("#FFFFFF")

    b1 = ax.bar(x - w / 2, en_r1, w, label="English R@1 (%)", color="#4F46E5", edgecolor="none")
    b2 = ax.bar(x + w / 2, fa_r1, w, label="Persian R@1 (%)", color="#10B981", edgecolor="none")
    b2[1].set_color("#F59E0B")  # SigLIP2 INT8 drop
    b2[3].set_color("#E11D48")  # Translate+CLIP collapse

    for bars in (b1, b2):
        for bar in bars:
            h = bar.get_height()
            ax.annotate(
                f"{h:.0f}%",
                xy=(bar.get_x() + bar.get_width() / 2, h),
                xytext=(0, 4),
                textcoords="offset points",
                ha="center",
                va="bottom",
                fontsize=9.5,
                fontweight="bold",
                color="#0F172A",
            )

    ax.set_ylim(0, 114)
    ax.set_ylabel("Recall@1 (%)", fontsize=10.5, color="#334155")
    ax.set_title(fa_plot("مقایسه دقت بازیابی انگلیسی و فارسی (FP32 در برابر INT8)"), fontsize=12, fontweight="bold", color="#0F172A", pad=12)
    ax.set_xticks(x)
    ax.set_xticklabels(labels, fontsize=9.5, color="#0F172A")
    ax.grid(axis="y", linestyle="--", alpha=0.35)
    ax.spines["top"].set_visible(False)
    ax.spines["right"].set_visible(False)
    ax.legend(frameon=False, loc="upper right", fontsize=9.5)
    plt.tight_layout()
    plt.savefig(out_path, dpi=220)
    plt.close(fig)


def build_modality_gap_chart(out_path: Path) -> None:
    plt.rcParams["font.family"] = "Tahoma"
    fig, ax = plt.subplots(figsize=(6.8, 3.4), dpi=220)
    fig.patch.set_facecolor("#F8FAFC")
    ax.set_facecolor("#FFFFFF")

    categories = [
        fa_plot("عدم تطابق (No-Match)"),
        fa_plot("تطابق متن به تصویر (CLIP)"),
        fa_plot("تطابق تصویر به تصویر"),
    ]
    starts = [0.10, 0.25, 0.58]
    widths = [0.14, 0.15, 0.37]
    colors = ["#E11D48", "#4F46E5", "#10B981"]

    y = np.arange(len(categories))
    ax.barh(y, widths, left=starts, height=0.48, color=colors, alpha=0.88)
    for idx, (s, w) in enumerate(zip(starts, widths)):
        ax.text(s + w / 2, idx, f"{s:.2f} – {s + w:.2f}", ha="center", va="center", color="white", fontweight="bold", fontsize=10)

    ax.axvline(0.248, color="#F59E0B", linestyle="--", linewidth=1.6)
    ax.text(0.255, 2.38, "Text Thr = 0.248", color="#B45309", fontsize=8.5, fontweight="bold")
    ax.axvline(0.58, color="#059669", linestyle="--", linewidth=1.6)
    ax.text(0.588, 2.38, "Img Thr = 0.58", color="#047857", fontsize=8.5, fontweight="bold")

    ax.set_xlim(0.0, 1.0)
    ax.set_yticks(y)
    ax.set_yticklabels(categories, fontsize=10, color="#0F172A")
    ax.set_xlabel("Raw Cosine Similarity", fontsize=10, color="#334155")
    ax.set_title(fa_plot("بازه امتیاز شباهت کسینوسی (CLIP Modality Gap)"), fontsize=11.5, fontweight="bold", color="#0F172A", pad=10)
    ax.grid(axis="x", linestyle="--", alpha=0.3)
    ax.spines["top"].set_visible(False)
    ax.spines["right"].set_visible(False)
    plt.tight_layout()
    plt.savefig(out_path, dpi=220)
    plt.close(fig)


def main() -> None:
    prs = Presentation()
    prs.slide_width = Inches(13.333)
    prs.slide_height = Inches(7.5)
    blank = prs.slide_layouts[6]

    with tempfile.TemporaryDirectory(prefix="pixelmind_ppt_") as tmp:
        tmp_dir = Path(tmp)
        collage_png = tmp_dir / "collage.png"
        models_png = tmp_dir / "models.png"
        modality_png = tmp_dir / "modality.png"
        build_dataset_collage(collage_png)
        build_model_comparison_chart(models_png)
        build_modality_gap_chart(modality_png)

        # ==================== SLIDE 1: TITLE ====================
        s1 = prs.slides.add_slide(blank)
        set_slide_bg(s1, NAVY)
        add_rect(s1, 0, 0, 0.22, 7.5, INDIGO, rounded=False)
        add_rect(s1, 0.22, 0, 0.08, 7.5, VIOLET, rounded=False)

        # Left side real dataset collage with subtle border
        add_rect(s1, 0.75, 1.15, 5.45, 5.15, INDIGO_DARK, line_color=INDIGO, rounded=True)
        s1.shapes.add_picture(str(collage_png), Inches(0.90), Inches(1.30), width=Inches(5.15))

        # Right side title & metadata
        add_rect(s1, 9.65, 1.35, 2.95, 0.48, INDIGO, rounded=True)
        add_rtl_textbox(s1, 9.70, 1.42, 2.85, 0.36, "پروژه هوش مصنوعی چندرسانه‌ای", size=12, bold=True, color=TEXT_LIGHT, align=PP_ALIGN.CENTER)

        add_rtl_textbox(s1, 6.5, 2.05, 6.1, 1.0, "PixelMind", size=48, bold=True, color=GOLD)
        add_rtl_textbox(s1, 6.5, 3.05, 6.1, 1.1, "گالری هوشمند جستجوی معنایی\nو چندزبانه تصویر روی اندروید", size=26, bold=True, color=TEXT_LIGHT)
        add_rtl_textbox(s1, 6.5, 4.35, 6.1, 0.9, "جستجوی متن به تصویر (فارسی و انگلیسی)، تصویر به تصویر،\nدسته‌بندی پویا و اجرای ۱۰۰٪ آفلاین روی گوشی", size=14, color=TEXT_SOFT)

        add_rect(s1, 6.6, 5.55, 6.0, 0.03, VIOLET, rounded=False)
        add_rtl_textbox(s1, 6.5, 5.75, 6.1, 0.5, "ارائه‌دهنده: پرنیان عارف", size=17, bold=True, color=TEXT_LIGHT)
        add_rtl_textbox(s1, 6.5, 6.22, 6.1, 0.4, "بودجه ۰ دلار  •  اپلیکیشن بومی Kotlin / Compose + ONNX Runtime", size=12, color=TEXT_SOFT)
        add_notes(s1, "زمان پیشنهادی: ۱ دقیقه.\nمعرفی کوتاه پروژه PixelMind: یک اپلیکیشن اندرویدی کاملاً رایگان و آفلاین برای جستجوی معنایی تصاویر به فارسی و انگلیسی.")

        # ==================== SLIDE 2: PROBLEM & GOALS ====================
        s2 = prs.slides.add_slide(blank)
        set_slide_bg(s2, BG_LIGHT)
        add_header(s2, "صورت مسئله و اهداف اصلی", "چرا جستجوی سنتی کافی نیست و PixelMind چه مشکلی را حل می‌کند؟", 2)

        # Problem card (right) & Solution card (left)
        add_rect(s2, 6.9, 1.65, 5.7, 4.95, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rect(s2, 6.9, 1.65, 5.7, 0.10, ROSE, rounded=False)
        add_rtl_textbox(s2, 7.2, 1.95, 5.1, 0.5, "چالش گالری‌های سنتی", size=20, bold=True, color=ROSE)
        add_rtl_bullets(s2, 7.2, 2.60, 5.1, 3.8, [
            ("وابستگی به نام فایل و تگ دستی", "یافتن عکس با «سگ سفید روی چمن» غیرممکن است."),
            ("ضعف در زبان فارسی", "بیشتر مدل‌های سبک فقط انگلیسی را پشتیبانی می‌کنند."),
            ("نیاز به اینترنت و سرور گران", "APIهای آنلاین محدودیت نرخ، تأخیر و ریسک قطعی دارند."),
        ], title_size=16, body_size=13)

        add_rect(s2, 0.7, 1.65, 5.7, 4.95, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rect(s2, 0.7, 1.65, 5.7, 0.10, EMERALD, rounded=False)
        add_rtl_textbox(s2, 1.0, 1.95, 5.1, 0.5, "راهکار PixelMind", size=20, bold=True, color=EMERALD)
        add_rtl_bullets(s2, 1.0, 2.60, 5.1, 3.8, [
            ("جستجوی معنایی دوزبانه (فارسی و انگلیسی)", "تطابق مفهوم تصویر و متن بدون تکیه بر نام فایل."),
            ("جستجوی تصویر به تصویر + افزودن عکس کاربر", "کدگذاری آنی هر عکس جدید با همان مدل روی گوشی."),
            ("۱۰۰٪ آفلاین، متن‌باز و رایگان (۰ دلار)", "اپلیکیشن اندروید سبک قابل نصب سریع با QR Code."),
        ], title_size=16, body_size=13)
        add_notes(s2, "زمان پیشنهادی: ۱ دقیقه.\nتوضیح دهید هدف ما ساخت یک نمونه واقعی و قابل نصب روی گوشی اندرویدی با بودجه صفر دلار بوده نه صرفاً یک دموی وب.")

        # ==================== SLIDE 3: ARCHITECTURE ====================
        s3 = prs.slides.add_slide(blank)
        set_slide_bg(s3, BG_LIGHT)
        add_header(s3, "معماری هیبریدی سیستم (ADR-001 تا ADR-003)", "ترکیب پیش‌پردازش آفلاین در Python با استنتاج محلی ONNX روی اندروید", 3)

        # 3 clean architecture boxes from right to left (RTL flow)
        boxes = [
            (8.95, "۱. پایپ‌لاین آفلاین (Python)", INDIGO, [
                "جمع‌آوری ۱۰۰ تصویر با لایسنس آزاد",
                "تبدیل به WebP و استخراج ۱۷ رنگ",
                "محاسبه بردارهای FP16 (200 KB)",
                "بانک ۱۶۵ مفهومی CLIP (165 KB)",
            ]),
            (4.80, "۲. بسته‌بندی سبک (APK + Release)", VIOLET, [
                "APK سبک با Kotlin + Compose",
                "باندل تصاویر و بردارهای FP16",
                "دانلود اختیاری مدل INT8 (214.75 MB)",
                "تأیید امنیتی SHA-256 + ادامه دانلود",
            ]),
            (0.65, "۳. اجرای آفلاین روی گوشی", EMERALD, [
                "ONNX Runtime Android (arm64-v8a)",
                "جستجوی فارسی/انگلیسی در 24ms",
                "جستجوی تصویر به تصویر محلی",
                "افزودن عکس جدید با تگ خودکار",
            ]),
        ]
        for left, heading, col, bullets in boxes:
            add_rect(s3, left, 1.75, 3.7, 4.65, CARD_BG, line_color=CARD_BORDER, rounded=True)
            add_rect(s3, left, 1.75, 3.7, 0.58, col, rounded=True)
            add_rtl_textbox(s3, left + 0.15, 1.86, 3.4, 0.40, heading, size=15, bold=True, color=TEXT_LIGHT, align=PP_ALIGN.CENTER)
            add_rtl_bullets(s3, left + 0.18, 2.55, 3.34, 3.65, [(b, "") for b in bullets], title_size=14, body_size=12)

        # Flow arrows (pointing left in RTL)
        add_rtl_textbox(s3, 8.48, 3.7, 0.45, 0.6, "◀", size=24, bold=True, color=INDIGO, align=PP_ALIGN.CENTER)
        add_rtl_textbox(s3, 4.33, 3.7, 0.45, 0.6, "◀", size=24, bold=True, color=VIOLET, align=PP_ALIGN.CENTER)
        add_notes(s3, "زمان پیشنهادی: ۱.۵ دقیقه.\nتاکید بر مزیت معماری هیبریدی: بردار ۱۰۰ عکس گالری یک‌بار آفلاین ساخته شده (فقط ۲۰۰ کیلوبایت) و کوئری کاربر کاملاً آفلاین روی گوشی اجرا می‌شود.")

        # ==================== SLIDE 4: DATASET & LICENSING ====================
        s4 = prs.slides.add_slide(blank)
        set_slide_bg(s4, BG_LIGHT)
        add_header(s4, "مجموعه داده و شفافیت لایسنس (SOURCES.md)", "۱۰۰ تصویر واقعی از Wikimedia Commons با فهرست سفید لایسنس‌های آزاد", 4)

        s4.shapes.add_picture(str(collage_png), Inches(0.65), Inches(1.65), width=Inches(6.2))

        add_kpi_card(s4, 7.20, 1.65, 2.55, 1.55, "100", "تصویر با لایسنس آزاد", INDIGO)
        add_kpi_card(s4, 10.05, 1.65, 2.55, 1.55, "12.4 MB", "حجم کل WebP (≤1024px)", EMERALD)
        add_kpi_card(s4, 7.20, 3.40, 2.55, 1.55, "32", "دسته معنایی پویا", VIOLET)
        add_kpi_card(s4, 10.05, 3.40, 2.55, 1.55, "17", "رنگ غالب ادراکی", GOLD)

        add_rtl_bullets(s4, 7.15, 5.15, 5.5, 1.7, [
            ("لایسنس‌های تأییدشده", "فقط CC0، Public Domain، CC BY و CC BY-SA (ثبت خودکار در SOURCES.md)."),
            ("شفافیت کامل منبع", "لینک اصلی، نام خالق، تاریخ دریافت و تغییرات در جزئیات هر عکس."),
        ], title_size=14, body_size=12)
        add_notes(s4, "زمان پیشنهادی: ۱ دقیقه.\nتوضیح دهید تمام ۱۰۰ تصویر با اسکریپت خودکار و فیلتر سخت‌گیرانه لایسنس جمع‌آوری شده و تمام ۱۶ تست صحت داده پاس شده‌اند.")

        # ==================== SLIDE 5: MODEL COMPARISON (KEY DISCOVERY) ====================
        s5 = prs.slides.add_slide(blank)
        set_slide_bg(s5, BG_LIGHT)
        add_header(s5, "مقایسه مدل‌های چندزبانه — کشف کلیدی INT8", "چرا برنده روی دسکتاپ (FP32) بهترین انتخاب برای موبایل (INT8) نبود؟", 5)

        s5.shapes.add_picture(str(models_png), Inches(0.55), Inches(1.60), width=Inches(7.65))

        add_rect(s5, 8.40, 1.65, 4.25, 5.0, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rtl_textbox(s5, 8.60, 1.85, 3.85, 0.48, "یافته‌های آزمایشگاهی (ADR-004)", size=17, bold=True, color=INDIGO)
        add_rtl_bullets(s5, 8.60, 2.45, 3.85, 4.0, [
            ("افت شدید SigLIP 2 در INT8", "دقت فارسی از 96% به 75% افت کرد (حجم 364.5 MB)."),
            ("برنده موبایل: DistilBERT-CLIP", "تقریباً بدون افت کوانتیزه (Parity 0.976/0.997)، 41% سبک‌تر و 8.2× سریع‌تر."),
            ("لایسنس کاملاً آزاد", "Apache-2.0 (متن) + MIT (تصویر)، آماده توزیع در GitHub Releases."),
        ], title_size=14, body_size=12)
        add_notes(s5, "زمان پیشنهادی: ۲ دقیقه.\nاین مهم‌ترین اسلاید علمی ارائه است: نشان دهید که تصمیم نهایی صرفاً بر اساس Recall دسکتاپ نبوده، بلکه پس از خروجی واقعی ONNX INT8 گرفته شده است.")

        # ==================== SLIDE 6: TRANSLATION FAILURE & MODALITY GAP ====================
        s6 = prs.slides.add_slide(blank)
        set_slide_bg(s6, BG_LIGHT)
        add_header(s6, "چالش ترجمه ماشینی و شکاف مدالیتی (Modality Gap)", "تحلیل خطاهای واقعی و تفسیر علمی امتیازهای شباهت کسینوسی", 6)

        s6.shapes.add_picture(str(modality_png), Inches(0.60), Inches(1.75), width=Inches(6.75))

        add_rect(s6, 7.60, 1.75, 5.05, 4.85, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rect(s6, 7.60, 1.75, 5.05, 0.09, ROSE, rounded=False)
        add_rtl_textbox(s6, 7.80, 1.98, 4.65, 0.45, "چرا رویکرد ترجمه + CLIP شکست خورد؟", size=16, bold=True, color=ROSE)
        add_rtl_bullets(s6, 7.80, 2.52, 4.65, 3.9, [
            ("تعصب داده‌های مذهبی در opus-mt-mul-en", "«آبشار روی صخره‌ها» ← \"And the waters prevailed upon the rock face\""),
            ("افت شدید دقت و سرعت", "دقت فارسی به 29% سقوط کرد و تأخیر به 1406ms رسید."),
            ("تفسیر درست امتیاز شباهت", "نمایش به شکل 0.29 (نه درصد اطمینان!) همراه با راهنمای درون‌برنامه."),
        ], title_size=14, body_size=12)
        add_notes(s6, "زمان پیشنهادی: ۱.۵ دقیقه.\nمثال ترجمه عجیب مدل opus-mt همیشه برای استادها جذاب است. همچنین توضیح دهید چرا امتیاز 0.29 در CLIP به معنای تطابق عالی است (Modality Gap).")

        # ==================== SLIDE 7: SEARCH PRECISION UPGRADES ====================
        s7 = prs.slides.add_slide(blank)
        set_slide_bg(s7, BG_LIGHT)
        add_header(s7, "ارتقای دقت جستجو روی ۱۰۰ تصویر", "ترکیب دوگانه بردارها، پرامپت دوتایی و فیلتر حاشیه نسبی", 7)

        add_kpi_card(s7, 0.70, 1.70, 3.7, 1.65, "100%", "دقت FA R@1 روی ۱۰۰ تصویر\n(ارتقا از 91.7%)", EMERALD)
        add_kpi_card(s7, 4.80, 1.70, 3.7, 1.65, "0%", "خطای مثبت کاذب در تست\nHeld-Out (آستانه تنظیم‌نشده)", INDIGO)
        add_kpi_card(s7, 8.90, 1.70, 3.7, 1.65, "+0 MB", "حجم مدل اضافه\n(فقط 100 KB بردار کپشن)", VIOLET)

        add_rect(s7, 0.70, 3.65, 11.9, 3.0, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rtl_bullets(s7, 1.0, 3.88, 11.3, 2.6, [
            ("۱. ترکیب دوگانه (Dual-Index Semantic Fusion)", "شباهت تصویر به عنوان امتیاز اصلی + بوست ملایم کپشن فقط برای تطابق‌های قوی (0.08 بالای 0.75)."),
            ("۲. پرامپت دوتایی (2-Prompt CLIP Ensembling)", "میانگین بردار خام کاربر (45%) و قالب استاندارد «عکس ...» / \"a photo of ...\" (55%) برای پرس‌وجوهای کوتاه."),
            ("۳. فیلتر حاشیه نسبی (Relative Top-1 Margin)", "حذف نتایج نامرتبط حاشیه‌ای (فاصله بیش از 0.025 برای تک‌کلمه و 0.038 برای چندکلمه) + دکمه «نمایش نزدیک‌ترین‌ها»."),
        ], title_size=15, body_size=13)
        add_notes(s7, "زمان پیشنهادی: ۱.۵ دقیقه.\nتوضیح دهید چگونه بدون سنگین کردن مدل، با مهندسی بازیابی دقت جستجوی فارسی و تک‌کلمه‌ها (مثل «سگ» و «فرش») را به ۱۰۰٪ رساندیم.")

        # ==================== SLIDE 8: DYNAMIC CATEGORIZATION & CAPTIONING ====================
        s8 = prs.slides.add_slide(blank)
        set_slide_bg(s8, BG_LIGHT)
        add_header(s8, "دسته‌بندی پویا و تولید کپشن خودکار", "حذف دسته‌های ثابت با بانک ۱۶۵ مفهومی CLIP و مقایسه با BLIP-base", 8)

        add_rect(s8, 6.85, 1.70, 5.8, 4.95, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rtl_textbox(s8, 7.1, 1.92, 5.3, 0.45, "دسته‌بندی و کپشن باز-واژگان (Open-Vocabulary)", size=17, bold=True, color=INDIGO)
        add_rtl_bullets(s8, 7.1, 2.52, 5.3, 3.9, [
            ("بدون لیست ثابت توسعه‌دهنده", "۳۲ دسته معنایی مستقیماً از محتوای ۱۰۰ عکس کشف شدند."),
            ("چنددسته‌ای (Multi-Category)", "هر تصویر می‌تواند هم‌زمان چند برچسب (مثل Bridges + Forest) بگیرد."),
            ("۱۰۰٪ آفلاین برای عکس‌های جدید کاربر", "فقط 165 KB فایل FP16 و زمان اجرا کمتر از 2ms روی گوشی."),
        ], title_size=15, body_size=12)

        add_rect(s8, 0.70, 1.70, 5.8, 4.95, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rtl_textbox(s8, 0.95, 1.92, 5.3, 0.45, "ارزیابی کیفی کپشن‌ها (BLIP vs CLIP)", size=17, bold=True, color=VIOLET)
        add_rtl_bullets(s8, 0.95, 2.52, 5.3, 3.9, [
            ("مثال زرافه‌ها (img_014)", "BLIP دچار خطای توکن شد: \"Two gis in a zoo\" — اما مدل ما دقیق گفت: \"A photo of giraffes in a zoo\" + دسته Historical!"),
            ("خطاهای ثبت‌شده BLIP در گزارش", "تکرار عبارت (\"plates of food and plates of food\") و توهم اشیاء."),
            ("محدودیت شفاف مدل ما", "در اشیای بسیار تخصصی خارج از ۱۶۵ مفهوم، توضیح عمومی‌تر می‌دهد."),
        ], title_size=15, body_size=12)
        add_notes(s8, "زمان پیشنهادی: ۱.۵ دقیقه.\nاین مقایسه مستقیم بین BLIP-base و مدل Open-Vocabulary CLIP امتیاز ارزیابی کیفی پروژه را کامل می‌کند.")

        # ==================== SLIDE 9: APP DEMO 1 (TEXT SEARCH) ====================
        s9 = prs.slides.add_slide(blank)
        set_slide_bg(s9, BG_LIGHT)
        add_header(s9, "نمای برنامه (۱): رابط مینیمال و جستجوی فارسی/انگلیسی", "طراحی تصویرمحور، تاریخچه جستجوی شناور و جستجوی دوزبانه آفلاین", 9)

        add_phone_media_placeholder(
            s9, 0.85, 1.55, 3.6, 5.25,
            "محل ویدیو / اسکرین‌شات ۱",
            "اینجا ویدیو ۱۰ ثانیه‌ای یا اسکرین‌شات\nصفحه اصلی PixelMind و جستجوی\n«سگ»، «فرش» و «فضانورد در فضا»\nرا قرار دهید.",
        )

        add_rtl_bullets(s9, 4.95, 1.85, 7.65, 4.8, [
            ("طراحی مینیمال و تمرکز بر جستجو", "نوار جستجوی کپسولی در بالا و نمایش بیش از ۸۵٪ صفحه برای تصاویر."),
            ("تاریخچه جستجوی شناور (حداکثر ۵ مورد اخیر)", "فقط هنگام لمس نوار جستجو باز می‌شود؛ با قابلیت تکرار و پاک‌سازی کامل."),
            ("پشتیبانی کامل RTL و حالت عدم تطابق", "مدیریت هوشمند پرس‌وجوهای بی‌نتیجه + دکمه «نمایش نزدیک‌ترین‌ها»."),
            ("دانلود اختیاری مدل‌های هوشمند", "بدون دانلود مدل هم مرور گالری، فیلترها و Find Similar آفلاین کار می‌کنند."),
        ], title_size=17, body_size=13)
        add_notes(s9, "زمان پیشنهادی: ۱.۵ دقیقه.\nویدیو یا اسکرین‌شات جستجوی فارسی و انگلیسی را نشان دهید و به سرعت پاسخ زیر ۱۰۰ میلی‌ثانیه اشاره کنید.")

        # ==================== SLIDE 10: APP DEMO 2 (IMAGE SEARCH & FILTERS) ====================
        s10 = prs.slides.add_slide(blank)
        set_slide_bg(s10, BG_LIGHT)
        add_header(s10, "نمای برنامه (۲): جستجوی تصویر به تصویر و فیلترهای پیشرفته", "یافتن تصاویر مشابه از گالری گوشی + فیلتر چندانتخابی دسته و رنگ", 10)

        add_phone_media_placeholder(
            s10, 0.85, 1.55, 3.6, 5.25,
            "محل ویدیو / اسکرین‌شات ۲",
            "اینجا ویدیو یا اسکرین‌شات انتخاب عکس\nاز گوشی (Photo Picker) و صفحه\nفیلترهای رنگی و دسته‌بندی چندانتخابی\nرا قرار دهید.",
        )

        add_rtl_bullets(s10, 4.95, 1.85, 7.65, 4.8, [
            ("جستجوی تصویر به تصویر (Photo Picker + Find Similar)", "استفاده از همان vision_int8.onnx برای تطابق دقیق در فضای ۵۱۲ بعدی (آستانه مستقل 0.58)."),
            ("پیش‌نمایش تصویر انتخاب‌شده", "نمایش تامبنیل عکس ورودی زیر نوار جستجو همراه با دکمه پاک‌سازی و دکمه Back گوشی."),
            ("فیلتر چندانتخابی دسته و ۱۷ رنگ ادراکی", "انتخاب هم‌زمان چند دسته و رنگ (با پس‌زمینه رنگی واقعی) + صفحه «مشاهده همه»."),
            ("مرتب‌سازی و تنظیم Top-K", "مرتب‌سازی بر اساس شباهت، جدیدترین، حجم فایل، رزولوشن و اسکرول سریع سمت راست."),
        ], title_size=17, body_size=13)
        add_notes(s10, "زمان پیشنهادی: ۱.۵ دقیقه.\nتاکید کنید که آستانه شباهت تصویر-به-تصویر (0.58) مستقل از متن-به-تصویر (0.248) کالیبره شده است.")

        # ==================== SLIDE 11: APP DEMO 3 (ADD PHOTO & DETAILS/ZOOM) ====================
        s11 = prs.slides.add_slide(blank)
        set_slide_bg(s11, BG_LIGHT)
        add_header(s11, "نمای برنامه (۳): افزودن عکس جدید و جزئیات/بزرگ‌نمایی", "توسعه پویای گالری توسط کاربر با ایندکس خودکار روی گوشی", 11)

        add_phone_media_placeholder(
            s11, 0.85, 1.55, 3.6, 5.25,
            "محل ویدیو / اسکرین‌شات ۳",
            "اینجا ویدیو دکمه (+) افزودن عکس\nاز گوشی، نمایش دسته‌بندی و کپشن\nخودکار در صفحه جزئیات و Tap-to-Zoom\nرا قرار دهید.",
        )

        add_rtl_bullets(s11, 4.95, 1.85, 7.65, 4.8, [
            ("افزودن تک‌لمسی عکس از گوشی (+)", "تبدیل خودکار به WebP، استخراج رنگ غالب، دسته‌بندی چندگانه، کپشن خودکار و کدگذاری ۵۱۲ بعدی."),
            ("نمایش در ابتدای گالری (Recently Added)", "عکس‌های جدید بلافاصله در بالای گالری قرار گرفته و در جستجوی فارسی/انگلیسی پیدا می‌شوند."),
            ("نمای جزئیات کامل و شفاف", "کپشن، دسته‌ها، ابعاد، حجم، کد رنگ، منبع، لایسنس و دکمه حذف برای عکس‌های کاربر."),
            ("بزرگ‌نمایی تمام‌صفحه (Tap-to-Zoom)", "امکان Pinch-to-Zoom تا ۵ برابر و دوضربه برای مشاهده جزئیات عکس."),
        ], title_size=17, body_size=13)
        add_notes(s11, "زمان پیشنهادی: ۱.۵ دقیقه.\nنشان دهید عکس جدیدی که کاربر اضافه می‌کند به صورت خودکار دسته و رنگ جدیدش را به لیست فیلترها هم اضافه می‌کند.")

        # ==================== SLIDE 12: DEVICE BENCHMARKS & STORAGE ====================
        s12 = prs.slides.add_slide(blank)
        set_slide_bg(s12, BG_LIGHT)
        add_header(s12, "عملکرد واقعی روی گوشی اندرویدی و تحلیل حافظه", "اندازه‌گیری مستقیم روی سخت‌افزار واقعی (arm64-v8a) — بدون تکیه بر اعداد دسکتاپ", 12)

        add_kpi_card(s12, 0.70, 1.65, 2.75, 1.65, "24 ms", "استنتاج گرم متن\n(سرد: 29 ms)", EMERALD)
        add_kpi_card(s12, 3.75, 1.65, 2.75, 1.65, "61 ms", "جستجوی سرتاسری\n(توکنایز + ONNX + رتبه‌بندی)", INDIGO)
        add_kpi_card(s12, 6.80, 1.65, 2.75, 1.65, "397.8 MB", "مصرف رم مشاهده‌شده\n(سازگار با گوشی 3 GB)", VIOLET)
        add_kpi_card(s12, 9.85, 1.65, 2.75, 1.65, "214.75 MB", "باندل مدل INT8\n(دانلود یک‌باره با SHA-256)", GOLD)

        # Clean 5-part storage summary table
        tbl_shape = s12.shapes.add_table(5, 3, Inches(0.70), Inches(3.65), Inches(11.9), Inches(2.95))
        tbl = tbl_shape.table
        tbl.columns[0].width = Inches(4.9)
        tbl.columns[1].width = Inches(2.6)
        tbl.columns[2].width = Inches(4.4)

        rows_data = [
            ("توضیحات فنی", "حجم اندازه‌گیری‌شده", "بخش حافظه"),
            ("Compose UI + ONNX Runtime (arm64) + 100 WebP + R8 Release", "~49 MB (Debug)", "فایل نصبی APK"),
            ("100 تصویر WebP (12.42 MB) + بردارهای FP16 و مفاهیم (365 KB)", "12.78 MB", "دیتاست داخل APK"),
            ("text_int8 (129.3 MB) + vision_int8 (84.5 MB) + vocab (0.95 MB)", "214.75 MB", "مدل‌های دانلودی اختیاری"),
            ("تاریخچه جستجو، کش تصاویر و عکس‌های افزوده‌شده کاربر (بدون مدل ترجمه)", "< 2 MB", "حافظه جانبی"),
        ]
        for r_idx, row in enumerate(rows_data):
            for c_idx, val in enumerate(row):
                cell = tbl.cell(r_idx, c_idx)
                cell.fill.solid()
                cell.fill.fore_color.rgb = INDIGO if r_idx == 0 else (CARD_BG if r_idx % 2 == 1 else BG_LIGHT)
                p = cell.text_frame.paragraphs[0]
                set_rtl(p, PP_ALIGN.CENTER if c_idx == 1 else PP_ALIGN.RIGHT)
                run = p.add_run()
                run.text = val
                run.font.name = FONT_FA
                run.font.size = Pt(12 if r_idx > 0 else 13)
                run.font.bold = (r_idx == 0 or c_idx == 2)
                run.font.color.rgb = TEXT_LIGHT if r_idx == 0 else TEXT_DARK
        add_notes(s12, "زمان پیشنهادی: ۱.۵ دقیقه.\nاشاره کنید زمان بارگذاری اولیه مدل ۲ ثانیه است و پس از آن هر جستجو تنها ۶۱ میلی‌ثانیه طول می‌کشد.")

        # ==================== SLIDE 13: LIMITATIONS & FUTURE WORK ====================
        s13 = prs.slides.add_slide(blank)
        set_slide_bg(s13, BG_LIGHT)
        add_header(s13, "محدودیت‌ها و مسیر توسعه آینده", "مستندسازی شفاف چالش‌های فنی و راهکارهای پیشنهادی", 13)

        add_rect(s13, 6.9, 1.75, 5.7, 4.85, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rect(s13, 6.9, 1.75, 5.7, 0.09, ROSE, rounded=False)
        add_rtl_textbox(s13, 7.15, 2.0, 5.2, 0.45, "محدودیت‌های شناخته‌شده", size=18, bold=True, color=ROSE)
        add_rtl_bullets(s13, 7.15, 2.60, 5.2, 3.8, [
            ("سربار حجم ONNX Runtime و ۱۰۰ تصویر", "کتابخانه بومی ORT (~18 MB) + ۱۰۰ عکس باعث افزایش حجم APK از هدف اولیه ۳۰ مگابایت شد."),
            ("اندازه نمونه ارزیابی", "بنچمارک ۳۰ پرس‌وجو + ۱۶ پرس‌وجوی Held-Out برای مقایسه کافی است اما کالیبراسیون گسترده‌تر مفیدتر است."),
            ("عبارات انتزاعی یا کنشی فارسی", "مدل سبک DistilBERT-CLIP روی اشیاء عالی است اما در عبارات خیلی کلی مثل «مرد ایستاده» حساس‌تر است."),
        ], title_size=14, body_size=12)

        add_rect(s13, 0.7, 1.75, 5.7, 4.85, CARD_BG, line_color=CARD_BORDER, rounded=True)
        add_rect(s13, 0.7, 1.75, 5.7, 0.09, INDIGO, rounded=False)
        add_rtl_textbox(s13, 0.95, 2.0, 5.2, 0.45, "کارهای آینده (Future Work)", size=18, bold=True, color=INDIGO)
        add_rtl_bullets(s13, 0.95, 2.60, 5.2, 3.8, [
            ("ارتقا به SigLIP 2 (گالری FP16 + متن INT8)", "حفظ دقت بالای SigLIP 2 در زبان فارسی بدون افت کوانتیزه بخش تصویر."),
            ("ساخت سفارشی ONNX Runtime Reduced", "حذف اپراتورهای بلااستفاده برای کاهش ۸ تا ۱۰ مگابایتی حجم APK."),
            ("جستجوی صوتی فارسی و همگام‌سازی گالری گوشی", "ایندکس خودکار پس‌زمینه برای هزاران عکس واقعی دستگاه کاربر."),
        ], title_size=14, body_size=12)
        add_notes(s13, "زمان پیشنهادی: ۱ دقیقه.\nمستندسازی شفاف محدودیت‌ها یکی از معیارهای اصلی نمره‌دهی این پروژه است.")

        # ==================== SLIDE 14: LIVE DEMO & QR CODE ====================
        s14 = prs.slides.add_slide(blank)
        set_slide_bg(s14, NAVY)
        add_header(s14, "دموی زنده، نصب سریع و پرسش و پاسخ", "کد QR زیر را اسکن کنید و PixelMind v1.0.0 را در ۲ دقیقه نصب کنید", 14, dark=True)

        # Crisp white card hosting the real QR code
        add_rect(s14, 1.15, 1.85, 4.15, 4.55, CARD_BG, line_color=GOLD, rounded=True)
        if QR_PATH.exists():
            s14.shapes.add_picture(str(QR_PATH), Inches(1.45), Inches(2.05), width=Inches(3.55))
        add_rtl_textbox(s14, 1.25, 5.75, 3.95, 0.5, "اسکن برای دانلود مستقیم APK", size=14, bold=True, color=NAVY, align=PP_ALIGN.CENTER)

        add_rtl_textbox(s14, 5.9, 2.1, 6.7, 0.9, "سپاس از توجه شما!", size=38, bold=True, color=GOLD)
        add_rtl_bullets(s14, 5.9, 3.2, 6.7, 2.6, [
            ("آماده دموی زنده روی گوشی", "جستجوی فارسی/انگلیسی، تصویر به تصویر و افزودن عکس جدید."),
            ("مخزن سورس‌کد و مستندات کامل", "github.com/parniiyan/Intelligent-Gallery"),
            ("تست‌های خودکار CI/CD", "۱۶ تست Python + ۷ مجموعه تست واحد Kotlin + امضای امن Release."),
        ], title_size=16, body_size=13, dark_bg=True)

        add_rtl_textbox(s14, 5.9, 6.0, 6.7, 0.5, "پرنیان عارف  •  PixelMind v1.0.0", size=15, bold=True, color=TEXT_SOFT)
        add_notes(s14, "زمان پیشنهادی: ۳ دقیقه دموی زنده + پرسش و پاسخ.\nاز استاد و حضار بخواهید کد QR را اسکن کنند و هم‌زمان دموی زنده روی گوشی را نشان دهید.")

    OUT_PPTX.parent.mkdir(parents=True, exist_ok=True)
    prs.save(str(OUT_PPTX))
    print(f"Saved presentation: {OUT_PPTX} ({OUT_PPTX.stat().st_size / 1024:.1f} KB, 14 slides)")


if __name__ == "__main__":
    main()

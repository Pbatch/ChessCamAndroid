#!/usr/bin/env python3
"""Turns ChessCam's translations (src/i18n/locales/*.json) into Android string resources.

    python3 scripts/sync_strings.py [ChessCam folder, default ../ChessCam]

`play.whiteVs` becomes `play_whiteVs`, and {{name}} placeholders become numbered ones, in the English string's order.
Strings only this app has are in values/strings_app.xml, which this doesn't touch.
"""

import json
import re
import sys
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
SECTIONS = ["home", "common", "account", "position", "board", "video", "camera", "reset", "export", "study",
            "boardNumber", "timeControl", "play", "broadcast", "lichess", "detection", "faq"]
# These talk about the browser or the page
SKIPPED = {"common_modelFailed", "common_modelFailedReason", "common_language", "common_rotate", "video_formatHint",
           "camera_needsHttps", "camera_allowAccess", "camera_startKey", "detection_stopped", "export_signInWarning",
           "export_signInAnyway",
           # The FAQ's answers that differ here, which strings_app.xml has its own of
           "faq_videos_answer", "faq_camera_step4", "faq_camera_step5", "faq_camera_halfZoom",
           "faq_camera_halfZoomCaption", "faq_record_step1", "faq_record_step3", "faq_record_reset",
           "faq_upload_step1", "faq_upload_step2", "faq_upload_step3", "faq_upload_seek", "faq_upload_eval",
           "faq_play_step2", "faq_play_step5", "faq_broadcast_step2", "faq_broadcast_step6", "faq_export_intro",
           "faq_export_open", "faq_export_study", "faq_export_signIn", "faq_offline_answer"}
PLACEHOLDER = re.compile(r"\{\{\s*(\w+)\s*\}\}")
KEY_HINT = re.compile(r"\s*[(（]k[)）]", re.IGNORECASE)
# Android's resource folders keep some old language codes
OLD_CODES = {"id": "in", "he": "iw", "yi": "ji"}


def flatten(node: dict, prefix: str = "") -> dict[str, str]:
    out = {}
    for key, value in node.items():
        name = f"{prefix}{key}"
        out |= flatten(value, f"{name}_") if isinstance(value, dict) else {name: value}
    return out


def convert(text: str, order: list[str]) -> str:
    text = KEY_HINT.sub("", text)
    if order:
        text = text.replace("%", "%%")
        text = PLACEHOLDER.sub(lambda m: f"%{order.index(m[1]) + 1}$s", text)
    text = escape(text).replace("\\", "\\\\").replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
    return "\\" + text if text[:1] in "@?" and text else text


def folder(locale: str) -> str:
    language, *rest = locale.split("-")
    language = OLD_CODES.get(language, language)
    if locale == "en":
        return "values"
    return f"values-b+{'+'.join([language, *rest])}" if rest else f"values-{language}"


def main() -> None:
    web = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT.parent / "ChessCam"
    locales = web / "src/i18n/locales"

    def load(path: Path) -> dict[str, str]:
        data = json.loads(path.read_text(encoding="utf8"))
        return {k: v for k, v in flatten({s: data[s] for s in SECTIONS if s in data}).items() if k not in SKIPPED}

    english = load(locales / "en.json")
    order = {key: list(dict.fromkeys(PLACEHOLDER.findall(text))) for key, text in english.items()}
    for path in sorted(locales.glob("*.json")):
        strings = {key: text for key, text in load(path).items() if key in english}
        lines = [f'    <string name="{key}">{convert(text, order[key])}</string>' for key, text in strings.items()]
        target = RES / folder(path.stem) / "strings.xml"
        target.parent.mkdir(parents=True, exist_ok=True)
        header = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by scripts/sync_strings.py: do not edit -->\n'
        target.write_text(f'{header}<resources xmlns:tools="http://schemas.android.com/tools" tools:ignore="UnusedResources,TypographyEllipsis">\n' + "\n".join(lines) + "\n</resources>\n", encoding="utf8")
        print(f"{path.stem}: {len(strings)} strings")


if __name__ == "__main__":
    main()

"""Create a 剪映 (JianyingPro) draft with the silent promo video and its subtitles, ready for 文本朗读.

    <venv>\\python.exe make_jianying_draft.py <package_dir> [drafts_dir]

Needs pyJianYingDraft (pip install pyJianYingDraft). drafts_dir defaults to 剪映's own draft folder.
The voice itself is generated inside 剪映 (select the subtitles, 朗读); drafts cannot carry that step.
"""
import os
import sys

import pyJianYingDraft as draft
from pyJianYingDraft import ClipSettings, TextBackground, TextBorder, TextStyle, TrackSpec, TrackType, trange

package = sys.argv[1]
drafts_dir = sys.argv[2] if len(sys.argv) > 2 else os.path.join(
    os.environ["LOCALAPPDATA"], "JianyingPro", "User Data", "Projects", "com.lveditor.draft")
if not os.path.isdir(drafts_dir):
    sys.exit(f"没找到剪映草稿文件夹：{drafts_dir}（先打开一次剪映，或在剪映 设置 → 草稿位置 里查看后作为第二个参数传入）")

video = os.path.join(package, "督办宣传片_纯画面_无配音.mp4")
srt = os.path.join(package, "字幕.srt")

folder = draft.DraftFolder(drafts_dir)
script = folder.create_draft("督办宣传片", 1080, 1920, fps=30, allow_replace=True)
script.append_track(TrackSpec(TrackType.video, "画面"))

material = draft.VideoMaterial(video)
script.add_segment(draft.VideoSegment(material, trange(0, material.duration)), "画面")

# Subtitles in the app's paper look: dark ink on a cream card, placed in the upper-middle of the
# frame so Douyin's bottom bar and right-hand buttons never cover them.
style = TextStyle(size=9, bold=True, color=(0.17, 0.15, 0.13), align=1, auto_wrapping=True)
reference = draft.TextSegment(
    "样式参考", trange(0, 1_000_000), style=style,
    background=TextBackground(color="#FBF7EE", alpha=0.95, round_radius=0.3, height=0.18, width=0.18),
    border=TextBorder(color=(0.98, 0.97, 0.93), width=20.0),
)
script.import_srt(srt, "字幕", style_reference=reference, clip_settings=ClipSettings(transform_y=-0.42))
script.save()
print(f"已生成草稿：{os.path.join(drafts_dir, '督办宣传片')}")

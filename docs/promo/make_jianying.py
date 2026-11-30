"""Build a silent, CapCut (剪映)-ready version of the promo with an SRT the editor can voice.

    python make_jianying.py <work_dir> <out_dir>

<work_dir>/frames holds the captioned scenes, <work_dir>/frames_clean the same scenes without
the subtitle box. Scene lengths come from the line lengths at an ordinary TTS pace, so the voice
the editor generates from the SRT fits; any scene can still be stretched in the editor.
"""
import os
import subprocess
import sys

FFMPEG = r"D:\msys64\ucrt64\bin\ffmpeg.exe"
FPS = 30

LINES = [
    "群消息一刷就没，作业又忘交了？",
    "试试督办，替你记，替你催。",
    "微信、QQ 一来通知，它自动看出哪些是要你做的事。",
    "弹个小卡片问你，点一下，就记下了。",
    "记下的事挂在锁屏上，亮屏就看见，下节课和考试倒计时也在。",
    "教务课表一键导入，上课前十五分钟准时提醒。",
    "数据只存在你手机里，完全开源，免费下载。",
]
SWITCH = {1: 0.45, 3: 0.40, 4: 0.55, 6: 0.45}
CHARS_PER_SECOND = 4.2
BREATH = 0.5
TAIL = {7: 1.2}

work, out_dir = sys.argv[1], sys.argv[2]
os.makedirs(out_dir, exist_ok=True)
clips = os.path.join(work, "clips_jy")
os.makedirs(clips, exist_ok=True)


def spoken_length(text: str) -> float:
    units = sum(1 for c in text if "\u4e00" <= c <= "\u9fff") + sum(0.5 for c in text if c.isascii() and c.isalnum())
    return round(units / CHARS_PER_SECOND + BREATH, 2)


lengths = [spoken_length(t) + TAIL.get(i, 0.0) for i, t in enumerate(LINES, start=1)]


def srt_time(t: float) -> str:
    ms = int(round(t * 1000))
    return f"{ms // 3600000:02d}:{ms // 60000 % 60:02d}:{ms // 1000 % 60:02d},{ms % 1000:03d}"


def build(frames_dir: str, name: str) -> str:
    parts = []
    for n, length in enumerate(lengths, start=1):
        frames_n = int(round(length * FPS))
        push = (f"scale=2160:3840,zoompan=z='1+0.045*on/{frames_n}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'"
                f":d=1:s=1080x1920:fps={FPS},format=yuv420p")
        inputs = ["-loop", "1", "-framerate", str(FPS), "-t", str(length), "-i", os.path.join(frames_dir, f"s{n}a.png")]
        if n in SWITCH:
            inputs += ["-loop", "1", "-framerate", str(FPS), "-t", str(length), "-i", os.path.join(frames_dir, f"s{n}b.png")]
            video = f"[0][1]xfade=transition=fade:duration=0.25:offset={length * SWITCH[n]:.2f},{push}[v]"
        else:
            video = f"[0]{push}[v]"
        out = os.path.join(clips, f"{name}_{n}.mp4")
        # A silent stereo track keeps every player and editor happy.
        subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", *inputs,
                        "-f", "lavfi", "-t", str(length), "-i", "anullsrc=r=44100:cl=stereo",
                        "-filter_complex", video, "-map", "[v]", "-map", f"{len(inputs) // 8}:a",
                        "-t", str(length), "-r", str(FPS), "-c:v", "libx264", "-preset", "medium", "-crf", "18",
                        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "128k", out], check=True)
        parts.append(f"file '{out}'")
    listing = os.path.join(clips, f"{name}.txt")
    with open(listing, "w", encoding="utf-8") as f:
        f.write("\n".join(parts) + "\n")
    final = os.path.join(out_dir, f"{name}.mp4")
    subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i", listing,
                    "-c", "copy", "-movflags", "+faststart", final], check=True)
    return final


print(build(os.path.join(work, "frames"), "督办宣传片_带字幕_无配音"))
print(build(os.path.join(work, "frames_clean"), "督办宣传片_纯画面_无配音"))

t = 0.0
with open(os.path.join(out_dir, "字幕.srt"), "w", encoding="utf-8-sig") as f:
    for i, (text, length) in enumerate(zip(LINES, lengths), start=1):
        spoken = length - TAIL.get(i, 0.0)
        f.write(f"{i}\n{srt_time(t + 0.1)} --> {srt_time(t + spoken - 0.15)}\n{text}\n\n")
        t += length
with open(os.path.join(out_dir, "配音文案.txt"), "w", encoding="utf-8") as f:
    f.write("\n".join(LINES) + "\n")
print(f"total {sum(lengths):.1f}s, scenes " + ", ".join(f"{x:.1f}" for x in lengths))

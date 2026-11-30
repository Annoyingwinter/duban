"""Assemble the vertical promo video from rendered scene frames and the Manbo voice-over.

    python make_video.py <work_dir>

<work_dir> holds frames/sNa.png, frames/sNb.png (optional second state) and voN.wav.
Each scene lasts as long as its line (sped up a little) plus a short breath; two-state scenes
cross-fade to the second state part-way through, and every scene slowly pushes in.
"""
import json
import os
import subprocess
import sys

FFMPEG = r"D:\msys64\ucrt64\bin\ffmpeg.exe"
FFPROBE = r"D:\msys64\ucrt64\bin\ffprobe.exe"
TEMPO = 1.12
PAD = 0.35
FPS = 30

# scene number -> fraction of the scene at which the second state fades in (None: single state)
SCENES = {1: 0.45, 2: None, 3: 0.40, 4: 0.55, 5: None, 6: 0.45, 7: None}
TAIL = {7: 1.2}  # hold the last frame a little longer for the call to action

work = sys.argv[1] if len(sys.argv) > 1 else r"E:\out\duban_promo"
frames = os.path.join(work, "frames")
clips = os.path.join(work, "clips")
os.makedirs(clips, exist_ok=True)


def duration(path: str) -> float:
    out = subprocess.run([FFPROBE, "-v", "error", "-show_entries", "format=duration", "-of", "json", path],
                         capture_output=True, text=True, check=True).stdout
    return float(json.loads(out)["format"]["duration"])


listing = []
total = 0.0
for n, switch in SCENES.items():
    vo = os.path.join(work, f"vo{n}.wav")
    length = round(duration(vo) / TEMPO + PAD + TAIL.get(n, 0.0), 2)
    total += length
    frames_n = int(round(length * FPS))
    # Upscale first so the slow push-in does not jitter on whole-pixel steps.
    push = (f"scale=2160:3840,zoompan=z='1+0.045*on/{frames_n}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)'"
            f":d=1:s=1080x1920:fps={FPS},format=yuv420p")
    inputs = ["-loop", "1", "-framerate", str(FPS), "-t", str(length), "-i", os.path.join(frames, f"s{n}a.png")]
    if switch is None:
        video = f"[0]{push}[v]"
        audio_index = 1
    else:
        inputs += ["-loop", "1", "-framerate", str(FPS), "-t", str(length), "-i", os.path.join(frames, f"s{n}b.png")]
        video = f"[0][1]xfade=transition=fade:duration=0.25:offset={length * switch:.2f},{push}[v]"
        audio_index = 2
    inputs += ["-i", vo]
    audio = (f"[{audio_index}]atempo={TEMPO},aresample=44100,pan=stereo|c0=c0|c1=c0,"
             f"apad=whole_dur={length}[a]")
    out = os.path.join(clips, f"c{n}.mp4")
    subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", *inputs,
                    "-filter_complex", f"{video};{audio}", "-map", "[v]", "-map", "[a]",
                    "-t", str(length), "-r", str(FPS), "-c:v", "libx264", "-preset", "medium", "-crf", "18",
                    "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "160k", out], check=True)
    listing.append(f"file '{out}'")
    print(f"scene {n}: {length:.2f}s", flush=True)

concat = os.path.join(clips, "list.txt")
with open(concat, "w", encoding="utf-8") as f:
    f.write("\n".join(listing) + "\n")
final = os.path.join(work, "duban_douyin.mp4")
subprocess.run([FFMPEG, "-hide_banner", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i", concat,
                "-c", "copy", "-movflags", "+faststart", final], check=True)
print(f"done {final} total {total:.1f}s")

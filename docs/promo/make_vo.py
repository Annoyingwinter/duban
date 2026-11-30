"""Synthesise every voice-over line with the Manbo voice in one model load.

Run with the TTS environment:
    E:\\manbo-tts\\.venv\\Scripts\\python.exe make_vo.py <out_dir>
"""
import os
import sys

os.environ["GENIE_DATA_DIR"] = r"E:\manbo-tts\GenieData"

import numpy as np
import onnx
import onnxruntime

import genie_tts.ModelManager as _mm


def _load_with_fp32_file(onnx_path, fp16_bin_path, providers, sess_options=None):
    # Same workaround as E:\manbo-tts\manbo.py: in-memory fp16 conversion fails on this machine.
    fp32_bin = fp16_bin_path.replace("_fp16.bin", "_fp32.bin")
    if not os.path.exists(fp32_bin):
        np.fromfile(fp16_bin_path, dtype=np.float16).astype(np.float32).tofile(fp32_bin)
    proto = onnx.load(onnx_path, load_external_data=False)
    for tensor in proto.graph.initializer:
        if tensor.data_location == onnx.TensorProto.EXTERNAL:
            for entry in tensor.external_data:
                if entry.key == "location":
                    entry.value = os.path.basename(fp32_bin)
    tmp = onnx_path[:-5] + "_fp32data.onnx"
    onnx.save_model(proto, tmp)
    return onnxruntime.InferenceSession(tmp, providers=providers, sess_options=sess_options)


_mm.load_session_with_fp16_conversion = _load_with_fp32_file

import genie_tts as genie

LINES = [
    "群消息一刷就没，作业又忘交了？曼波！",
    "试试督办，替你记，替你催。",
    "微信QQ一来通知，它自动看出哪些是要你做的事。",
    "弹个小卡片问你，点一下，就记下了。",
    "记下的事挂在锁屏上，亮屏就看见，下节课和考试倒计时也在。",
    "教务课表一键导入，上课前十五分钟准时提醒。",
    "数据只存在你手机里，完全开源，免费下载，曼波！",
]

out_dir = sys.argv[1] if len(sys.argv) > 1 else r"E:\out"
os.makedirs(out_dir, exist_ok=True)

genie.load_character("manbo", r"E:\manbo-tts\manbo\onnx", "zh")
genie.set_reference_audio("manbo", r"E:\manbo-tts\ref\ref.wav", "今天没什么事，就随便聊两句，你别嫌我啰嗦。", language="zh")
for i, text in enumerate(LINES, start=1):
    path = os.path.join(out_dir, f"vo{i}.wav")
    genie.tts(character_name="manbo", text=text, play=False, save_path=path)
    print(f"OK {path}", flush=True)

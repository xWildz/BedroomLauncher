"""Cuts the presents (and their shadow) out of the last moment of Santa's video, as a see-through 1080p picture the
app lays over the fire. Same pixels as the video, so they don't jump.   python presents.py workdir FIRST COUNT out.png"""
import subprocess, sys
import cv2, numpy as np
work, first, count, out = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
def frame(santa, i):
    b = subprocess.run(["./compose", "hearth.bin", "fire.vol", "fire.spk", str(first), str(i + 1), "0", santa, "1", str(i)], cwd=work, stdout=subprocess.PIPE, check=True).stdout
    return np.frombuffer(b, np.uint8).reshape(2160, 3840, 3)
half = lambda x: cv2.resize(x, (1920, 1080), interpolation=cv2.INTER_AREA).astype(np.float32)
with_, without = [], []
import os
os.makedirs(work + "/none", exist_ok=True)
for i in range(count - 40, count, 8):          # average a few frames, so the flicker of one moment isn't baked in
    with_.append(half(frame("visit", i))); without.append(half(frame("none", i)))
C, B = np.mean(with_, 0), np.mean(without, 0)
s = np.fromfile(f"{work}/visit/{count - 1:04d}.f", np.float32).reshape(1080, 1920, 5)
lum = s[..., :3].max(-1)
solid = (lum > 1e-4).astype(np.uint8)
solid = cv2.morphologyEx(solid, cv2.MORPH_CLOSE, np.ones((5, 5), np.uint8))
box = np.zeros((1080, 1920), np.float32); box[:, 1100:] = 1
a = np.where(solid > 0, np.clip(s[..., 3], 0, 1), 0)
sh = np.clip(1 - (cv2.GaussianBlur(C, (0, 0), 2).sum(-1) + 3) / (cv2.GaussianBlur(B, (0, 0), 2).sum(-1) + 3), 0, 1)
sh = np.where(sh > .02, sh, 0) * (1 - (solid > 0))
A = (a + (1 - a) * sh) * box
col = np.where((solid > 0)[..., None], np.clip((C - (1 - a[..., None]) * B) / np.maximum(a[..., None], .05), 0, 255), 0)
cv2.imwrite(out, np.dstack([col[..., ::-1], A * 255]).clip(0, 255).astype(np.uint8))

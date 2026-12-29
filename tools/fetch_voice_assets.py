#!/usr/bin/env python3
"""拉取并校验 `voice` 风味所需离线语音资产（方案 6.14.2）。

只使用 Python 标准库；下载先写 `.part`，SHA-256 与字节数校验通过后再原子替换目标文件。
- 运行时：sherpa-onnx 2.0.1 官方 AAR（Apache-2.0）→ app/libs/voice/sherpa-onnx-2.0.1.aar
- 中文流式小模型：sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01（Apache-2.0）
  → app/src/voice/assets/voice/zh/model.int8.onnx 与 tokens.txt

用法（在仓库根目录执行）：
    python tools/fetch_voice_assets.py           # 缺失或校验不符时下载 / 重新解压
    python tools/fetch_voice_assets.py --check   # 只校验，不下载（CI / 打包前检查）
    python tools/fetch_voice_assets.py --force   # 无条件重新下载

说明：大文件不随仓库分发；`standard` 风味构建不依赖本脚本，仅 `voice` 风味需要。
"""

from __future__ import annotations

import argparse
import hashlib
import os
import shutil
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent

AAR_URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.1/sherpa-onnx-2.0.1.aar"
AAR_SIZE = 49_441_341
AAR_SHA256 = "a8d09d1d32f3eb8520482c6d3d43fae674681c5b050385967c70a3c2c9bf0ee7"
AAR_DEST = ROOT / "app" / "libs" / "voice" / "sherpa-onnx-2.0.1.aar"

MODEL_NAME = "sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01"
MODEL_URL = (
    "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"
    f"{MODEL_NAME}.tar.bz2"
)
MODEL_ARCHIVE_SIZE = 21_264_113
MODEL_ARCHIVE_SHA256 = "b3b309f7ce4a737195fcc6963ea19b0653a7d3401580af5ae0d3e284cbb71f0b"
ASSET_DIR = ROOT / "app" / "src" / "voice" / "assets" / "voice" / "zh"
MODEL_FILES = {
    "model.int8.onnx": (26_342_340, "68c9c943840f7d9cf3e8a4970ba50f404feb5277f611fa82b7e72267786fa84a"),
    "tokens.txt": (13_366, "6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd"),
}


def sha256_of(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def verify(path: Path, size: int, sha256: str) -> bool:
    if not path.is_file():
        return False
    if path.stat().st_size != size:
        return False
    return sha256_of(path) == sha256


def download(url: str, dest: Path, size: int, sha256: str) -> None:
    dest.parent.mkdir(parents=True, exist_ok=True)
    part = dest.with_name(dest.name + ".part")
    print(f"下载 {url}")
    request = urllib.request.Request(url, headers={"User-Agent": "qingci-fetch-voice-assets/1.0"})
    with urllib.request.urlopen(request, timeout=120) as resp, part.open("wb") as out:
        shutil.copyfileobj(resp, out, length=1024 * 1024)
    actual_size = part.stat().st_size
    actual_sha = sha256_of(part)
    if actual_size != size or actual_sha != sha256:
        part.unlink(missing_ok=True)
        raise SystemExit(
            f"校验失败：{dest.name} 期望 {size} 字节 / {sha256}，实际 {actual_size} 字节 / {actual_sha}"
        )
    os.replace(part, dest)
    shown = dest.relative_to(ROOT) if dest.is_relative_to(ROOT) else dest.name
    print(f"已写入 {shown}（{actual_size:,} 字节）")


def extract_model(archive: Path) -> None:
    ASSET_DIR.mkdir(parents=True, exist_ok=True)
    with tarfile.open(archive, "r:bz2") as tar:
        for name, (size, sha) in MODEL_FILES.items():
            member = next((m for m in tar.getmembers() if m.isfile() and m.name.endswith("/" + name)), None)
            if member is None:
                raise SystemExit(f"模型包缺少 {name}")
            src = tar.extractfile(member)
            if src is None:
                raise SystemExit(f"无法读取模型包中的 {name}")
            dest = ASSET_DIR / name
            part = dest.with_name(dest.name + ".part")
            with src, part.open("wb") as out:
                shutil.copyfileobj(src, out, length=1024 * 1024)
            if not verify(part, size, sha):
                part.unlink(missing_ok=True)
                raise SystemExit(f"模型文件校验失败：{name}")
            os.replace(part, dest)
            print(f"已解压 {dest.relative_to(ROOT)}（{size:,} 字节）")


def model_assets_ok() -> bool:
    return all(verify(ASSET_DIR / name, size, sha) for name, (size, sha) in MODEL_FILES.items())


def main() -> int:
    parser = argparse.ArgumentParser(description="拉取并校验 voice 风味离线语音资产")
    parser.add_argument("--check", action="store_true", help="只校验，不下载")
    parser.add_argument("--force", action="store_true", help="无条件重新下载")
    args = parser.parse_args()

    aar_ok = verify(AAR_DEST, AAR_SIZE, AAR_SHA256)
    assets_ok = model_assets_ok()

    if args.check:
        if aar_ok and assets_ok:
            print("voice 语音资产校验通过：AAR 与模型文件均存在且 SHA-256 一致。")
            return 0
        if not aar_ok:
            print(f"缺失或校验不符：{AAR_DEST.relative_to(ROOT)}")
        if not assets_ok:
            print(f"缺失或校验不符：{ASSET_DIR.relative_to(ROOT)}/model.int8.onnx、tokens.txt")
        print("请运行：python tools/fetch_voice_assets.py")
        return 1

    if args.force or not aar_ok:
        download(AAR_URL, AAR_DEST, AAR_SIZE, AAR_SHA256)
    else:
        print(f"跳过（已校验）：{AAR_DEST.relative_to(ROOT)}")

    if args.force or not assets_ok:
        scratch = ROOT / "build" / "voice-assets"
        scratch.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="qingci-voice-", dir=scratch) as tmp:
            archive = Path(tmp) / f"{MODEL_NAME}.tar.bz2"
            download(MODEL_URL, archive, MODEL_ARCHIVE_SIZE, MODEL_ARCHIVE_SHA256)
            extract_model(archive)
    else:
        print(f"跳过（已校验）：{ASSET_DIR.relative_to(ROOT)}/model.int8.onnx、tokens.txt")

    print("完成：voice 风味离线语音资产已就绪。")
    return 0


if __name__ == "__main__":
    sys.exit(main())

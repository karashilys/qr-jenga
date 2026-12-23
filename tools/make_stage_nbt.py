# /// script
# dependencies = ["nbtlib"]
# ///
"""ステージ(stage.nbt)を生成する。

jarに同梱するステージになる。config.yml の既定値
(qr-origin [24,1,24]、deck-spot [0,25,0]、turn-spot [0,1,20])に合わせた配置にする。

使い方: uv run tools/make_stage_nbt.py [出力先]
"""
from __future__ import annotations

import sys
from pathlib import Path

import nbtlib
from nbtlib import Compound, Int, List, String

SIZE_X = 48
SIZE_Y = 30
SIZE_Z = 48
CENTER = 24
AREA_HALF = 16  # QR領域(33四方)の中心からの距離
DECK_HALF = 5  # 待機所(11四方)の中心からの距離
DECK_FLOOR_Y = 25
QR_FLOOR_Y = 1
LIGHT_Y = QR_FLOOR_Y + 4  # 夜でもQRが読めるよう、QR領域の真上に光源を敷く高さ
LIGHT = "minecraft:light[level=15]"
DATA_VERSION = 4325


def build() -> dict[tuple[int, int, int], str]:
    """座標からブロック名への対応を作る。

    Returns:
        (x, y, z) をキー、ブロック名を値とする辞書。
    """
    blocks: dict[tuple[int, int, int], str] = {}
    for x in range(SIZE_X):
        for z in range(SIZE_Z):
            blocks[(x, 0, z)] = "minecraft:smooth_stone"
            in_area = abs(x - CENTER) <= AREA_HALF and abs(z - CENTER) <= AREA_HALF
            blocks[(x, QR_FLOOR_Y, z)] = "minecraft:white_concrete" if in_area else "minecraft:stone_bricks"
            if in_area:
                blocks[(x, LIGHT_Y, z)] = LIGHT
    # 待機所: 床、壁、縁の目印
    for dx in range(-DECK_HALF, DECK_HALF + 1):
        for dz in range(-DECK_HALF, DECK_HALF + 1):
            x, z = CENTER + dx, CENTER + dz
            blocks[(x, DECK_FLOOR_Y, z)] = "minecraft:barrier"
            if abs(dx) == DECK_HALF or abs(dz) == DECK_HALF:
                for y in range(DECK_FLOOR_Y + 1, DECK_FLOOR_Y + 4):
                    blocks[(x, y, z)] = "minecraft:barrier"
                if abs(dx) == DECK_HALF and abs(dz) == DECK_HALF:
                    blocks[(x, DECK_FLOOR_Y, z)] = "minecraft:pearlescent_froglight"
    return blocks


def palette_entry(state: str) -> Compound:
    """「名前[キー=値,...]」の形のブロック状態を、パレットの要素にする。

    Args:
        state: ブロック状態(例: minecraft:light[level=15])。

    Returns:
        Name と、あれば Properties を持つ Compound。
    """
    if "[" not in state:
        return Compound({"Name": String(state)})
    name, props = state.rstrip("]").split("[", 1)
    properties = dict(kv.split("=", 1) for kv in props.split(","))
    return Compound({
        "Name": String(name),
        "Properties": Compound({k: String(v) for k, v in properties.items()}),
    })


def main() -> None:
    """ストラクチャーNBTを書き出す。"""
    out = Path(sys.argv[1] if len(sys.argv) > 1 else "src/main/resources/stage.nbt")
    blocks = build()
    palette_names = sorted(set(blocks.values()))
    index = {name: i for i, name in enumerate(palette_names)}
    root = Compound(
        {
            "DataVersion": Int(DATA_VERSION),
            "size": List[Int]([Int(SIZE_X), Int(SIZE_Y), Int(SIZE_Z)]),
            "palette": List[Compound]([palette_entry(n) for n in palette_names]),
            "blocks": List[Compound](
                [
                    Compound({"pos": List[Int]([Int(x), Int(y), Int(z)]), "state": Int(index[name])})
                    for (x, y, z), name in sorted(blocks.items())
                ]
            ),
            "entities": List[Compound]([]),
        }
    )
    out.parent.mkdir(parents=True, exist_ok=True)
    nbtlib.File(root, gzipped=True).save(out)
    print(f"{out}: {len(blocks)} blocks")


if __name__ == "__main__":
    main()

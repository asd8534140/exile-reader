#!/usr/bin/env python3
"""Create an in-place walk cycle by articulating the existing neutral sprite.
Requires Pillow, numpy and scipy. The input and output are the App's own atlas.
"""
import argparse
import json
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
from scipy.ndimage import map_coordinates

SIZE = 192
Y, X = np.mgrid[:SIZE, :SIZE].astype(np.float32)
COUNT = 24
LEFT = ((78, 152), (96.8, 152), (97, 158), (97, 166), (96, 181), (80, 183), (79, 170))
RIGHT = ((97.2, 152), (115, 152), (115, 162), (114, 174), (112, 183), (97, 183), (97, 168))


def mask(points):
    canvas = Image.new("L", (SIZE * 4, SIZE * 4))
    ImageDraw.Draw(canvas).polygon([(round(x*4), round(y*4)) for x, y in points], fill=255)
    return np.asarray(canvas.resize((SIZE, SIZE), Image.Resampling.LANCZOS)) / 255


def warp(layer, dx, dy):
    """Inverse-map a premultiplied layer. Each layer has its own joints and travel."""
    sample = np.stack([map_coordinates(layer[:, :, i], [Y-dy, X-dx], order=1,
                                       mode="constant", cval=0, prefilter=False) for i in range(4)], axis=-1)
    alpha = sample[:, :, 3:4]
    sample[:, :, :3] = np.divide(sample[:, :, :3], alpha, out=np.zeros_like(sample[:, :, :3]), where=alpha>1e-5)
    return Image.fromarray(np.clip(np.rint(sample*255), 0, 255).astype(np.uint8), "RGBA")


def weight(x, y, sx, sy):
    return np.exp(-0.5 * (((X-x)/sx)**2 + ((Y-y)/sy)**2))


def frame(neutral, layers, index):
    # Opposite swing phases. The planted shoe tracks the original floor line.
    amplitude = min(1.0, index/3, (COUNT-1-index)/3)
    p = index * 2*np.pi/12
    stride = np.sin(p)
    left_lift = max(0, np.cos(p)) * amplitude
    right_lift = max(0, -np.cos(p)) * amplitude
    hip_to_ankle = np.clip((Y-152)/25, 0, 1)
    knee = np.maximum(0, 1-np.abs(Y-165)/12)
    body, left, right = layers
    if amplitude==0:
        return neutral.copy()
    out = Image.new("RGBA", neutral.size)
    for layer, direction, lift in ((left,-1,left_lift),(right,1,right_lift)):
        sweep = direction * (6.5*stride*amplitude*hip_to_ankle + 1.7*lift*knee)
        rise = -lift*(7.5*hip_to_ankle + knee*1.5)
        out.alpha_composite(warp(layer, sweep, rise))

    # Keep the face stable. Move each sleeve independently, then give the hair tips
    # and the two sides of the skirt a different phase so they follow the steps.
    hair_l = weight(49,147,16,22)
    hair_r = weight(145,147,16,22)
    sleeve_l = weight(86,120,6.6,11)
    sleeve_r = weight(109,119,7.0,11)
    skirt_l = weight(73,145,15,7)
    skirt_r = weight(122,145,15,7)
    follow = np.sin(p-0.75)
    shift = amplitude*(2.6*follow*hair_l + 3.0*follow*hair_r
                       -2.6*stride*sleeve_l + 2.5*stride*sleeve_r
                       +2.1*follow*(skirt_l+skirt_r))
    height = amplitude*(0.9*np.sin(2*p)*weight(97,120,29,31)
                        -3.0*stride*sleeve_l + 3.2*stride*sleeve_r
                        +1.4*follow*(skirt_l-skirt_r))
    out.alpha_composite(warp(body, shift, height))
    return out


def build(folder):
    manifest = folder / "manifest.json"
    data = json.loads(manifest.read_text())
    idle = data["actions"]["idle"]
    x, y, w, h = idle["frames"][0]["rect"]
    if (w,h)!=(SIZE,SIZE):
        raise ValueError("Expected the original 192 px sprite")
    neutral = Image.open(folder / idle["pages"][0]["file"]).convert("RGBA").crop((x,y,x+w,y+h))
    texture = np.asarray(neutral).astype(np.float32) / 255
    texture[:, :, :3] *= texture[:, :, 3:4]
    left_mask, right_mask = mask(LEFT), mask(RIGHT)
    # Only cut the visible socks and shoes. Keep the intact dress over the hips.
    leg_mask = np.clip((Y-154)/4,0,1)
    left_mask *= leg_mask
    right_mask *= leg_mask
    layers = [texture * m[...,None] for m in (1-np.maximum(left_mask,right_mask),left_mask,right_mask)]
    atlas = Image.new("RGBA",(SIZE*6,SIZE*4))
    frames=[]
    for i in range(COUNT):
        x,y=i%6*SIZE,i//6*SIZE
        atlas.alpha_composite(frame(neutral,layers,i),(x,y))
        frames.append({"page":0,"rect":[x,y,SIZE,SIZE],"duration_ms":80})
    atlas.save(folder/"walk_in_place-0.webp",lossless=True,method=6)
    data["actions"]["walk_in_place"]={
        "mode":"once","duration_ms":COUNT*80,
        "pages":[{"file":"walk_in_place-0.webp","width":atlas.width,"height":atlas.height}],
        "frames":frames
    }
    manifest.write_text(json.dumps(data,ensure_ascii=False,indent=2)+"\n")


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("atlas",type=Path)
    build(parser.parse_args().atlas)

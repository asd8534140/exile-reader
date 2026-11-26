#!/usr/bin/env python3
"""Export all installed atlas actions, keeping manifests' frame order and timing."""
import argparse
import html
import json
from pathlib import Path
import zipfile

from PIL import Image, ImageDraw, ImageFont

BACKGROUND="#2b211f"
LETTER="#feeee0"


def read_frames(folder, action):
    pages = [Image.open(folder / page["file"]).convert("RGBA") for page in action["pages"]]
    for frame in action["frames"]:
        x, y, w, h = frame["rect"]
        yield pages[frame["page"]].crop((x,y,x+w,y+h)), frame["duration_ms"]


def image_for_preview(frame,size,margin=0):
    canvas=Image.new("RGBA",(size,size+margin),BACKGROUND)
    canvas.alpha_composite(frame.resize((size,size),Image.Resampling.LANCZOS),(0,margin))
    return canvas.convert("RGB")


def save_gif(path, frames, durations, loop):
    # GIF stores centiseconds. Quantize cumulative boundaries so drift stays below 5 ms.
    elapsed=0
    times=[]
    for interval in durations:
        before=round(elapsed/10)
        elapsed+=interval
        times.append(10*(round(elapsed/10)-before))
    options={"loop":0} if loop else {}
    frames[0].save(path,save_all=True,append_images=frames[1:],duration=times,disposal=2,**options)


def export(assets, out, font_path):
    out.mkdir(parents=True,exist_ok=True)
    folder=assets/"orange-maid"
    actions=json.loads((folder/"manifest.json").read_text())["actions"]
    labels=dict(line.split("\t",1) for line in (assets/"actions-zh.tsv").read_text().splitlines())
    if set(actions)!=set(labels):
        raise ValueError("Each installed action needs exactly one label")
    gifs=out/"actions"
    gifs.mkdir(exist_ok=True)
    end_frame=next(read_frames(folder,actions["idle"]))[0]
    end_frame.save(out/"neutral.png")
    font=ImageFont.truetype(font_path,18)
    all_frames, all_times, cards=[],[],[]
    for index,(name,action) in enumerate(actions.items(),1):
        clip=list(read_frames(folder,action))
        frames=[image_for_preview(frame,280) for frame,_ in clip]
        timeline=[ms for _,ms in clip]
        if action["mode"]!="loop" or name=="jelly_bounce":
            frames.append(image_for_preview(end_frame,280))
            timeline.append(650)
        save_gif(gifs/(name+".gif"),frames,timeline,True)
        for (frame,ms) in clip:
            drawn=image_for_preview(frame,232,34)
            ImageDraw.Draw(drawn).text((116,16),labels[name],anchor="mm",font=font,fill=LETTER,language="zh-Hant")
            all_frames.append(drawn)
            all_times.append(ms)
        cards.append(f'<article><h2>{html.escape(labels[name])}</h2><img loading="lazy" src="actions/{name}.gif" alt="{html.escape(labels[name])}"></article>')
    save_gif(out/"OrangeMaid-All-Motions.gif",all_frames,all_times,True)
    (out/"index.html").write_text("""<!doctype html><html lang="zh-Hant"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>橘髮女僕動作預覽</title>
<style>body{background:#221918;color:#feeee0;font:16px system-ui;margin:24px}
main{display:grid;grid-template-columns:repeat(auto-fit,minmax(138px,1fr));gap:12px}article{background:#2b211f;border-radius:12px;text-align:center}
h2{font-size:16px}img{width:100%;max-width:280px;display:block;margin:auto}</style><h1>橘髮女僕 · 30 個動作</h1><main>"""
        +"".join(cards)+"</main></html>")
    with zipfile.ZipFile(out/"OrangeMaid-All-Motions.zip","w",zipfile.ZIP_DEFLATED) as archive:
        archive.write(out/"index.html","index.html")
        for item in sorted(gifs.glob("*.gif")): archive.write(item,"actions/"+item.name)


if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("pet_assets",type=Path)
    parser.add_argument("output",type=Path)
    parser.add_argument("--font",required=True)
    args=parser.parse_args()
    export(args.pet_assets,args.output,args.font)

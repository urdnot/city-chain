"""Generate API24-25 launcher PNGs from the existing adaptive layers."""
from pathlib import Path
import argparse,json,hashlib
import xml.etree.ElementTree as ET
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from generate_icons import ROOT,PROJECT,ANDROID,renderer,render,svg_text,normalize

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--chrome');parser.add_argument('--previews',type=Path,default=PROJECT/'build/design-previews/adaptive-icon-connect-to-project');args=parser.parse_args()
    previews=args.previews.resolve();previews.mkdir(parents=True,exist_ok=True)
    drawables=ROOT/'android/drawable'
    fg=ET.parse(drawables/'citychain_foreground.xml').getroot();group=fg.find('group');path=group.find('path')
    bg=ET.parse(drawables/'citychain_background.xml').getroot();assert bg.find('group/path').get(f'{{{ANDROID}}}fillColor')=='#FFFFFF'
    assert path.get(f'{{{ANDROID}}}fillColor')=='#000000' and path.get(f'{{{ANDROID}}}fillType')=='evenOdd'
    scale=float(group.get(f'{{{ANDROID}}}scaleX'));assert scale==float(group.get(f'{{{ANDROID}}}scaleY'))
    translate=[float(group.get(f'{{{ANDROID}}}translateX')),float(group.get(f'{{{ANDROID}}}translateY'))]
    xml_svg=svg_text(path.get(f'{{{ANDROID}}}pathData'),108,scale,translate)
    # The renderer uses delivered VectorDrawable pathData/transform, not a copied logo.
    layer=render(renderer(args.chrome),xml_svg,previews/'legacy-foreground.png',1080,1080)
    _,_,windows=normalize(ROOT/'citychain-v3.svg')
    for window in windows:
        x,y=np.array(window['center'])*scale+translate;assert layer.getpixel((round(x*10),round(y*10)))[3]==0
    visible=layer.crop((180,180,900,900));outputs=[]
    board=Image.new('RGB',(650,210),'#E8E8E8');draw=ImageDraw.Draw(board);font=ImageFont.load_default(size=14)
    for i,(density,size) in enumerate([('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]):
        folder=ROOT/f'android/mipmap-{density}';folder.mkdir(exist_ok=True)
        for row,name in enumerate(['ic_launcher','ic_launcher_round']):
            card=Image.new('RGBA',visible.size,'white');card.alpha_composite(visible)
            mask=Image.new('L',visible.size);pen=ImageDraw.Draw(mask)
            if row:pen.ellipse((0,0,719,719),fill=255)
            else:pen.rounded_rectangle((0,0,719,719),radius=170,fill=255)
            card.putalpha(mask);card=card.resize((size,size),Image.Resampling.LANCZOS)
            target=folder/f'{name}.png';card.save(target)
            check=Image.open(target);assert check.size==(size,size) and check.mode=='RGBA'
            assert check.getpixel((0,0))[3]==0
            assert check.getpixel((size//2,size//2))[3]==255
            outputs.append({'path':target.relative_to(ROOT).as_posix(),'size':size,'sha256':hashlib.sha256(target.read_bytes()).hexdigest()})
            small=card.resize((64,64),Image.Resampling.LANCZOS);board.paste(small,(i*130+30,35+row*90),small)
        draw.text((i*130+15,10),f'{density} {size}px',fill='black',font=font)
    board.save(previews/'legacy-overview.png')
    (previews/'legacy-generation.json').write_text(json.dumps({'source_layers':[str(p.relative_to(ROOT)) for p in drawables.glob('citychain_*.xml')],'viewport':[18,18,90,90],'window_centres_checked':8,'outputs':outputs},indent=2))
    print(f'Generated and validated {len(outputs)} legacy PNGs.')

if __name__=='__main__':main()

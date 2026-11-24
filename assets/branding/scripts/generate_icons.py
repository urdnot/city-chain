"""Derive standalone Android/Play assets from citychain-v3.svg, without app edits."""
from pathlib import Path
import argparse,hashlib,io,json,math,os,re,shutil,struct,subprocess,tempfile
import xml.etree.ElementTree as ET
import numpy as np
from PIL import Image,ImageCms,ImageDraw,ImageFont

ROOT=Path(__file__).resolve().parents[1]
PROJECT=ROOT.parents[1]
ANDROID='http://schemas.android.com/apk/res/android'
SVG='http://www.w3.org/2000/svg'
ET.register_namespace('android',ANDROID)
ET.register_namespace('',SVG)
TOKEN=re.compile(r'[A-Za-z]|[-+]?(?:\d*\.\d+|\d+)(?:[eE][-+]?\d+)?')

def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def fmt(point):return ','.join(f'{float(v):.12g}' for v in point)
def evaluate(q,t):return (1-t)**3*q[0]+3*t*(1-t)**2*q[1]+3*t*t*(1-t)*q[2]+t**3*q[3]

def read_path(d,offset):
    tokens=TOKEN.findall(d);i=0;current=None;start=None;commands=[];pieces=[]
    while i<len(tokens):
        command=tokens[i];i+=1
        if command=='Z':
            commands.append('Z');pieces.append(np.array([current,start]));current=start;continue
        count={'M':2,'L':2,'C':6}.get(command)
        if count is None:raise ValueError(f'Unsupported source command: {command}')
        points=np.array(list(map(float,tokens[i:i+count]))).reshape(-1,2)+offset;i+=count
        commands.append(command+' '.join(fmt(p) for p in points))
        if command=='M':start=points[0]
        else:pieces.append(np.vstack([current,points]))
        current=points[-1]
    return ' '.join(commands),pieces

def bounds(pieces):
    values=[]
    for q in pieces:
        if len(q)==2:values.extend(q);continue
        ts=[0.,1.]
        for dim in [0,1]:
            a,b,c,d=q[:,dim]
            for r in np.roots(np.trim_zeros([-a+3*b-3*c+d,2*(a-2*b+c),b-a],'f')):
                if abs(r.imag)<1e-9 and 0<r.real<1:ts.append(float(r.real))
        values.extend(evaluate(q,t) for t in ts)
    points=np.array(values);return np.r_[points.min(0),points.max(0)]

def normalize(source):
    root=ET.parse(source).getroot();paths=[];black=[];windows=[]
    assert root.get('viewBox')=='0 0 200 280'
    for el in root.iter():
        tag=el.tag.split('}')[-1]
        assert tag in ['svg','g','path','rect']
        if tag!='path':
            assert not el.get('transform');continue
        transform=el.get('transform','');offset=np.zeros(2)
        if transform:
            m=re.fullmatch(r'translate\(\s*([-+\d.eE]+)[ ,]+([-+\d.eE]+)\s*\)',transform)
            assert m,transform
            offset=np.array([float(v) for v in m.groups()])
        d,pieces=read_path(el.get('d'),offset);paths.append(d)
        if el.get('fill')=='#000000':black.extend(pieces)
        else:
            assert el.get('fill')=='#FFFFFF'
            b=bounds(pieces);windows.append({'id':el.get('id'),'bounds':b.tolist(),'center':((b[:2]+b[2:])/2).tolist()})
    assert len(windows)==8 and len(paths)==13
    return ' '.join(paths),bounds(black),windows

def svg_text(d,size,scale=1,translate=(0,0),background=False,width=None,height=None):
    w=width or size;h=height or size
    bg=f'<rect width="{w}" height="{h}" fill="#FFFFFF"/>' if background else ''
    return f'<svg xmlns="{SVG}" width="{w}" height="{h}" viewBox="0 0 {w} {h}">{bg}<path fill="#000000" fill-rule="evenodd" transform="translate({translate[0]:.12g} {translate[1]:.12g}) scale({scale:.12g})" d="{d}"/></svg>'

def renderer(explicit):
    for candidate in [explicit,os.environ.get('CHROME_BIN'),shutil.which('chrome'),shutil.which('chromium'),
                      str(Path(os.environ.get('PROGRAMFILES','C:/Program Files'))/'Google/Chrome/Application/chrome.exe')]:
        if candidate and Path(candidate).is_file():return str(candidate)
    raise RuntimeError('Set --chrome or CHROME_BIN to a local Chrome/Chromium executable.')

def render(browser,svg,target,width,height):
    with tempfile.TemporaryDirectory(prefix='citychain-export-') as tmp:
        folder=Path(tmp);html=folder/'index.html';shot=folder/'screenshot.png'
        # Inline SVG avoids file loading races and viewport minimum-size clipping.
        el=ET.fromstring(svg);el.set('width',str(width));el.set('height',str(height))
        html.write_text('<html><head><style>html,body{margin:0;padding:0;background:transparent}svg{display:block}</style></head><body>'+ET.tostring(el,encoding='unicode')+'</body></html>',encoding='utf-8')
        subprocess.run([browser,'--headless=new','--disable-gpu','--hide-scrollbars','--no-first-run','--no-default-browser-check','--disable-background-networking','--force-device-scale-factor=1','--default-background-color=00000000',f'--user-data-dir={folder/"profile"}',f'--window-size={max(500,width)},{height+160}',f'--screenshot={shot}',html.as_uri()],check=True,capture_output=True,timeout=60)
        result=Image.open(shot).convert('RGBA').crop((0,0,width,height));result.save(target);return result

def vector(d,scale,tx,ty):
    r=ET.Element('vector',{f'{{{ANDROID}}}width':'108dp',f'{{{ANDROID}}}height':'108dp',f'{{{ANDROID}}}viewportWidth':'108',f'{{{ANDROID}}}viewportHeight':'108'})
    g=ET.SubElement(r,'group',{f'{{{ANDROID}}}scaleX':f'{scale:.12g}',f'{{{ANDROID}}}scaleY':f'{scale:.12g}',f'{{{ANDROID}}}translateX':f'{tx:.12g}',f'{{{ANDROID}}}translateY':f'{ty:.12g}'})
    ET.SubElement(g,'path',{f'{{{ANDROID}}}fillColor':'#000000',f'{{{ANDROID}}}fillType':'evenOdd',f'{{{ANDROID}}}pathData':d})
    return r

def write_xml(path,root):
    path.parent.mkdir(parents=True,exist_ok=True);ET.indent(root);ET.ElementTree(root).write(path,encoding='utf-8',xml_declaration=True)

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--chrome');parser.add_argument('--previews',type=Path,default=PROJECT/'build/design-previews/app-icon-adaptive-icon-google-play-icon');args=parser.parse_args()
    previews=args.previews.resolve();previews.mkdir(parents=True,exist_ok=True);browser=renderer(args.chrome)
    source=ROOT/'citychain-v3.svg'
    inputs={p.name:sha(p) for p in ROOT.iterdir() if p.is_file() and (p.name.startswith('citychain') or p.name=='concepts.png')}
    d,b,windows=normalize(source);w,h=b[2:]-b[:2];cx,cy=(b[:2]+b[2:])/2
    adaptive_scale=64/math.hypot(w,h);ax,ay=54-cx*adaptive_scale,54-cy*adaptive_scale
    play_scale=307.2/w;px,py=256-cx*play_scale,256-cy*play_scale
    assert h*play_scale<512 and math.hypot(w*adaptive_scale,h*adaptive_scale)<66
    normalized=svg_text(d,200,background=True,width=200,height=280)
    (previews/'normalized.svg').write_text(normalized)
    original=render(browser,source.read_text(),previews/'source.png',800,1120)
    converted=render(browser,normalized,previews/'normalized.png',800,1120)
    assert original.getchannel('A').getextrema()==(255,255)
    assert converted.getchannel('A').getextrema()==(255,255)
    a=np.asarray(original)[:,:,:3].mean(2)<128;bb=np.asarray(converted)[:,:,:3].mean(2)<128
    iou=float((a&bb).sum()/(a|bb).sum());assert iou>.999,'Export changed source silhouette'
    android=ROOT/'android';drawable=android/'drawable'
    for name in ['foreground','monochrome']:write_xml(drawable/f'citychain_{name}.xml',vector(d,adaptive_scale,ax,ay))
    bg=vector('M0,0 L108,0 L108,108 L0,108 Z',1,0,0);bg.find('group/path').set(f'{{{ANDROID}}}fillColor','#FFFFFF');write_xml(drawable/'citychain_background.xml',bg)
    for api in [26,33]:
        for name in ['ic_launcher','ic_launcher_round']:
            r=ET.Element('adaptive-icon');layers=['background','foreground']+(['monochrome'] if api==33 else [])
            for layer in layers:ET.SubElement(r,layer,{f'{{{ANDROID}}}drawable':f'@drawable/citychain_{layer}'})
            write_xml(android/f'mipmap-anydpi-v{api}/{name}.xml',r)
    # Render the geometry/transform read back from delivered VectorDrawable XML.
    vd=ET.parse(drawable/'citychain_foreground.xml').getroot();group=vd.find('group');path=group.find('path')
    s=float(group.get(f'{{{ANDROID}}}scaleX'));t=[float(group.get(f'{{{ANDROID}}}translateX')),float(group.get(f'{{{ANDROID}}}translateY'))]
    foreground=svg_text(path.get(f'{{{ANDROID}}}pathData'),108,s,t)
    (previews/'foreground.svg').write_text(foreground)
    fg=render(browser,foreground,previews/'foreground.png',1080,1080)
    assert (drawable/'citychain_foreground.xml').read_bytes()==(drawable/'citychain_monochrome.xml').read_bytes()
    alpha=np.asarray(fg)[:,:,3];assert alpha[0,0]==0
    for window in windows:
        x,y=np.array(window['center'])*s+t;assert alpha[round(y*10),round(x*10)]==0,window['id']
    yy,xx=np.where(alpha>0);radius=float(np.hypot((xx+.5)/10-54,(yy+.5)/10-54).max());assert radius<33
    play_svg=svg_text(d,512,play_scale,(px,py),True)
    play_big=render(browser,play_svg,previews/'play-large.png',1024,1024)
    play=play_big.resize((512,512),Image.Resampling.LANCZOS);white=Image.new('RGBA',(512,512),'white');white.alpha_composite(play);play=white
    icc=ImageCms.ImageCmsProfile(ImageCms.createProfile('sRGB')).tobytes()
    play_file=ROOT/'google-play-icon.png';play.save(play_file,icc_profile=icc)
    check=Image.open(play_file);assert check.size==(512,512) and check.mode=='RGBA' and check.getchannel('A').getextrema()==(255,255)
    assert struct.unpack('>IIBB',play_file.read_bytes()[16:26])==(512,512,8,6)
    assert 'sRGB' in ImageCms.getProfileDescription(ImageCms.ImageCmsProfile(io.BytesIO(check.info['icc_profile'])))
    assert play_file.stat().st_size<=1048576
    for xml in android.rglob('*.xml'):
        root=ET.parse(xml).getroot()
        if root.tag=='adaptive-icon':
            for el in root:
                ref=el.get(f'{{{ANDROID}}}drawable').split('/')[1];assert (drawable/f'{ref}.xml').is_file()
    visible=fg.crop((180,180,900,900))
    examples=[('Source',original)]
    for shape in ['circle','rounded']:
        card=Image.new('RGBA',(720,720),'white');card.alpha_composite(visible)
        mask=Image.new('L',card.size);draw=ImageDraw.Draw(mask)
        if shape=='circle':draw.ellipse((0,0,719,719),fill=255)
        else:draw.rounded_rectangle((0,0,719,719),radius=170,fill=255)
        card.putalpha(mask);examples.append((shape,card))
    tint=Image.new('RGBA',fg.size,'#30594B');tint.putalpha(fg.getchannel('A'))
    tint_bg=Image.new('RGBA',fg.size,'#DAEDDF');tint_bg.alpha_composite(tint)
    examples.extend([('Monochrome',tint_bg),('Play',play),('Foreground',fg)])
    board=Image.new('RGB',(1200,400),'#E8E8E8');draw=ImageDraw.Draw(board);font=ImageFont.load_default(size=16)
    for i,(name,im) in enumerate(examples):
        im.save(previews/f'{name.lower()}.png');small=im.copy();small.thumbnail((48,48),Image.Resampling.LANCZOS)
        card=Image.new('RGBA',(48,48),'white');card.alpha_composite(small,((48-small.width)//2,(48-small.height)//2));card.save(previews/f'{name.lower()}-48.png')
        large=im.copy();large.thumbnail((180,245),Image.Resampling.LANCZOS)
        board.paste(large,(i*200+(200-large.width)//2,40),large);board.paste(card,(i*200+76,310),card);draw.text((i*200+12,12),name,fill='black',font=font)
    board.save(previews/'overview.png')
    guide=Image.new('RGBA',fg.size,'white');guide.alpha_composite(fg);ImageDraw.Draw(guide).ellipse((210,210,870,870),outline='#C03030',width=3);guide.save(previews/'safe-circle.png')
    for name,digest in inputs.items():assert sha(ROOT/name)==digest
    report={'source_hashes':inputs,'bounds':b.tolist(),'windows':windows,'source_normalized_iou':iou,'adaptive':{'scale':adaptive_scale,'translate':[ax,ay],'size':[w*adaptive_scale,h*adaptive_scale],'bbox_diagonal':64,'measured_alpha_radius':radius},'play':{'scale':play_scale,'translate':[px,py],'width':307.2,'height':h*play_scale,'vertical_margin':(512-h*play_scale)/2,'bytes':play_file.stat().st_size,'mode':'RGBA8','size':[512,512],'profile':'sRGB','alpha':[255,255]},'outputs':{p.relative_to(ROOT).as_posix():sha(p) for p in [play_file,*sorted(android.rglob('*.xml'))]}}
    (previews/'validation.json').write_text(json.dumps(report,indent=2));print(json.dumps({k:v for k,v in report.items() if k not in ['windows','outputs']},indent=2))

if __name__=='__main__':main()

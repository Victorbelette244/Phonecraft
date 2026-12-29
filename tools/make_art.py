import random,math,json,os,shutil
from PIL import Image,ImageDraw,ImageFont
R="./src/main/resources/assets/phonecraft/";os.chdir(R)
os.makedirs("textures/wallpaper",exist_ok=True);os.makedirs("textures/font",exist_ok=True);os.makedirs("textures/gui",exist_ok=True);os.makedirs("font",exist_ok=True)
rgb=lambda h:tuple(int(h[i:i+2],16) for i in(1,3,5))
# ---- font sheet
F=ImageFont.truetype("../../../../../tools/tiny5.ttf",8)
chars=[chr(c) for c in range(33,127)]+[chr(c) for c in range(0xA1,0x100) if c!=0xAD]+list("ŒœŸ…–—‘’“”•€")
CW,CH,BASE=10,14,10
notdef=F.getmask("\uffff","1");nd=(notdef.size,bytes(notdef))
good=[]
for c in chars:
    m=F.getmask(c,"1")
    if m.size[0] and (m.size,bytes(m))!=nd: good.append(c)
good.append("✔")
while len(good)%16: good.append("\0")
rows=[good[i:i+16] for i in range(0,len(good),16)]
sheet=Image.new("RGBA",(16*CW,len(rows)*CH))
for r,row in enumerate(rows):
    for k,c in enumerate(row):
        if c=="\0": continue
        g=Image.new("1",(24,24));d=ImageDraw.Draw(g);d.fontmode="1"
        if c=="✔":
            for x,y in((0,5),(1,6),(2,7),(3,6),(4,5),(5,4),(6,3),(0,4),(1,5),(2,6),(3,5),(4,4),(5,3)): g.putpixel((x+4,y+4),1)
        else: d.text((4,BASE+4),c,font=F,fill=1,anchor="ls")
        b=g.getbbox()
        assert b[1]>=4 and b[3]<=4+CH and b[2]-b[0]<CW,(c,b)
        for y in range(b[1],b[3]):
            for x in range(b[0],b[2]):
                if g.getpixel((x,y)): sheet.putpixel((k*CW+x-b[0],r*CH+y-4),(255,)*4)
sheet.save("textures/font/pixel.png")
json.dump({"providers":[{"type":"space","advances":{" ":3}},{"type":"bitmap","file":"phonecraft:font/pixel.png","height":CH,"ascent":BASE+1,"chars":["".join(r) for r in rows]},{"type":"reference","id":"minecraft:default"}]},open("font/pixel.json","w"),indent=2)
W,H=61,103
B=[[0,8,2,10],[12,4,14,6],[3,11,1,9],[15,7,13,5]]
def sky(cols):
    im=Image.new("RGB",(W,H));n=len(cols)-1
    for y in range(H):
        for x in range(W):
            t=y/(H-1)*n;i=min(int(t),n-1);f=t-i;f=min(1,max(0,(f-.3)/.4))
            im.putpixel((x,y),rgb(cols[i+1] if f*16>B[y%4][x%4]+.5 else cols[i]))
    return im,ImageDraw.Draw(im)
def hills(d,base,amp,freq,ph,c,top=None,step=2):
    hs=[]
    for x in range(W):
        h=int(base+amp*math.sin((x//step)*step*freq+ph));hs.append(h);d.line((x,H-h,x,H),fill=c)
        if top: d.line((x,H-h,x,H-h+1),fill=top)
    return hs
def cloud(d,x,y,c,s):
    d.rectangle((x,y+2,x+14,y+4),fill=c);d.rectangle((x+3,y,x+9,y+2),fill=c);d.line((x,y+5,x+14,y+5),fill=s)
rnd=random.Random(4)
def stars(im,n,maxy,cs):
    for _ in range(n): im.putpixel((rnd.randrange(W),rnd.randrange(maxy)),rgb(rnd.choice(cs)))
def pine(d,x,b,h,c,l):
    for i in range(h):
        w=(i%4)+i//4; d.line((x-w,b-h+i,x+w,b-h+i),fill=c); d.point((x-w,b-h+i),fill=l)
    d.rectangle((x,b,x,b+2),fill="#3a2417")
out={}
im,d=sky(["#3d8ee0","#5fb0f0","#93d2fa","#cdeffc"])
d.rectangle((44,30,53,39),fill="#ffe26b");d.rectangle((46,32,51,37),fill="#fff6b8")
cloud(d,6,55,"#ffffff","#c9e4f5");cloud(d,40,46,"#ffffff","#c9e4f5")
hills(d,30,4,.09,1,"#5aa650","#79c465");h=hills(d,18,3,.12,3.4,"#3f8a3c","#66b84e")
d.rectangle((44,74,46,86),fill="#6b4426");d.rectangle((38,65,52,75),fill="#2f7a35");d.rectangle((41,62,49,66),fill="#2f7a35");d.rectangle((41,64,46,68),fill="#4c9f45")
for x,y,c in((6,91,"#ff6b6b"),(14,95,"#ffe26b"),(24,92,"#fff"),(33,97,"#ff6b6b"),(55,95,"#ffe26b")): d.line((x,y,x,y+2),fill="#2c6b2d");d.rectangle((x,y-1,x+1,y),fill=c)
out["day"]=im
im,d=sky(["#3b2a6b","#7c3f86","#d9596f","#ff9a56","#ffd27a"])
for y in range(-13,14):
    w=int(math.sqrt(169-y*y)); 
    if y<4 or y%3: d.line((30-w,66+y,30+w,66+y),fill="#fff0a8" if y<-3 else "#ffd75e")
cloud(d,3,40,"#f08a8a","#b8567a");cloud(d,42,34,"#c96a8c","#93487c")
hills(d,28,7,.21,.5,"#7a3560","#a84a68");hills(d,17,4,.15,2,"#4b2350","#6b2f5e");hills(d,8,2,.2,0,"#2a1536")
out["sunset"]=im
im,d=sky(["#080c24","#121a42","#22306b","#3d4d8f"]);stars(im,60,70,["#fff","#ffffff","#9fb4ff"][1:]+["#6c7fc4"])
d.rectangle((42,30,51,39),fill="#e8ecf5");d.rectangle((44,32,45,33),fill="#b7bfd4");d.rectangle((48,35,49,37),fill="#b7bfd4")
hills(d,28,5,.1,2,"#18224d","#26346b");hills(d,14,2,.13,1,"#0d1531","#1a2750")
for x,b,h in((6,88,18),(14,90,14),(55,89,18)): pine(d,x,b,h,"#0a1a26","#1d3a45")
d.rectangle((28,79,43,91),fill="#4a3222")
for i in range(6): d.line((26+i,78-i,45-i,78-i),fill="#6b2f2f")
d.rectangle((31,82,34,85),fill="#ffd75e");d.rectangle((38,84,40,91),fill="#2a1b12")
out["night"]=im
im,d=sky(["#240606","#4a0d0d","#7d1c12","#c23c16"])
for x in range(0,W,2):
    n=rnd.choice([2,4,4,6,8]);d.rectangle((x,0,x+1,n),fill="#5e1f1f");d.rectangle((x,n,x+1,n),fill="#3a1010")
for x,y in((8,8),(46,6),(50,10)): d.rectangle((x,y,x+5,y+5),fill="#d99a3a");d.rectangle((x+1,y+1,x+3,y+3),fill="#ffe08a")
hills(d,32,8,.3,1,"#3a0c0c","#5e1717",3)
d.rectangle((40,5,45,H),fill="#ff7a1a");d.rectangle((41,5,43,H),fill="#ffb52e")
d.rectangle((0,84,W,H),fill="#e8560f")
for y in range(84,H,3):
    for _ in range(4): x=rnd.randrange(W);d.line((x,y,x+rnd.randrange(3,9),y),fill=rnd.choice(["#ff8c1f","#ffc23d","#b53a0a"]))
d.rectangle((0,82,16,88),fill="#4a1212");d.line((0,82,16,82),fill="#7a2323")
out["nether"]=im
im,d=sky(["#0b0712","#170f26","#241a3b","#33264f"]);stars(im,55,85,["#6f5a96","#a48bd0","#43335f"])
for x,w,t in((8,6,50),(24,5,60),(47,7,42)):
    d.rectangle((x,t,x+w,92),fill="#16101f");d.line((x,t,x,92),fill="#3b2c54")
    c=x+w//2;d.rectangle((c-2,t-7,c+2,t-3),fill="#e07be8");d.rectangle((c-1,t-6,c,t-5),fill="#ffd9ff")
hills(d,15,2,.12,1,"#cfd292","#eef0b8")
for _ in range(40): im.putpixel((rnd.randrange(W),rnd.randrange(92,H)),rgb("#a9ad70"))
out["end"]=im
im,d=sky(["#3fc1c9","#239ab5","#15719a","#0d4a78","#0a3360"])
for x0 in(6,24,44):
    for y in range(0,58):
        for w in range(5):
            x=x0+w+y//5
            if x<W and (x+y)%2==0: im.putpixel((x,y),tuple(min(255,v+28) for v in im.getpixel((x,y))))
hills(d,11,2,.15,1,"#c9b178","#e6d39c")
for x,n in((5,34),(10,24),(52,38),(57,22)):
    for y in range(n): d.rectangle((x+(y//3%2),92-y,x+1+(y//3%2),92-y),fill="#2f8f4e" if y%4 else "#56b86a")
for x,y,c,e in((22,60,"#ff8a3c","#ffc48a"),(38,71,"#ffd75e","#fff0a8"),(28,79,"#ff6b8a","#ffb0c0")):
    d.rectangle((x,y,x+5,y+3),fill=c);d.line((x+1,y+3,x+4,y+3),fill=e);d.rectangle((x+7,y,x+7,y+3),fill=c);d.rectangle((x+6,y+1,x+6,y+2),fill=c);d.point((x+1,y+1),fill="#101020")
d.rectangle((30,90,34,94),fill="#e0567a");d.rectangle((28,87,29,91),fill="#e0567a");d.rectangle((35,86,36,91),fill="#e0567a");d.rectangle((32,85,33,90),fill="#f47c9a")
out["ocean"]=im
for n,i in out.items(): i.save(f"textures/wallpaper/{n}.png")
# ---- phone frame, drawn at double size like everything else
FW,FH=67,109
f=Image.new("RGBA",(FW,FH));d=ImageDraw.Draw(f)
def notch(d,x0,y0,x1,y1,c):
    d.rectangle((x0+2,y0,x1-2,y1),fill=c);d.rectangle((x0+1,y0+1,x1-1,y1-1),fill=c);d.rectangle((x0,y0+2,x1,y1-2),fill=c)
notch(d,0,0,FW-1,FH-1,"#0d0f14");notch(d,0,0,FW-2,FH-2,"#7d869c");notch(d,1,1,FW-1,FH-1,"#3a4051");notch(d,1,1,FW-2,FH-2,"#1d2029")
d.rectangle((2,2,64,106),fill="#1d2029")
d.rectangle((28,1,38,1),fill="#4b5266");d.point((41,1),fill="#4fa3e8")
f.save("textures/gui/phone.png")
f=Image.new("RGBA",(FW,FH));notch(ImageDraw.Draw(f),0,0,FW-1,FH-1,"#9aa5bd");f.save("textures/gui/phone_slice.png")
# ---- the edge of a case around a body, white because the game colours it. Its lip covers the outermost line of the body
def case(name,w,h):
    f=Image.new("RGBA",(w+4,h+4));d=ImageDraw.Draw(f)
    notch(d,0,0,w+3,h+3,"#c4c4c4");notch(d,0,0,w+2,h+2,"#ffffff");notch(d,1,1,w+3,h+3,"#a8a8a8");notch(d,1,1,w+2,h+2,"#e0e0e0");notch(d,2,2,w+1,h+1,"#8c8c8c")
    body=Image.new("L",(w+4,h+4));notch(ImageDraw.Draw(body),3,3,w,h,255)
    f.paste((0,0,0,0),(0,0),body);f.save(f"textures/gui/{name}_case.png")
case("phone",FW,FH);case("tablet",153,111)
Image.new("RGBA",(16,16),"#ffffff").save("textures/item/white.png")
# ---- icons
g=["......xx......",".xx..xxxx..xx.",".xxxxxxxxxxxx.","..xxxxxxxxxx..","..xxxx..xxxx..",".xxxx....xxxx.","xxxx......xxxx","xxxx......xxxx",".xxxx....xxxx.","..xxxx..xxxx..","..xxxxxxxxxx..",".xxxxxxxxxxxx.",".xx..xxxx..xx.","......xx......"]
i=Image.new("RGBA",(16,16));d=ImageDraw.Draw(i)
notch(d,0,0,15,15,"#39404f");notch(d,0,0,15,14,"#6f7a90");d.line((2,0,13,0),fill="#97a3ba")
g=["....xx....",".xx.xx.xx.",".xxxxxxxx.","..xx..xx..","xxx....xxx","xxx....xxx","..xx..xx..",".xxxxxxxx.",".xx.xx.xx.","....xx...."]
for y,r in enumerate(g):
    for x,c in enumerate(r):
        if c=="x": i.putpixel((x+3,y+3),rgb("#3f4656"));
for y,r in enumerate(g):
    for x,c in enumerate(r):
        if c=="x": i.putpixel((x+3,y+2),rgb("#f4f6fa" if y<6 else "#cdd4e0"))
i.save("textures/app/settings.png")
def tile(base,dark,light):
    i=Image.new("RGBA",(16,16));d=ImageDraw.Draw(i)
    notch(d,0,0,15,15,dark);notch(d,0,0,15,14,base);d.line((2,0,13,0),fill=light)
    return i,d
i,d=tile("#4cb85c","#2b7a3b","#7fdc88")
d.rectangle((3,3,12,9),fill="#ffffff");d.rectangle((2,4,13,8),fill="#ffffff");d.line((3,9,12,9),fill="#cfe9d4");d.rectangle((4,10,6,10),fill="#ffffff");d.rectangle((4,11,5,11),fill="#ffffff");d.point((4,12),fill="#ffffff")
for x in(5,8,11): d.rectangle((x-1,6,x-1,7),fill="#2b7a3b")
i.save("textures/app/messages.png");messages=i
i,d=tile("#e8ecf5","#9aa5bd","#ffffff")
d.rectangle((2,5,13,12),fill="#2b3040");d.rectangle((5,3,10,5),fill="#2b3040");d.rectangle((5,5,10,10),fill="#7d869c");d.rectangle((6,6,9,9),fill="#3d8ee0");d.rectangle((6,6,7,7),fill="#cfe6ff");d.rectangle((11,6,12,6),fill="#ffe26b")
i.save("textures/app/camera.png");camera=i
i,d=tile("#f08a4a","#a8502a","#ffc08a")
d.rectangle((2,3,13,12),fill="#ffffff");d.rectangle((3,4,12,11),fill="#5fb0f0");d.rectangle((9,5,10,6),fill="#fff6b8")
for x,h in((3,2),(4,3),(5,4),(6,5),(7,4),(8,3),(9,3),(10,4),(11,3),(12,2)): d.line((x,12-h,x,11),fill="#3f8a3c")
i.save("textures/app/gallery.png")
i,d=tile("#e9edf5","#a9b2c6","#ffffff")
# Four half petals around the middle.
d.rectangle((5,3,7,7),fill="#e5484d");d.rectangle((8,5,12,7),fill="#f2b32c");d.rectangle((8,8,10,12),fill="#3fa35a");d.rectangle((3,8,7,10),fill="#4a86e8")
d.point([(5,3),(12,5),(10,12),(3,10)],fill="#e9edf5")
i.save("textures/app/photos.png")
i,d=tile("#7a5fd0","#46338a","#a994ee")
for x,y,c in((3,3,"#ffffff"),(9,3,"#ffe26b"),(3,8,"#66c84e")): d.rectangle((x,y,x+3,y+3),fill=c)
d.line((10,8,10,11),fill="#ffffff",width=2);d.line((8,9,12,9),fill="#ffffff",width=2)
i.save("textures/app/apps.png")
i,d=tile("#3d8ee0","#22527f","#8cc4ff")
d.rectangle((3,6,12,11),fill="#ffffff");d.line((3,12,12,12),fill="#b7bfd4");d.line((6,3,9,3),fill="#ffffff");d.line((5,4,5,5),fill="#ffffff");d.line((10,4,10,5),fill="#ffffff")
d.line((7,7,7,10),fill="#3d8ee0");d.line((8,7,8,10),fill="#3d8ee0");d.line((6,9,9,9),fill="#3d8ee0")
i.save("textures/app/store.png")
i,d=tile("#e0567a","#94304f","#ff9ab4")
heart=(".xx.xx.","xxxxxxx","xxxxxxx",".xxxxx.","..xxx..","...x...")
for y,r in enumerate(heart):
    for x,c in enumerate(r):
        if c=="x": d.point((x+4,y+5),fill="#ffffff")
d.rectangle((11,2,12,5),fill="#ffe26b");d.rectangle((10,3,13,4),fill="#ffe26b")
i.save("textures/app/social.png")
i,d=tile("#2fa7a0","#1b6460","#7fe0d8")
globe=("..xxxx..",".xxxxxx.","xxxxxxxx","xxxxxxxx","xxxxxxxx","xxxxxxxx",".xxxxxx.","..xxxx..")
for y,r in enumerate(globe):
    for x,c in enumerate(r):
        if c=="x": d.point((x+4,y+3),fill="#ffffff")
d.line((4,5,11,5),fill="#2fa7a0");d.line((4,8,11,8),fill="#2fa7a0");d.line((6,3,6,10),fill="#2fa7a0");d.line((9,3,9,10),fill="#2fa7a0")
i.save("textures/app/browser.png")
i,d=tile("#8a4fd8","#51298a","#c39bf5")
d.rectangle((6,3,12,4),fill="#ffffff");d.line((6,3,6,10),fill="#ffffff");d.line((12,3,12,9),fill="#ffffff");d.rectangle((4,9,6,11),fill="#ffffff");d.rectangle((10,8,12,10),fill="#ffffff")
i.save("textures/app/music.png")
def glyph(name,rows,colors):
    i=Image.new("RGBA",(9,8))
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c in colors: i.putpixel((x,y),rgb(colors[c])+(255,))
    i.save(f"textures/gui/{name}.png")
hearts=(".oo...oo.","oxxo.oxxo","oxxxoxxxo","oxxxxxxxo",".oxxxxxo.","..oxxxo..","...oxo...","....o....")
glyph("heart",hearts,{"o":"#ffffff"});glyph("heart_full",hearts,{"o":"#e0485a","x":"#e0485a"})
glyph("bubble",(".ooooooo.","o.......o","o.......o","o.......o",".ooooooo.","..oo.....","..o......","........."),{"o":"#ffffff"})
i,d=tile("#5a647c","#343b4d","#7d869c")
for x in(4,7,10): d.rectangle((x,7,x+1,8),fill="#ffffff")
i.save("textures/app/lua.png")
# ---- the 3D phone: body colours, and one screen for each wallpaper
b=Image.new("RGBA",(32,32),"#1d2029");d=ImageDraw.Draw(b)
d.rectangle((0,0,15,31),fill="#2a3042")                     # back
for y in range(32):
    for x in range(16):
        if (x*7+y*13)%11==0: b.putpixel((x,y),rgb("#323a50"))
d.rectangle((16,0,23,31),fill="#8b96ae");d.line((16,0,16,31),fill="#5c667c");d.line((23,0,23,31),fill="#5c667c") # edge
d.rectangle((24,0,31,15),fill="#14161b")                    # front border
d.rectangle((24,16,31,23),fill="#0d0f14");d.rectangle((25,17,27,19),fill="#3d8ee0");d.point((25,17),fill="#cfe6ff");d.rectangle((29,17,30,18),fill="#ffe26b") # camera
b.save("textures/item/phone_body.png")
if os.path.exists("textures/item/phone.png"): os.remove("textures/item/phone.png")
for n,w in out.items():
    q=w.crop((0,0,W,W*2 if W*2<H else H)).resize((12,24),Image.BOX).quantize(14).convert("RGBA")
    d=ImageDraw.Draw(q)
    for x in(3,4,7,8): d.line((x,2,x,4),fill="#ffffff")
    for k,c in enumerate(("#4cb85c","#e8ecf5","#f08a4a","#97a3ba")): d.rectangle((1+k%3*4,8+k//3*4,2+k%3*4,9+k//3*4),fill=c)
    d.line((4,22,7,22),fill="#ffffff")
    s2=Image.new("RGBA",(32,32));s2.paste(q,(0,0));s2.save(f"textures/item/phone_screen_{n}.png")
# ---- the tablet: its frame, its body on a wall, and a wide screen for each wallpaper on the item
TW,TH=153,111
f=Image.new("RGBA",(TW,TH));d=ImageDraw.Draw(f)
notch(d,0,0,TW-1,TH-1,"#0d0f14");notch(d,0,0,TW-2,TH-2,"#7d869c");notch(d,1,1,TW-1,TH-1,"#3a4051");notch(d,1,1,TW-2,TH-2,"#1d2029")
d.point((TW//2,2),fill="#4fa3e8");d.point((TW//2+1,2),fill="#2b5f8f")
f.save("textures/gui/tablet.png")
f=Image.new("RGBA",(TW,TH));notch(ImageDraw.Draw(f),0,0,TW-1,TH-1,"#9aa5bd");f.save("textures/gui/tablet_slice.png")
f=Image.new("RGBA",(32,32),"#1d2029");d=ImageDraw.Draw(f)
d.rectangle((1,1,30,22),fill="#0f1218");d.line((24,1,17,8),fill="#1a1f2b");d.line((27,1,17,11),fill="#1a1f2b")
d.rectangle((0,24,31,31),fill="#8b96ae");d.line((0,24,31,24),fill="#5c667c");d.line((0,31,31,31),fill="#5c667c")
f.save("textures/block/tablet.png")
for n,w in out.items():
    q=w.crop((0,W//3,W,W//3+W*20//28)).resize((28,20),Image.BOX).quantize(14).convert("RGBA")
    d=ImageDraw.Draw(q)
    for x in(11,12,15,16): d.line((x,2,x,4),fill="#ffffff")
    for k,c in enumerate(("#4cb85c","#e8ecf5","#f08a4a","#e0567a","#3d8ee0","#7a5fd0","#97a3ba")): d.rectangle((1+k%6*4+k%6//3*2,8+k//6*5,3+k%6*4+k%6//3*2,10+k//6*5),fill=c)
    d.line((11,18,16,18),fill="#ffffff")
    s2=Image.new("RGBA",(32,32));s2.paste(q,(0,0));s2.save(f"textures/item/tablet_screen_{n}.png")

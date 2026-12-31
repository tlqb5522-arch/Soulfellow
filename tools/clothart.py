# Vẽ hình Nón lá, đồ vải. Chạy: python3 tools/clothart.py (ở gốc kho mã)
import math, random
from PIL import Image
T='src/extras/resources/assets/soulfellow/textures/'
rnd=random.Random(7)
def save(im,n): im.save(T+n+'.png')
def new(w,h): return Image.new('RGBA',(w,h),(0,0,0,0))
def art(n,rows,pal):
    im=new(16,16)
    for y,r in enumerate(rows):
        for x,c in enumerate(r):
            if c in pal: im.putpixel((x,y),pal[c])
    save(im,'item/'+n)
S={'1':(120,88,40,255),'2':(176,138,70,255),'3':(212,178,102,255),'4':(238,212,144,255),'5':(252,236,184,255),'o':(86,60,26,255),'r':(150,44,40,255)}
art('conical_hat',["................","................",".......oo.......","......o45o......","......o45o......",".....o3454o.....","....o234542o....","....o234543o....","...o23345432o...","..o2333454332o..",".o233334544332o.","o22333345443322o","o11222333332211o",".oo1111111111oo.","...oorrrrrroo...","................"],S)
# nhìn từ trên: các vòng lá
for name,dark in (('conical_hat_top',0),('conical_hat_under',55)):
    im=new(32,32)
    for y in range(32):
        for x in range(32):
            dx,dy=x-15.5,y-15.5; r=math.hypot(dx,dy); a=math.atan2(dy,dx)
            v=222-r*1.7-(26 if int(r)%4==3 else 0)-(12 if int((a+math.pi)/(math.pi/14))%2 else 0)+rnd.randint(-5,5)-dark
            im.putpixel((x,y),(max(0,min(255,int(v*1.06))),max(0,min(255,int(v*.9))),max(0,min(255,int(v*.6))),255))
    save(im,'item/'+name)
im=new(16,16)
for y in range(16):
    for x in range(16):
        v=(196 if y%2==0 else 160)+rnd.randint(-10,10); im.putpixel((x,y),(int(v*1.05),int(v*.87),int(v*.56),255))
save(im,'item/conical_hat_rim')
G={'o':(110,110,110,255),'1':(168,168,168,255),'2':(200,200,200,255),'3':(226,226,226,255),'4':(246,246,246,255)}
K={'k':(96,70,44,255),'l':(140,106,68,255)}
art('cloth_shirt',["................",".....o....o.....","...oo4o..o4oo...","..o333o44o333o..",".o33343443433 3o".replace(' ','3')[:16],".o3322433422330.".replace('0','o'),".o32o243342o23o.",".o2o.243342.o2o.","..o..243342..o..","....o233332o....","....o234432o....","....o234432o....","....o223322o....","....o122221o....","....oooooooo....","................"],G)
# hai bên áo cho cân
shirt=Image.open(T+'item/cloth_shirt.png')
for y in range(16):
    for x in range(8): shirt.putpixel((15-x,y),shirt.getpixel((x,y)))
save(shirt,'item/cloth_shirt')
art('cloth_shirt_overlay',["................","................","................",".......kk.......",".......kk.......",".......ll.......",".......kk.......",".......ll.......",".......kk.......",".......ll.......","................","................","................","................","................","................"],K)
art('cloth_trousers',["................","....oooooooo....","....o344443o....","....o333333o....","....o324423o....","....o324423o....","....o32oo23o....","....o32oo23o....","....o32oo23o....","....o32oo23o....","....o32oo23o....","....o22oo22o....","....o22oo22o....","....o11oo11o....","....oooooooo....","................"],G)
art('cloth_trousers_overlay',["................","................","................","....kllkkllk....",".......kk.......",".......k........","................","................","................","................","................","................","................","................","................","................"],K)
art('cloth_shoes',["................","................","......oooo......","......o33o......","......o43o......","..oooo.o43ooo...","..o33o.o4333oo..","..o43o.o3222233o","..o43ooo11111122","..o4333ooooooooo","..o322233o......","..o1111122o.....","..oooooooooo....","................","................","................"],G)
art('cloth_shoes_overlay',["................","................","................","................",".......l........","................","........l.......","................","...l............","........kkkkkkkk","....l...........","................","..kkkkkkkkk.....","................","................","................"],K)
# hình mặc trên người (64x32, như giáp của game)
def fabric(im,x0,y0,w,h,base=214):
    for y in range(y0,y0+h):
        for x in range(x0,x0+w):
            v=base+(6 if (x+y)%2 else -4)+rnd.randint(-5,5)-(10 if (x-x0)%5==4 else 0)
            im.putpixel((x,y),(v,v,v,255))
def line(im,x0,y0,w,h,c):
    for y in range(y0,y0+h):
        for x in range(x0,x0+w): im.putpixel((x,y),c)
body=new(64,32); over=new(64,32)
fabric(body,20,16,16,4); fabric(body,16,20,24,11)      # thân áo
fabric(body,44,16,8,4); fabric(body,40,20,16,8)        # tay áo
line(over,23,20,2,8,K['k']); line(over,23,22,2,1,K['l']); line(over,23,25,2,1,K['l'])  # khuy
line(over,16,30,24,1,K['l']); line(over,40,27,16,1,K['l'])
fabric(body,0,27,16,5,200); fabric(body,8,16,4,4,170); line(over,0,31,16,1,K['k']); line(over,5,28,2,1,K['l'])  # giày
save(body,'entity/equipment/humanoid/cloth'); save(over,'entity/equipment/humanoid/cloth_overlay')
leg=new(64,32); lo=new(64,32)
fabric(leg,0,16,12,4); fabric(leg,0,20,16,10); fabric(leg,16,27,24,5); line(lo,16,27,24,1,K['k']); line(lo,22,28,1,3,K['l']); line(lo,25,28,1,2,K['l']); line(lo,0,29,16,1,K['l'])
save(leg,'entity/equipment/humanoid_leggings/cloth'); save(lo,'entity/equipment/humanoid_leggings/cloth_overlay')

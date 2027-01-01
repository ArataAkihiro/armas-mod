"""Genera estadisticas, modelos low poly, texturas y textos. Uso: python tools/gen_assets.py"""
import json, os, shutil, struct, zlib
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'generated')
A = 'assets/armas/'
# id, nombre, clase, municion, dano(100 PV), seg/disparo, cargador, m/s, recarga s, auto, perdigones, retroceso, ranuras, forma
# ranuras: S mira, M bocacha, G empunadura, C cargador, K culata
# forma: (canon, guardamanos, culata, cargador, color, bullpup)
G = '''
akm|AKM|ar|762|47|.100|30|715|2.9|1|1|1.25|SMC|7,6,solid,curve,wood,0
m416|M416|ar|556|40|.086|30|780|2.1|1|1|.95|SMGCK|6,6,adj,straight,black,0
scarl|SCAR-L|ar|556|41|.096|30|780|2.2|1|1|.95|SMGC|5,6,adj,straight,tan,0
beryl|Beryl M762|ar|762|44|.086|30|715|2.9|1|1|1.45|SMGC|6,6,adj,curve,black,0
m16a4|M16A4|ar|556|43|.075|30|880|2.2|0|1|.90|SMCK|9,8,solid,straight,black,0
aug|AUG|ar|556|41|.084|30|900|3.0|1|1|.85|SMGC|8,4,bull,curve,green,1
g36c|G36C|ar|556|41|.086|30|780|2.4|1|1|.90|SMGC|4,6,skel,curve,black,0
qbz|QBZ|ar|556|41|.092|30|780|2.9|1|1|.90|SMGC|7,4,bull,curve,black,1
groza|Groza|ar|762|45|.080|30|715|3.0|1|1|1.20|SMC|4,4,bull,curve,black,1
ace32|ACE32|ar|762|43|.088|30|715|2.9|1|1|1.20|SMGCK|6,6,adj,curve,gray,0
k2|K2|ar|556|41|.088|30|850|2.5|1|1|.95|SMC|7,6,solid,straight,black,0
mk47|Mk47 Mutant|ar|762|49|.100|20|780|2.4|0|1|1.15|SMGCK|6,6,adj,curve,tan,0
famas|FAMAS|ar|556|39|.066|25|960|3.0|1|1|1.05|SMC|7,5,bull,straight,black,1
sks|SKS|dmr|762|53|.133|10|800|2.9|0|1|1.60|SMGCK|9,8,solid,box,wood,0
mini14|Mini14|dmr|556|48|.133|20|990|2.8|0|1|1.15|SMC|9,7,solid,straight,wood,0
slr|SLR|dmr|762|56|.133|10|840|3.0|0|1|1.85|SMCK|10,8,solid,straight,black,0
mk12|Mk12|dmr|556|50|.133|20|930|2.4|0|1|1.15|SMGC|9,8,adj,straight,tan,0
qbu|QBU|dmr|556|48|.133|10|945|3.0|0|1|1.20|SMC|9,5,bull,straight,black,1
mk14|Mk14 EBR|dmr|762|60|.090|10|853|3.0|1|1|1.90|SMCK|10,8,adj,straight,gray,0
vss|VSS|dmr|9|43|.086|10|330|2.4|1|1|.95|CK|7,7,skel,box,wood,0
kar98k|Kar98k|sr|762|79|1.90|5|760|4.0|0|1|2.6|SMK|12,9,rifle,none,wood,0
mosin|Mosin Nagant|sr|762|79|1.90|5|760|4.0|0|1|2.6|SMK|14,10,rifle,none,wood,0
m24|M24|sr|762|75|1.80|5|790|4.2|0|1|2.5|SMCK|13,7,rifle,box,green,0
win94|Win94|sr|45|66|.60|8|760|4.0|0|1|2.2|M|10,8,rifle,none,wood,0
awm|AWM|sr|300|105|1.85|5|945|4.6|0|1|3.0|SMCK|14,6,rifle,box,green,0
lynx|Lynx AMR|sr|300|118|1.60|5|1000|5.0|0|1|3.8|S|15,6,rifle,straight,tan,0
uzi|Micro UZI|smg|9|26|.048|25|350|3.1|1|1|.65|SMCK|3,0,skel,gripmag,black,0
ump45|UMP45|smg|45|39|.090|25|360|3.1|1|1|.70|SMGC|4,6,skel,straight,black,0
vector|Vector|smg|45|34|.055|19|300|2.2|1|1|.60|SMGCK|3,4,adj,straight,tan,0
tommy|Tommy Gun|smg|45|40|.080|30|280|3.0|1|1|.85|SMGC|6,5,solid,straight,wood,0
bizon|PP-19 Bizon|smg|9|36|.086|53|408|3.4|1|1|.65|SM|4,7,skel,tube,black,0
mp5k|MP5K|smg|9|33|.067|30|400|2.8|1|1|.60|SMGCK|3,4,adj,curve,black,0
mp9|MP9|smg|9|31|.055|20|390|2.4|1|1|.65|SMC|3,3,skel,gripmag,black,0
p90|P90|smg|9|35|.060|50|400|3.2|1|1|.60|SM|4,3,bull,top,black,0
s1897|S1897|sg|12|26|.75|5|360|4.0|0|9|3.0|M|10,7,rifle,none,wood,0
s686|S686|sg|12|26|.20|2|370|3.0|0|9|3.2|M|12,6,rifle,none,wood,0
s12k|S12K|sg|12|24|.25|5|350|3.0|0|9|2.6|SMC|8,6,solid,box,black,0
dbs|DBS|sg|12|26|.33|14|360|4.4|0|9|2.8|S|9,8,bull,none,black,1
dp28|DP-28|lmg|762|51|.109|47|715|5.5|1|1|1.05|S|12,7,solid,drum,wood,0
m249|M249|lmg|556|40|.075|100|915|8.2|1|1|.95|SG|10,7,solid,belt,black,0
mg3|MG3|lmg|762|42|.061|75|820|6.5|1|1|1.25|S|13,8,solid,belt,gray,0
p92|P92|pistol|9|34|.135|15|380|2.0|0|1|.80|SMC|0,0,none,gripmag,black,0
p1911|P1911|pistol|45|42|.110|7|250|2.1|0|1|1.0|SMC|0,0,none,gripmag,gray,0
p18c|P18C|pistol|9|23|.060|17|375|2.0|1|1|.75|SMC|0,0,none,gripmag,black,0
r1895|R1895|pistol|762|64|.400|7|330|5.0|0|1|1.9|M|2,0,none,cyl,wood,0
r45|R45|pistol|45|65|.250|6|330|3.2|0|1|1.8|S|1,0,none,cyl,gray,0
deagle|Deagle|pistol|45|62|.250|7|450|2.1|0|1|2.1|SC|1,0,none,gripmag,gray,0
skorpion|Skorpion|pistol|9|22|.071|20|350|2.4|1|1|.65|SMGCK|2,2,none,straight,black,0
'''
AMMO = {'762':'7.62 mm','556':'5.56 mm','9':'9 mm','45':'.45 ACP','12':'Calibre 12','300':'.300 Magnum'}
ATT = [ # id, nombre, ranura
 ('reddot','Punto rojo','S'),('holo','Holográfica','S'),('x2','Mira x2','S'),('x4','Mira x4','S'),('x8','Mira x8','S'),
 ('silencer','Silenciador','M'),('compensator','Compensador','M'),('flashhider','Apagallamas','M'),
 ('vertical','Empuñadura vertical','G'),('angled','Empuñadura angular','G'),
 ('extmag','Cargador ampliado','C'),('quickmag','Cargador rápido','C'),('tacstock','Culata táctica','K')]
COL = {'black':(38,40,44),'dark':(24,25,28),'gray':(105,110,116),'steel':(74,78,84),'wood':(126,74,36),'tan':(170,142,98),'green':(74,88,56),
       'red':(214,48,40),'white':(232,232,228),'glass':(92,150,190),'brass':(204,160,62)}
def out(p, d):
    p = os.path.join(ROOT, p); os.makedirs(os.path.dirname(p), exist_ok=True)
    if isinstance(d, bytes): open(p, 'wb').write(d)
    else: json.dump(d, open(p, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
def png(rgb):
    s = zlib.crc32(repr(rgb).encode()); rows = b''
    for y in range(16):
        rows += b'\0'
        for x in range(16):
            s = (s * 1103515245 + 12345) & 0x7fffffff
            k = (s >> 16) % 13 - 6 + (6 if y < 2 else -6 if y > 13 else 0)
            rows += bytes(max(0, min(255, c + k)) for c in rgb) + b'\xff'
    ch = lambda t, d: struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t + d))
    return b'\x89PNG\r\n\x1a\n' + ch(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0)) + ch(b'IDAT', zlib.compress(rows)) + ch(b'IEND', b'')
def box(w, y0, y1, z0, z1, c, rot=0, cx=8, org=None, light=0):
    """Caja centrada en x=cx, ancho w. El canon apunta a -Z."""
    e = {'from':[cx-w/2, y0, z0], 'to':[cx+w/2, y1, z1], 'faces':{f:{'uv':[0,0,16,16],'texture':'#'+c} for f in ('north','south','east','west','up','down')}}
    if rot: e['rotation'] = {'origin': org or [8,(y0+y1)/2,(z0+z1)/2], 'axis':'x', 'angle':rot}
    if light: e['light_emission'] = light
    return e
def model(name, els, parent='armas:item/base_gun'):
    used = {f['texture'][1:] for e in els for f in e['faces'].values()}
    out(A+f'models/item/{name}.json', {'parent':parent,'textures':{**{c:f'armas:item/{c}' for c in sorted(used)},'particle':'armas:item/steel'},'elements':els})
M = lambda n: {'type':'minecraft:model','model':f'armas:item/{n}'}
def mag(kind, z, ext):
    L = 2 if ext else 0; b = 'dark'
    if kind == 'curve': return [box(1.1,5.4,8.2,z-1.2,z+1.2,b,-8), box(1.1,3.2-L,5.8,z-2,z+.4,b,-22)]
    if kind == 'straight': return [box(1.1,3.8-L,8.2,z-1.1,z+1.1,b,-4)]
    if kind == 'box': return [box(1.2,6.3-L,8.2,z-1.3,z+1.3,b)]
    if kind == 'gripmag': return [box(.9,3.4-L,4.8,9.6,11,b)]
    if kind == 'drum': return [box(6,11,12,z-3,z+3,b), box(4,11,12.05,z-4,z+4,b)]
    if kind == 'belt': return [box(3.6,4.6,8,z-1.6,z+1.6,'green',cx=7.4), box(1.6,8,8.8,z-1,z+1,'brass',cx=6.6)]
    if kind == 'tube': return [box(1.8,6.7,8.5,-2.5,4.5,b)]
    if kind == 'top': return [box(1.5,11,12,2,11,'glass')]
    if kind == 'cyl': return [box(2.2,8.2,10.4,5.6,8.2,'steel')]
    return []
shutil.rmtree(ROOT, ignore_errors=True)
for c, rgb in COL.items(): out(A+f'textures/item/{c}.png', png(rgb))
ry = lambda r,t,s: {'rotation':r,'translation':t,'scale':[s]*3}
out(A+'models/item/base_gun.json', {'gui_light':'side','display':{
  'firstperson_righthand':ry([0,0,0],[0,0,0],.62),'firstperson_lefthand':ry([0,0,0],[0,0,0],.62),
  'thirdperson_righthand':ry([0,0,0],[0,2.2,-2.5],.75),'thirdperson_lefthand':ry([0,0,0],[0,2.2,-2.5],.75),
  'gui':ry([0,90,0],[0,0,0],.5),'ground':ry([0,0,0],[0,3,0],.5),'fixed':ry([0,90,0],[0,0,0],.6)}})
lang = {}; stats = []
for line in G.strip().splitlines():
    f = line.split('|'); gid,name,cls,ammo = f[:4]
    dmg,iv,cap,spd,rel,auto,pel,rec = float(f[4]),float(f[5]),int(f[6]),float(f[7]),float(f[8]),f[9]=='1',int(f[10]),float(f[11])
    slots = f[12]; bl,hg,stock,mk,col,bull = f[13].split(','); bl,hg,bull = float(bl),float(hg),bull=='1'
    body = 'black' if col=='wood' else col; pist = cls=='pistol'; mz = 4-bl if not pist else 4-bl
    els = []
    if pist:
        els += [box(1.5,9,11,4,12,'gray' if col=='gray' else 'steel' if mk=='cyl' else 'dark'), box(1.3,8.2,9,5,11.6,body), box(1.3,4.4,9,9.4,11.4,'wood' if col=='wood' else body,-10)]
        if bl: els.append(box(1,9.6,10.8,mz,4,'steel'))
    else:
        els += [box(1.8,8,11,4,13,body), box(.8,9.4,10.2,mz,4,'steel'), box(1.3,4.6,8.2,9.6,11.4,'wood' if col=='wood' and stock!='rifle' else 'dark',-14)]
        if hg: els.append(box(1.7,8.6,10.7,4-hg,4,col if col!='wood' else 'wood'))
        if cls=='sg' and gid in('s686',): els.append(box(.8,8.5,9.3,mz,4,'steel'))
        s = {'solid':[box(1.4,7.2,10,13,20,col,0),box(1.5,6.2,10,18.5,20.2,'dark')],
             'rifle':[box(1.5,6.6,9.4,11,20,col,8,org=[8,9,12]),box(1.6,5.0,8.8,19,20.6,'dark')],
             'adj':[box(1,8.8,10,13,16,'steel'),box(1.4,7,10.3,15.5,19.5,col)],
             'skel':[box(.6,9.4,10,13,19,'steel'),box(.6,7.2,9.6,18.2,19,'steel')],
             'bull':[box(1.8,7.2,11,13,19,col),box(1.9,6.8,11,18.6,19.4,'dark')],'none':[]}[stock]
        els += s
        if cls=='lmg': els += [box(.4,5,9,mz+3,mz+3.5,'steel',20,cx=6.8),box(.4,5,9,mz+3,mz+3.5,'steel',20,cx=9.2)]
        if cls=='sr': els.append(box(1.6,9.6,10.2,10,10.6,'steel',cx=9.6))
    fz = 4.4 if pist and not bl else mz+.6
    els += [box(.3,10.2,11.9,fz,fz+.4,'dark')]
    irons = [box(.35,11,11.9,11.2,11.6,'dark',cx=7.5), box(.35,11,11.9,11.2,11.6,'dark',cx=8.5)]
    model(f'gun/{gid}', els); model(f'gun/{gid}_irons', irons)
    z = 14.5 if bull else 6
    parts = [M(f'gun/{gid}')]
    for i, s in enumerate('SMGCK'):
        cases = []
        for a,_,sl in ATT:
            if sl != s or s not in slots: continue
            if a in('reddot','holo'):
                w=1.8 if a=='holo' else 1.5; e=[box(1.2,11,11.6,6,8.6,'dark'),box(.2,11.5,13.4,6.4,6.8,'dark',cx=8-w/2),box(.2,11.5,13.4,6.4,6.8,'dark',cx=8+w/2),box(w+.2,13.3,13.5,6.4,6.8,'dark')]
            elif a in('x2','x4','x8'):
                l={'x2':2,'x4':3.2,'x8':4.6}[a]; e=[box(.8,11,11.8,6,8.6,'steel'),box(1.6,11.7,13.3,8-l,8+l,'dark'),box(2,11.5,13.5,7-l,8-l,'dark'),box(1.3,11.9,13.1,6.95-l,7-l,'glass')]
            elif s=='M':
                l,w,c={'silencer':(5,1.3,'dark'),'compensator':(1.8,1.2,'steel'),'flashhider':(2.2,1,'steel')}[a]; e=[box(w,9.8-w/2,9.8+w/2,mz-l,mz+.1,c)]
            elif s=='G':
                gz=4-max(hg,2)*.55; e=[box(.9,5.6,8.7,gz-.6,gz+.6,'dark')] if a=='vertical' else [box(.9,7.2,8.7,gz-1.6,gz+1.2,'dark',22)]
            elif s=='C':
                e=mag(mk,z,a=='extmag')
                if a=='quickmag': e=e+[box(1.3,(3.2 if mk=='gripmag' else 4.6),(3.6 if mk=='gripmag' else 5.2),(9.5 if mk=='gripmag' else z-1.6),(11.1 if mk=='gripmag' else z+1),'red')]
            else: e=[box(1.7,7.6,10.6,16,18.6,'tan')] if not pist else [box(.6,9.4,10,12,18,'steel'),box(1,7.4,10,18,18.8,'dark')]
            model(f'gun/{gid}_{a}', e); cases.append({'when':a,'model':M(f'gun/{gid}_{a}')})
        fb = {'type':'minecraft:empty'}
        if s=='S': fb = M(f'gun/{gid}_irons')
        if s=='C' and mag(mk,z,False): model(f'gun/{gid}_mag', mag(mk,z,False)); fb = M(f'gun/{gid}_mag')
        if s=='C' and fb['type']!='minecraft:empty':  # al recargar se quita el cargador y se dibuja aparte
            cases.append({'when':'none','model':{'type':'minecraft:empty'}})
            for a in ['mag']+[a for a,_,sl in ATT if sl=='C' and 'C' in slots]: out(A+f'items/{gid}_{a}.json', {'model':M(f'gun/{gid}_{a}')})
        if cases: parts.append({'type':'minecraft:select','property':'minecraft:custom_model_data','index':i,'cases':cases,'fallback':fb})
        elif fb['type']!='minecraft:empty': parts.append(fb)
    out(A+f'items/{gid}.json', {'model':{'type':'minecraft:composite','models':parts}})
    lang[f'item.armas.{gid}'] = name
    head = {'sr':2.5,'dmr':2.35,'ar':2.35,'smg':2.1,'sg':1.5,'lmg':2.3,'pistol':2.1}[cls]
    rng = {'sr':160,'dmr':110,'ar':70,'smg':35,'sg':12,'lmg':80,'pistol':25}[cls]
    stats.append(dict(id=gid,cls=cls,ammo=ammo,damage=dmg,interval=iv,mag=cap,speed=spd,reload=rel,auto=auto,pellets=pel,recoil=rec,slots=slots,head=head,range=rng,
                      spread={'sr':5,'dmr':3,'ar':2.6,'smg':2.2,'sg':3.2,'lmg':3.8,'pistol':2}[cls]))
out('armas_guns.json', stats)
icon = 'armas:item/base_icon'
out(A+'models/item/base_icon.json', {'gui_light':'side','display':{'gui':ry([25,40,0],[0,0,0],1.1),'ground':ry([0,0,0],[0,3,0],.5),'firstperson_righthand':ry([0,30,0],[0,2,0],.5),'thirdperson_righthand':ry([0,0,0],[0,3,0],.4)}})
for a,n,s in ATT:
    e = {'reddot':[box(5,5,6,5,11,'dark'),box(5,6,11,7,8,'dark'),box(3.6,7,10,6.9,8.1,'red')],'holo':[box(7,5,6.5,4,12,'dark'),box(7,6,12,6,8,'dark'),box(5.4,7,11,5.9,8.1,'glass')],
      'x2':[box(4,6,10,4,12,'dark'),box(3,6.5,9.5,3.9,12.1,'glass')],'x4':[box(4,6,10,2,14,'dark'),box(5,5.5,10.5,1,4,'dark'),box(3.6,6.2,9.8,.9,1.1,'glass')],
      'x8':[box(4,6,10,0,15,'dark'),box(6,5,11,-1,4,'dark'),box(4.6,5.7,10.3,-1.1,-.9,'glass')],
      'silencer':[box(4,6,10,0,15,'dark')],'compensator':[box(4,6,10,4,12,'steel'),box(4.2,7,9,6,7,'dark'),box(4.2,7,9,9,10,'dark')],'flashhider':[box(3,6.5,9.5,3,13,'steel')],
      'vertical':[box(3,2,12,6,10,'dark'),box(4,12,13.5,4,12,'steel')],'angled':[box(3,6,10,2,13,'dark',22)],'extmag':[box(3,0,15,5,11,'dark')],
      'quickmag':[box(3,3,13,5,11,'dark'),box(3.4,3,5,4.6,11.4,'red')],'tacstock':[box(3,5,11,3,12,'tan'),box(3.4,3,12,12,14,'dark')]}[a]
    model(f'att_{a}', e, icon); out(A+f'items/{a}.json', {'model':M(f'att_{a}')}); lang[f'item.armas.{a}'] = n
for a,c in (('casing','brass'),('casing_12','red')): model(a, [box(3 if a=='casing' else 4,6.5,9.5 if a=='casing' else 10.5,3,13,c), box(3.4 if a=='casing' else 4.4,6.3,9.7 if a=='casing' else 10.7,12,13.4,'brass')], icon); out(A+f'items/{a}.json', {'model':M(a)})
for a,n in AMMO.items():
    c = {'762':'brass','556':'green','9':'tan','45':'gray','12':'red','300':'steel'}[a]
    model(f'ammo_{a}', [box(9,3,9,4,12,c),box(9.2,5,7,3.9,12.1,'dark'),box(7,9,10.5,5,11,'brass')], icon); out(A+f'items/ammo_{a}.json', {'model':M(f'ammo_{a}')}); lang[f'item.armas.ammo_{a}'] = 'Munición '+n
for a,n,e in (('venda','Venda',[box(5,5,10,5,11,'white'),box(5.2,6.8,8.2,4.9,11.1,'red')]),('botiquin','Botiquín',[box(11,4,11,4,12,'red'),box(6,6.8,8.2,3.9,12.1,'white'),box(1.6,5,10,3.9,12.1,'white'),box(3,11,12,7,9,'dark')])):
    model(f'heal_{a}', e, icon); out(A+f'items/{a}.json', {'model':M(f'heal_{a}')}); lang[f'item.armas.{a}'] = n
for a,n,e in (('granada','Granada',[box(5,4,10,5.5,10.5,'green'),box(3,10,12,6.5,9.5,'steel'),box(1.2,9,13,9.5,11,'brass')]),('humo','Granada de humo',[box(5,3,12,5.5,10.5,'gray'),box(5.2,6,8,5.4,10.6,'white'),box(2,12,13.5,7,9,'dark')]),
    ('aturdidora','Granada aturdidora',[box(4.4,3,12,6,10,'steel'),box(4.8,5,6.5,5.8,10.2,'dark'),box(2,12,13.5,7,9,'dark')]),('molotov','Cóctel molotov',[box(5,3,9,5.5,10.5,'glass'),box(2.4,9,12,6.8,9.2,'glass'),box(1.6,12,14.5,7.2,8.8,'white')]),
    ('cuchillo','Cuchillo',[box(1.2,5.5,8.2,-2,8,'steel'),box(2,5,8,8,14,'dark'),box(2.4,4.6,8.6,7.6,8.4,'gray')]),('sarten','Sartén',[box(9,6,7.4,-3,6,'dark'),box(9.6,7.4,8,-3.3,6.3,'steel'),box(1.8,6,7.4,6,14,'dark')])):
    model(f'mano_{a}', e, icon); out(A+f'items/{a}.json', {'model':M(f'mano_{a}')}); lang[f'item.armas.{a}'] = n
# Vehiculos: morro hacia -Z, ruedas en y=0. A escala 2 un bloque son 8 px; la moto va a 16 y el avion a 2
def two(d, *a, **k): return [box(*a, cx=8-d, **k), box(*a, cx=8+d, **k)]
def wheel(w, r, z, hub, d=0):
    cs = [8-d, 8+d] if d else [8]; e = []
    for c in cs: e += [box(w,0,2*r,z-r*.42,z+r*.42,'dark',cx=c), box(w,r*.58,r*1.42,z-r,z+r,'dark',cx=c), box(w-.1,r*.3,r*1.7,z-r*.7,z+r*.7,'dark',cx=c), box(w+.3,r*.6,r*1.4,z-r*.4,z+r*.4,hub,cx=c)]
    return e
VEH = {
 'coche': ('Coche', wheel(2.6,2.8,-3,'steel',7.2) + wheel(2.6,2.8,20,'steel',7.2) + [box(12.6,2.6,5,-9,26,'dark'),box(15.4,5,9.2,-9,2,'green'),box(10,5.6,8.2,-9.4,-9,'dark'),box(16,3.4,4.8,-10,-8.8,'steel'),box(15.4,5,9,20,26,'green'),box(16,3.4,4.8,25.8,26.8,'steel'),
   box(14.8,9.2,9.8,.4,2.2,'dark'),box(14.8,12,12.6,1.6,2.3,'dark'),box(11.6,5,6.4,14,18.6,'dark'),box(11.6,6.4,11.8,18,19,'dark'),box(14.8,16.4,17.2,12.6,13.4,'steel'),box(3,9,10.4,3.4,4.2,'dark',cx=4.6),box(4.4,9,11,21,25,'tan',cx=5)]
   + two(5.4,2.4,6.2,8.4,-9.6,-9,'white') + two(5.8,2,6,7.4,26,26.3,'red') + two(7.1,1.2,5,9.4,2,20,'green') + two(7,.8,9.2,12.6,1.6,2.3,'dark') + two(7,.8,9,17.2,12.6,13.4,'steel') + two(3.4,4.6,5,6.4,6,11,'dark') + two(3.4,4.6,6.4,12,10.6,11.6,'dark')),
 'moto': ('Moto', wheel(2.2,4.6,-4,'steel') + wheel(2.8,4.6,21,'steel') + [box(2.2,5,9,1,18,'dark'),box(5.4,3.4,9,4,11.6,'steel'),box(4.6,9.6,13.6,1.4,9,'red'),box(4.2,10.4,12.6,9,21,'dark'),box(13,15.2,16.2,-1,0,'dark'),box(3.6,11.6,14.8,-3.6,-1.6,'white'),box(4.4,11.4,15,-1.8,-.6,'red'),
   box(2.8,9.4,10.2,-7,1,'red'),box(3.4,9.6,10.6,16,26.4,'red'),box(2,9.4,10.8,26,26.8,'red'),box(1.6,3.4,5,9,24,'steel',cx=11.4)] + two(1.5,.9,3.6,15.6,-3.6,-2.2,'steel',rot=-14)),
 'barca': ('Barca', [box(15,0,2.6,-3,26,'white'),box(11.6,.6,3.4,-7.6,-3,'white'),box(7,1.6,4,-11,-7.6,'white'),box(3,2.8,5.4,-13,-11,'white'),box(12.6,2.6,3,-3,25,'tan'),box(15.4,2.6,6.6,25,26.2,'red'),box(12,3,5.4,6.4,9.8,'dark'),box(12,3,5.4,16.4,19.8,'dark'),box(5,3,8.6,.4,3,'white',cx=4.6),box(3,8,9.2,3,3.6,'dark',cx=4.6),
   box(4.4,3.6,11,26.2,30.4,'dark'),box(4.6,9,10,26.1,30.5,'red'),box(1.6,-5,3.6,27.2,29.2,'steel')] + two(7,1.4,2.6,6.6,-3,25,'red') + two(5.2,1.4,3.4,6.6,-7.6,-3,'red') + two(2.9,1.4,4,6.6,-11,-7.6,'red')),
 'avion': ('Avión', [box(6,5,11,-11,20,'green'),box(5,5.5,10.4,-14,-11,'green'),box(3.4,6.2,9.4,-16,-14,'dark'),box(4.6,9.4,11.6,-12,-7,'glass'),box(4.6,6.4,10.8,20,26,'green'),box(3.2,7.8,10.6,26,31,'green'),box(1,10.6,19.4,24,31,'green'),box(1.1,17,19.5,24,31.1,'red'),box(20,9.8,10.6,25,30.4,'green'),
   box(47,10.4,11.6,-2,6,'green'),box(6.2,7.4,8.2,-10.8,19.8,'white')] + two(23,1.4,10.3,11.8,-2.1,6.1,'red') + [q for d in (8.4,16.4) for q in two(d,3,8.4,11.4,-6,4,'dark') + two(d,8,9.7,10.1,-6.6,-6.3,'steel') + two(d,.5,5.9,13.9,-6.6,-6.3,'steel')])}
for a,(n,e) in VEH.items():
    model(f'veh_{a}', e, icon); out(A+f'items/{a}.json', {'model':M(f'veh_{a}')}); lang[f'item.armas.{a}'] = n; lang[f'entity.armas.{a}'] = n
lang.update({'key.armas.lean_left':'Inclinarse a la izquierda','key.armas.lean_right':'Inclinarse a la derecha'})
lang.update({'key.armas.guide':'Mostrar u ocultar la ayuda','key.armas.lamp':'Linterna y visión nocturna','key.armas.prone':'Tumbarse','key.armas.throw':'Lanzar granada','key.armas.melee':'Golpe cuerpo a cuerpo','key.armas.fire_mode':'Modo de disparo'})
lang.update({'itemGroup.armas.main':'Armas','key.category.armas.main':'Armas','key.armas.reload':'Recargar','key.armas.equip':'Equipar arma','key.armas.modes':'Elegir modo (anfitrión)','key.armas.map':'Mapa','key.swapOffhand':'Coger del suelo',
 'death.attack.armas.bullet':'%1$s cayó en el tiroteo','death.attack.armas.bullet.player':'%2$s abatió a %1$s','death.attack.armas.bullet.item':'%2$s abatió a %1$s con %3$s'})
for l in ('es_es','es_mx','es_ar','en_us'): out(A+f'lang/{l}.json', lang)
out('data/armas/damage_type/bullet.json', {'exhaustion':0.0,'message_id':'armas.bullet','scaling':'never'})
for t in ('bypasses_cooldown','no_knockback'): out(f'data/minecraft/tags/damage_type/{t}.json', {'values':['armas:bullet']})
print(len(stats),'armas,',len(ATT),'accesorios')

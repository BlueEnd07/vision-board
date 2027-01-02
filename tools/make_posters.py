# Draws the posters for the home screen picture. Original art, drawn for this app. Square, flat background, so they can sit on any widget shape.
import math,random,sys
random.seed(4)
# a small hand-drawn alphabet: strokes on a 0..10 wide, 0..14 tall grid
L={'A':'M0 14L4.500 0L9 14M1.800 9.500L7.500 9','B':'M0 0V14M0 .5C8 -1 8 6.500 .5 6.500C10 6 10 14.500 0 13.800','C':'M8 2C5 -1.500 0 1 0 7C0 13.500 5 15.500 8.500 12','D':'M0 0V14M0 .3C11 -.5 11 14.500 0 13.800',
'E':'M7.500 .2L0 .5V13.800L8 13.500M0 7L6.500 6.600','F':'M7.500 .2L0 .5V14M0 7L6.500 6.600','G':'M8 2C5 -1.500 0 1 0 7C0 14 5 15 8.500 12V7.800L5 8','H':'M0 0V14M8 0V14M0 7.200L8 6.800','I':'M1 0V14','K':'M0 0V14M7.500 0L.3 7.500L8 14',
'L':'M0 0V13.800L7 13.500','M':'M0 14L1 0L5.500 9L10 0L11 14','N':'M0 14V0L8 14V0','O':'M4.500 0C-1.500 0 -1.500 14 4.500 14C10.500 14 10.500 0 4.500 0','P':'M0 14V0C10 -1 10 8 .3 7.800','R':'M0 14V0C10 -1 9.500 7.500 .3 7.300L8 14',
'S':'M7.500 2C5 -1.200 .5 0 .8 3.500C1 7.500 8 6 8 10.500C8 14.800 2 15 0 11.800','T':'M0 .5L9 0M4.500 .3V14','U':'M0 0V9C0 15.500 8 15.500 8 9V0','V':'M0 0L4.500 14L9 0','W':'M0 0L3 14L6 4L9 14L12 0','Y':'M0 0L4.500 7L9 0M4.500 7V14',' ':''}
W={'I':2,'M':12,'W':12,' ':5,'A':9,'T':9,'V':9,'Y':9,'O':9,'L':7,'E':8,'F':7.5}
def text(t,cx,y,s,col,sw,gap=4.6):
    w=sum(W.get(c,8.3)+gap for c in t)-gap;x=cx-w*s/2;o=''
    for c in t:
        o+=f'<path d="{L[c]}" transform="translate({x:.0f} {y+random.uniform(-.5,.5)*s:.0f}) rotate({random.uniform(-4,4):.1f}) scale({s})"/>';x+=(W.get(c,8.3)+gap)*s
    return f'<g fill="none" stroke="{col}" stroke-width="{sw/s:.2f}" stroke-linecap="round" stroke-linejoin="round">{o}</g>'
E=lambda x,y,rx,ry,f,r=0,e='':f'<ellipse cx="{x}" cy="{y}" rx="{rx}" ry="{ry}" fill="{f}" transform="rotate({r} {x} {y})" {e}/>'
P=lambda d,f:f'<path d="{d}" fill="{f}"/>'
K=lambda d,c,w:f'<path d="{d}" fill="none" stroke="{c}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round"/>'
def eye(x,y,r,px=0,py=0,white='#fff6e3',ink='#1d1a1c'):return E(x,y,r,r,white)+E(x+px,y+py,r*.48,r*.48,ink)

def gym():
    o,d,c='#f08a2c','#2a1a1c','#fbe3b8'
    s=text('GYM TIME',500,70,7.8,'#fff3df',26)
    # bar and plates
    bar=K('M120 372Q500 330 880 372',d,20)
    for x,sg in((170,-1),(830,1)):bar+=f'<g transform="rotate({sg*5} {x} 365)"><rect x="{x-26}" y="262" width="52" height="206" rx="20" fill="#27566b"/><rect x="{x+sg*46-18}" y="292" width="36" height="146" rx="15" fill="#f4c33c"/></g>'
    tail=K('M640 800C800 820 830 700 770 640',o,44)+K('M795 752l34 14M800 700l34 -6',d,15)
    legs=K('M420 800C340 830 330 880 338 930',o,86)+K('M580 800C660 830 670 880 662 930',o,86)+E(322,944,66,26,o)+E(678,944,66,26,o)+K('M300 872l50 12M296 905l46 6M700 872l-50 12M704 905l-46 6',d,14)
    arms=K('M400 620C300 580 290 470 318 372',o,70)+K('M600 620C700 580 710 470 682 372',o,70)+K('M276 470l44 6M282 520l44 -4M724 470l-44 6M718 520l-44 -4',d,14)
    body=P('M390 560C350 680 350 800 400 850Q500 890 600 850C650 800 650 680 610 560Q500 520 390 560Z',o)+E(500,735,88,112,c)+K('M366 640l56 14M358 700l50 8M362 760l44 2M634 640l-56 14M642 700l-50 8M638 760l-44 2',d,16)
    paws=E(318,360,44,40,o)+E(682,360,44,40,o)+K('M302 346v24M320 343v26M666 343v26M684 346v24'.replace('684','700'),d,8)
    head=E(400,430,38,38,o)+E(600,430,38,38,o)+E(400,432,18,18,c)+E(600,432,18,18,c)+P('M376 500C370 400 440 384 500 384S630 400 624 500C622 590 560 620 500 620S378 590 376 500Z',o)+E(462,566,52,42,c,-8)+E(538,566,52,42,c,8)
    head+=K('M500 394v40M468 400l8 32M532 400l-8 32M384 498l42 8M388 540l34 -4M616 498l-42 8M612 540l-34 -4',d,13)+eye(446,490,26,6,4)+eye(554,490,26,-6,4)+K('M414 458l52 14M586 458l-52 14',d,13)
    head+=P('M476 536Q500 524 524 536Q514 560 500 562Q486 560 476 536Z',d)+K('M500 562v14M456 590Q500 566 544 590',d,10)+K('M330 320l-26 -30M360 296l-10 -34',"#fff3df",11).replace('330 320','700 250').replace('360 296','740 262') 
    return '#ef8fa6',E(500,958,300,16,'#d9718b')+tail+legs+arms+body+bar+paws+head+s

def read():
    w,b,ink='#fffaf0','#ee7d2b','#21325e'
    s=text('DEVOUR',322,70,7,ink,21)+text('A BOOK',300,202,7,ink,21)
    # pelican, head right, book in its beak
    body=P('M150 1000C120 820 190 690 330 680C440 672 470 600 470 500C470 380 560 330 640 350C720 372 740 450 700 520C640 620 640 720 660 1000Z',w)
    wing=P('M170 1000C170 860 260 780 400 790C470 800 480 900 440 1000Z','#c9d6e6')+K('M250 1000C260 920 300 880 350 872M330 1000C336 940 360 916 400 908',ink,10)
    low=P('M640 500C700 660 860 700 960 560L690 470Z','#f6a84a')
    book=f'<g transform="rotate(-14 820 470)"><rect x="716" y="404" width="210" height="122" rx="8" fill="#b8322f"/><rect x="730" y="420" width="200" height="90" fill="#fff6e3"/>'+K('M736 442H926M736 464H926M736 486H926','#d8c7a4',6)+'<path d="M716 404h210v20H736v82h190v20H716z" fill="#b8322f"/></g>'
    up=P('M660 400C760 380 880 360 980 330C990 360 960 384 930 396L700 470Z',b)
    face=P('M600 400C630 372 690 380 706 420C716 456 690 486 650 484C610 480 584 440 600 400Z','#f9d7a8')+eye(650,428,30,7,5)+K('M584 352C566 330 562 314 568 296M610 344C602 322 604 306 616 292M636 342C634 324 642 310 654 302',ink,10)
    lines=K('M900 236l20 -40M950 262l36 -28M856 226l2 -44',ink,13)
    return '#f5c52f',low+body+wing+book+up+face+lines+s

def water():
    g,dk,ink='#6f86a8','#566c8f','#1b2c4c'
    s=text('DRINK UP',500,70,8,'#1b2c4c',24)
    body=P('M180 1000C170 820 300 720 470 720S760 820 750 1000Z','#5f7699')
    ears=P('M330 420C200 330 90 400 100 540C110 660 220 720 330 660Z',g)+P('M318 470C240 420 160 450 164 548C170 620 240 660 318 620Z','#f3a9a4')+P('M560 420C680 330 800 390 790 530C780 650 680 710 570 660Z',g)+P('M574 470C650 420 724 446 724 540C718 612 650 652 578 620Z','#f3a9a4')
    head=P('M300 520C300 390 370 330 450 330S600 390 600 520C600 650 560 730 450 730S300 650 300 520Z',g)
    glass='<path d="M700 700H900L876 950H724Z" fill="#eafaff" opacity=".85"/><path d="M709 780Q756 760 800 780T892 780L876 950H724Z" fill="#2f7be0"/>'+K('M700 700L724 950H876L900 700',ink,12)
    trunk=K('M466 700C490 800 530 850 590 830C660 800 640 640 740 620C800 610 806 680 804 800',dk,104)+K('M450 600C450 760 500 860 590 830C660 800 640 640 740 620C800 610 806 680 804 800',g,84)
    wr=K('M418 690l56 -10M432 750l54 -20M470 812l42 -38M560 790l12 50M620 730l44 26M668 640l30 40',dk,10)
    face=eye(378,520,28,8,4)+eye(522,520,28,8,4)+K('M344 474q30 -22 62 -6M494 468q32 -14 62 6',ink,12)+K('M400 380q50 -24 100 0',dk,10)
    tusk=P('M388 640C380 690 400 720 426 726C424 690 420 664 424 640Z','#fff6e3')+P('M512 640C520 690 500 712 486 720C484 690 480 664 476 640Z','#fff6e3')
    drops=''.join(f'<path d="M{x} {y}c{r} {r*1.5} {r} {r*2.6} 0 {r*2.6}s-{r} -{r*1.1} 0 -{r*2.6}z" fill="#2f7be0"/>' for x,y,r in((690,560,18),(880,590,22),(930,500,15),(800,480,14)))
    return '#a9dcec',body+ears+head+tusk+'<g>'+glass+'</g>'+trunk+wr+face+drops+s

def protein():
    b,dk,ink,cr='#7a4a2e','#5c3520','#2a1712','#e9c296'
    s=text('EAT YOUR',500,54,6.8,'#fff3df',22)+text('PROTEIN',500,180,6.8,'#fff3df',22)
    body=P('M160 1000C170 800 300 740 440 740S720 800 740 1000Z',b)+P('M330 1000C330 880 380 830 440 830S560 880 560 1000Z',cr)
    head=E(282,420,66,64,b)+E(598,420,66,64,b)+E(282,424,34,32,cr)+E(598,424,34,32,cr)+P('M230 580C230 430 320 380 440 380S650 430 650 580C650 720 560 780 440 780S230 720 230 580Z',b)
    face=E(440,656,140,104,cr)+P('M352 660Q440 640 528 660C530 740 490 764 440 764S350 740 352 660Z','#8f2630')+E(440,738,52,22,'#ef8f8a')+P('M392 590Q440 566 488 590C484 622 462 636 440 636S396 622 392 590Z',ink)+eye(346,536,30,12,4)+eye(534,536,30,12,4)+K('M312 484q30 -26 64 -10M502 472q34 -14 62 12',ink,13)
    egg=P('M610 560C560 470 660 400 740 430C800 380 930 420 920 520C980 590 920 700 830 680C770 740 640 700 650 630C620 620 612 590 610 560Z','#fffaf0')+E(776,560,80,76,'#f7b21e')+E(750,532,22,14,'#ffdf86',-30)
    fork=K('M776 640V960','#d9dfe4',26)+K('M730 640q0 70 46 70t46 -70M776 640v60','#d9dfe4',16)
    arm=K('M650 900C700 930 730 900 770 862',b,92)+E(778,850,58,52,b)+K('M748 830l-6 30M776 824v32M804 830l6 30',dk,9)
    return '#e2603a',body+fork+egg+head+face+arm+s

def steps():
    p,dk,ink='#f27a93','#d4546f','#26201f'
    s=text('KEEP',236,80,7.6,'#fff3df',24)+text('GOING',262,222,7.6,'#fff3df',24)
    leg=K('M520 640C500 720 420 760 400 800C384 840 360 868 330 890',dk,24)+K('M590 640C620 710 690 750 700 800L716 890',p,24)
    def shoe(x,y,r,c):return f'<g transform="translate({x} {y}) rotate({r})"><path d="M-46 -40C-20 -50 0 -46 10 -30C40 -16 86 -14 92 16C94 30 90 34 80 34H-44C-54 34 -56 10 -46 -40Z" fill="{c}"/><path d="M-52 22H94V34Q94 44 82 44H-42Q-54 44 -52 22Z" fill="#fff6e3"/><path d="M4 -22l18 -12M22 -12l18 -12M-40 -14h26" stroke="#fff6e3" stroke-width="8" stroke-linecap="round"/></g>'
    shoes=shoe(330,900,24,'#f5c52f')+shoe(716,912,-6,'#f5c52f')
    body=P('M330 560C330 450 450 420 560 440C700 450 740 540 700 610C650 690 480 700 410 650C360 640 330 610 330 560Z',p)+P('M330 540C280 530 250 560 232 600C280 596 300 620 350 620Z',dk)+P('M420 540C470 490 590 500 620 560C580 640 470 640 420 540Z',dk)+K('M470 560q50 34 110 16M456 530q60 20 130 6','#f27a93',9)
    neck=K('M664 540C800 500 700 380 690 310C682 230 760 190 820 220',p,56)
    head=E(812,246,64,54,p)+P('M856 216C920 226 950 270 936 330C920 350 900 340 896 316C890 292 866 290 846 284Z','#fff6e3')+P('M940 290C944 320 930 352 916 342C900 336 900 316 894 306Z',ink)+eye(816,236,22,5,3)+K('M790 204q20 -16 46 -6',ink,10)
    band=K('M754 222Q800 176 868 206','#f5c52f',22)
    wind=K('M150 560h110M110 640h130M170 720h90','#fff3df',14)
    return '#2f8f6b',E(520,958,330,14,'#24765a')+leg+neck+body+shoes+head+band+wind+s

def rest():
    o,c,ink='#c98f5a','#f3d9b0','#2b2030'
    s=text('WELL DONE',500,70,7.2,'#ffe9b8',24)
    moon=P('M790 280A92 92 0 1 0 858 420A78 78 0 1 1 790 280Z','#ffd667')
    stars=''.join(f'<path d="M{x} {y-r}Q{x} {y} {x+r} {y}Q{x} {y} {x} {y+r}Q{x} {y} {x-r} {y}Q{x} {y} {x} {y-r}Z" fill="#ffe9b8"/>' for x,y,r in((170,340,24),(300,440,15),(560,330,18),(900,560,18),(110,560,14)))
    bed='<rect x="90" y="760" width="820" height="150" rx="60" fill="#e5636b"/>'+K('M150 912v40M850 912v40','#8d3342',26)
    pill='<rect x="130" y="650" width="300" height="150" rx="66" fill="#fff6e3"/>'
    body=P('M330 800C330 640 480 580 640 590C800 600 870 690 860 800Z',o)+P('M420 800C420 690 520 636 650 640C790 650 860 720 858 800Z','#4f79c7')+K('M500 800q20 -80 90 -110M640 800q10 -80 60 -112M770 800q0 -60 30 -84','#8fb0ea',14)
    head=E(214,600,38,40,o)+E(376,600,38,40,o)+E(214,602,18,20,c)+E(376,602,18,20,c)+P('M180 690C180 610 230 576 296 576S412 610 412 690C412 760 360 790 296 790S180 760 180 690Z',o)+E(296,724,66,48,c)+K('M220 672q20 20 44 0M328 672q20 20 44 0',ink,12)+P('M274 700Q296 690 318 700Q312 720 296 722Q280 720 274 700Z',ink)+K('M276 742q20 16 40 0',ink,9)
    z=text('Z',470,500,5,'#ffe9b8',15)+text('Z',530,430,3.8,'#ffe9b8',13) if 'Z' in L else ''
    return '#2c3566',moon+stars+bed+pill+body+head+z+s
L['Z']='M0 0H8L0 14H8.500'
ALL=dict(gym=gym,read=read,water=water,protein=protein,steps=steps,rest=rest)
def page(n):
    bg,g=ALL[n]()
    return bg,f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1000 1000" width="720" height="720"><defs>
<filter id="r" x="-5%" y="-5%" width="110%" height="110%"><feTurbulence type="fractalNoise" baseFrequency=".035" numOctaves="3" seed="3" result="n"/><feDisplacementMap in="SourceGraphic" in2="n" scale="9" result="d"/><feTurbulence type="fractalNoise" baseFrequency=".5 .7" numOctaves="2" seed="8" result="g"/><feColorMatrix in="g" type="matrix" values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  2.600 0 0 0 -1.35" result="h"/><feComposite in="h" in2="d" operator="in" result="s"/><feComponentTransfer in="s" result="s2"><feFuncA type="linear" slope=".2"/></feComponentTransfer><feMerge><feMergeNode in="d"/><feMergeNode in="s2"/></feMerge></filter></defs>
<rect width="1000" height="1000" fill="{bg}"/><g filter="url(#r)">{g}</g></svg>'''
if __name__=='__main__': # writes one SVG each; turn them into 720 by 720 WebP files for app/assets/poster
    out=sys.argv[1]
    for n in ALL:open(f'{out}/{n}.svg','w').write(page(n)[1])

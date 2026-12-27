const rect=(x,y,w,h,fill,more='')=>'<rect x="'+x+'" y="'+y+'" width="'+Math.max(0,w)+'" height="'+h+'" fill="'+fill+'" '+more+'/>';
const line=(x,y,x2,y2,color,w=1,more='')=>'<path d="M'+x+' '+y+'L'+x2+' '+y2+'" stroke="'+color+'" stroke-width="'+w+'" fill="none" '+more+'/>';
const circ=(x,y,r,fill,more='')=>'<circle cx="'+x+'" cy="'+y+'" r="'+r+'" fill="'+fill+'" '+more+'/>';
const poly=(points,fill,stroke='none',sw=1)=>'<polygon points="'+points+'" fill="'+fill+'" stroke="'+stroke+'" stroke-width="'+sw+'"/>';
const grad=(id,stops,x2='0%',y2='100%')=>'<linearGradient id="'+id+'" x1="0" y1="0" x2="'+x2+'" y2="'+y2+'">'+stops.map(([at,c])=>'<stop offset="'+at+'" stop-color="'+c+'"/>').join('')+'</linearGradient>';
const U=id=>'url(#'+id+')';
const seg=(l,r,y,h,step,color,active,x)=>{let s='';for(let k=l;k<=r-step+1;k+=step){s+=rect(k,y,step-1,h,k+step/2<=x?active:color)}return s};
const loop=(a,b,step,f)=>{let s='';for(let k=a;k<=b;k+=step)s+=f(k);return s};
const svg=(body,defs='',w=W,h=E)=>'<svg xmlns="http://www.w3.org/2000/svg" width="'+w+'" height="'+h+'" viewBox="0 0 '+w+' '+h+'"><defs>'+defs+'</defs>'+body+'</svg>';
function ext(t,p,pressed=false,part='all'){
 p=Math.max(0,Math.min(1,p));
 let left=13,right=262,x=left+(right-left)*p, defs='',s='', thumb='', k=pressed?1:0;
 const frame=(base,top,bottom)=>rect(0,0,275,26,base)+rect(0,0,275,1,top)+rect(0,25,275,1,bottom);
 const lane=(y,h,bg,active)=>rect(left,y,right-left,h,bg)+rect(left,y,x-left,h,active);
 switch(t){
 case 'expensivehifi11':
  defs=grad('metal',[[0,'#9b9b9b'],[.12,'#e5e5e5'],[.33,'#c2c2c2'],[.75,'#a5a5a5'],[1,'#777']])+grad('car',[[0,'#eff0ed'],[.38,'#b6b9b8'],[.52,'#f1f1ef'],[1,'#6a6b6b']])+grad('slot',[[0,'#101112'],[.5,'#343434'],[1,'#0a0a0a']]);
  s=frame(U('metal'),'#565656','#555')+loop(2,24,2,y=>line(2,y,273,y,'#ffffff',.18,'opacity=".35"'))+circ(5,13,2.4,'#535353','stroke="#e2e2e2"')+line(3.5,13,6.5,13,'#bcbcbc',.7)+circ(270,13,2.4,'#535353','stroke="#e2e2e2"')+line(268.5,13,271.5,13,'#bcbcbc',.7);
  s+=rect(9,7,257,13,'#747474','rx="2" stroke="#dedede"')+rect(11,8,253,10,U('slot'),'rx="1"')+lane(12,2,'#3e3e3e','#e4bd6c')+loop(15,261,12,z=>line(z,8,z,10,'#c9c9c7',.65,'opacity=".8"'));
  thumb=rect(x-7,6+k,14,14,U('car'),'rx="2" stroke="#555" stroke-width="1"')+line(x-5,7+k,x+5,7+k,'#fff',.6)+loop(-3,3,2,z=>line(x+z,10+k,x+z,16+k,'#535b5b',.65))+rect(x-1,10+k,2,6,'#efcf92');
 break;
 case 'CarnivalNight':
  defs=grad('night',[[0,'#060819'],[.65,'#111534'],[1,'#060a15']])+grad('red',[[0,'#ffd9a0'],[.25,'#f93c3e'],[.6,'#a31324'],[1,'#4a0824']]);
  s=frame(U('night'),'#425a75','#10131d')+rect(0,2,275,1,'#1f6e8c')+rect(0,22,275,2,'#553b84')+loop(2,272,9,z=>poly(z+',24 '+(z+3)+',21 '+(z+6)+',24','#b07129'))+rect(9,7,257,12,'#060814','stroke="#6e627a"')+line(11,9,264,9,'#cda53e',.8)+line(11,17,264,17,'#277e94',.9)+lane(12,3,'#203745','#f4c458')+loop(17,258,13,z=>circ(z,6,1.1,z<=x?'#ffc857':'#4e4a31'));
  thumb=poly((x)+','+(5+k)+' '+(x+8)+','+(13+k)+' '+x+','+(21+k)+' '+(x-8)+','+(13+k), '#c4d8e4','#233b64',1)+poly(x+','+(7+k)+' '+(x+6)+','+(13+k)+' '+x+','+(19+k)+' '+(x-6)+','+(13+k),U('red'),'#ffcd69',.65)+circ(x-1,11+k,1.5,'#fff1b6');
 break;
 case 'Commander_Keen_4':
  s=frame('#201c17','#42372b','#100e0c')+rect(0,1,275,4,'#85501a')+loop(2,268,11,z=>poly(z+',1 '+(z+4)+',1 '+(z+6)+',4 '+(z+3)+',5','#b06f25'))+rect(0,22,275,4,'#8c531d')+loop(0,274,8,z=>rect(z,22,5,1,'#2e9a31'))+rect(7,7,261,13,'#5e3310','stroke="#0a0a0a" stroke-width="1.5"')+rect(10,9,255,9,'#151413','stroke="#b77829"')+seg(13,263,11,5,8,'#5d4c35','#fbb23a',x);thumb=rect(x-7,6+k,14,14,'#070707')+poly((x-6)+','+(9+k)+' '+(x-3)+','+(6+k)+' '+(x+3)+','+(6+k)+' '+(x+6)+','+(9+k)+' '+(x+6)+','+(17+k)+' '+(x+3)+','+(20+k)+' '+(x-3)+','+(20+k)+' '+(x-6)+','+(17+k),'#ec5417','#ffba55',1)+rect(x-3,10+k,6,6,'#fff2b5')+rect(x-2,11+k,4,4,'#a74816');
 break;
 case 'Microchip_2':
  s=frame('#075c50','#20352e','#263225')+rect(0,2,275,1,'#e3b831')+rect(0,23,275,1,'#e3b831')+loop(8,267,14,z=>{let q=z+((z%3)-1)*2;return '<path d="M'+z+' 0V5L'+q+' 7V9M'+(z+4)+' 26V22L'+(z+7)+' 19" stroke="#bfa837" stroke-width=".8" fill="none"/>'+circ(q,7,1.2,'#e5bd59')+circ(z+7,19,.8,'#d9d5c1')})+rect(7,8,261,11,'#003e36','stroke="#d7b855" stroke-width=".8"')+line(left,13,right,13,'#8a742e',1.7)+line(left,13,x,13,'#8ee8da',2)+loop(10,265,17,z=>circ(z,13,1.3,z<=x?'#d3ffff':'#ac9b3a','stroke="#0b2927" stroke-width=".5"'));
  thumb=rect(x-7,6+k,14,14,'#1a1c21','stroke="#a4aba3" stroke-width="1"')+loop(-5,5,3.3,z=>rect(x+z,4+k,1.5,3,'#d5d8cd')+rect(x+z,19+k,1.5,3,'#d5d8cd'))+rect(x-4.5,9+k,9,8,'#2b3134','stroke="#080e10"')+circ(x-3,10.5+k,.8,'#ebce63')+rect(x-2.5,13+k,5,1.5,'#b0f9eb');
 break;
 case 'Necromech':
  defs=grad('bio',[[0,'#3c293e'],[.17,'#98809b'],[.4,'#5d4666'],[.8,'#35263d'],[1,'#1c1323']])+grad('rib',[[0,'#b1a0b2'],[.5,'#654b73'],[1,'#22182b']])+grad('clamp',[[0,'#d7c5d6'],[.3,'#8b7294'],[.6,'#524260'],[1,'#302436']]);
  s=frame(U('bio'),'#2a1e30','#130f17')+rect(6,4,263,18,'#231b2c','rx="9" stroke="#9c8298" stroke-width="1.2"')+rect(10,8,255,10,'#302238','rx="5" stroke="#120f18"')+loop(14,261,5,z=>rect(z,9,3,8,U('rib'),'rx="1" opacity=".86"'))+rect(left,12,x-left,2,'#c6b1ce','rx="1"');thumb=poly((x-8)+','+(9+k)+' '+(x-5)+','+(5+k)+' '+(x+5)+','+(5+k)+' '+(x+8)+','+(9+k)+' '+(x+8)+','+(17+k)+' '+(x+5)+','+(21+k)+' '+(x-5)+','+(21+k)+' '+(x-8)+','+(17+k),U('clamp'),'#211927',1)+rect(x-3,8+k,6,10,'#22182c','rx="3" stroke="#d3bcd5" stroke-width=".8"')+rect(x-1,10+k,2,6,'#cab0e2','rx="1"');
 break;
 case 'Super_Mario_Land':
  s=frame('#718cf2','#22212c','#14151c')+rect(0,1,275,2,'#f7d279')+rect(0,23,275,2,'#171315')+loop(0,274,10,z=>rect(z,24,8,2,'#f19942'))+rect(7,7,261,13,'#1d2132','stroke="#0b0e19" stroke-width="1.5"')+rect(9,9,257,9,'#455775')+loop(11,262,9,z=>{let f=z+4<=x;return rect(z,10,8,7,f?'#e47f24':'#35486e','stroke="#222338" stroke-width=".7"')+rect(z+1,11,6,1,f?'#ffcf76':'#596f9f')+rect(z+1,15,6,1,f?'#984416':'#233553')});
  thumb=poly((x-4)+','+(5+k)+' '+(x+4)+','+(5+k)+' '+(x+7)+','+(8+k)+' '+(x+7)+','+(18+k)+' '+(x+4)+','+(21+k)+' '+(x-4)+','+(21+k)+' '+(x-7)+','+(18+k)+' '+(x-7)+','+(8+k),'#ef9b2c','#221e1a',1.2)+rect(x-3,7+k,6,12,'#ffe580')+rect(x-1,8+k,2,10,'#b85c1d')+rect(x-4,8+k,1,10,'#fff4a6');
 break;
 case 'Super_Mario_Land_First_GB_Model':
  s=frame('#a9dd31','#1c581e','#164d22')+rect(0,2,275,2,'#d4ff61')+rect(0,23,275,2,'#276923')+rect(7,6,261,15,'#214f21','stroke="#173c20"')+rect(10,9,255,9,'#c4ec4e')+loop(12,263,9,z=>{let f=z+4<=x;return rect(z,10,7,7,f?'#225a26':'#83ad30')+rect(z+1,11,5,1,f?'#8ecc3b':'#c3ed59')+rect(z+1,15,5,1,f?'#133c23':'#61862c')});
  thumb=poly((x-4)+','+(5+k)+' '+(x+4)+','+(5+k)+' '+(x+4)+','+(7+k)+' '+(x+7)+','+(7+k)+' '+(x+7)+','+(19+k)+' '+(x+4)+','+(19+k)+' '+(x+4)+','+(21+k)+' '+(x-4)+','+(21+k)+' '+(x-4)+','+(19+k)+' '+(x-7)+','+(19+k)+' '+(x-7)+','+(7+k)+' '+(x-4)+','+(7+k),'#d6fb6b','#174e24',1.3)+rect(x-4,9+k,8,8,'#276426')+rect(x-2,10+k,4,6,'#b4e444');
 break;
 case 'Usage_Sacrificiel':
  defs=grad('steel',[[0,'#527064'],[.14,'#b7beb4'],[.38,'#6a8075'],[.62,'#414c43'],[1,'#192824']])+grad('sled',[[0,'#b8c9bf'],[.45,'#879b90'],[.55,'#303d35'],[1,'#7c9284']]);
  s=frame(U('steel'),'#192721','#101b17')+rect(7,5,261,17,'#15201b','rx="2" stroke="#9ba79b" stroke-width="1.2"')+rect(10,9,255,9,'#070f0b','stroke="#405c4d"')+loop(13,260,5,z=>rect(z,11,3.5,5,z+1<=x?'#8bc7ab':'#354a3e','stroke="#172820" stroke-width=".4"'))+loop(4,271,267,z=>circ(z,13,2.2,'#16231b','stroke="#c0c9c1"')+line(z-1,13,z+1,13,'#c0c9c1',.6));
  thumb=rect(x-8,6+k,16,14,U('sled'),'rx="1" stroke="#0c1410" stroke-width="1.2"')+rect(x-5,9+k,10,8,'#153b2b','stroke="#bdd0bc" stroke-width=".8"')+loop(-3,3,3,z=>rect(x+z-.75,11+k,1.5,4,'#8de0aa'));
 break;
 case 'VGACHIP':
  s=frame('#0a7103','#b5b82c','#223007')+rect(0,2,275,1,'#b9bd47')+rect(0,23,275,1,'#b9bd47')+loop(7,267,15,z=>{let q=z+5;return '<path d="M'+z+' 2V5H'+q+'V8M'+(z+8)+' 24V21H'+(z+4)+'V19" stroke="#b7ba39" stroke-width="1.1" fill="none"/>'+circ(q,8,1.15,'#d5d4a5')+circ(z+4,19,1,'#e9eaac')})+rect(8,8,259,11,'#064404','stroke="#bcc03e" stroke-width="1"')+line(left,11,right,11,'#818f22',1)+line(left,15,right,15,'#818f22',1)+line(left,13,right,13,'#92982a',1.4)+line(left,13,x,13,'#f4e479',2.5)+loop(16,259,12,z=>circ(z,13,1.5,z<=x?'#f8f4c6':'#a8b04b','stroke="#385608" stroke-width=".5"'));
  thumb=poly((x-6)+','+(7+k)+' '+(x+6)+','+(7+k)+' '+(x+8)+','+(10+k)+' '+(x+8)+','+(16+k)+' '+(x+6)+','+(19+k)+' '+(x-6)+','+(19+k)+' '+(x-8)+','+(16+k)+' '+(x-8)+','+(10+k),'#c5c9bd','#303b25',1.1)+rect(x-4,9+k,8,8,'#e9ece0','stroke="#9ca68a"')+circ(x,13+k,2.4,'#455843')+circ(x,12.2+k,1,'#dce4cb');
 break;
 case 'SoundLair_v1_21':
  defs=grad('bone',[[0,'#3a2119'],[.16,'#ad7c59'],[.46,'#72412d'],[.7,'#9a6749'],[1,'#341c14']])+grad('rib',[[0,'#c69871'],[.4,'#7d452e'],[1,'#2c160f']])+grad('pod',[[0,'#d4a77a'],[.35,'#a06942'],[.65,'#684027'],[1,'#301a11']]);
  s=frame(U('bone'),'#513427','#1e100d')+rect(6,3,263,20,'#4d2c20','rx="10" stroke="#b0805c" stroke-width="1.4"')+rect(10,7,255,12,'#161a10','rx="6" stroke="#100c08" stroke-width="1.5"')+loop(15,260,5,z=>'<path d="M'+z+' 8Q'+(z+3)+' 13 '+z+' 18" fill="none" stroke="#73523b" stroke-width="1.25"/>')+line(left,13,right,13,'#284222',2)+line(left,13,x,13,'#a3c34a',2.5);
  thumb='<ellipse cx="'+x+'" cy="'+(13+k)+'" rx="8" ry="9" fill="'+U('pod')+'" stroke="#27160e" stroke-width="1.2"/><ellipse cx="'+x+'" cy="'+(13+k)+'" rx="4.5" ry="5.7" fill="#1b280e" stroke="#cd9d69" stroke-width=".8"/>'+rect(x-1.5,10+k,3,6,'#a5d950','rx="1"')+line(x-5,10+k,x-5,15+k,'#e7c19b',.7);
 break;
 }
 return svg(part==='track'?s:part==='thumb'?thumb:s+thumb,defs);
}
const W=275,H=116,E=26;
module.exports={ext};

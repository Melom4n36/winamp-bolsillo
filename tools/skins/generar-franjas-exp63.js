// Run from anywhere: node tools/skins/generar-franjas-exp63.js (requires sharp).
// Assets are shipped pre-generated; Android builds do not need Node.
const sharp=require('sharp'), fs=require('fs'), path=require('path');
const {ext}=require('./franjas-exp63-render');
const names=['expensivehifi11','CarnivalNight','Commander_Keen_4','Microchip_2','Necromech','Super_Mario_Land','Super_Mario_Land_First_GB_Model','Usage_Sacrificiel','VGACHIP','SoundLair_v1_21'];
const dir=path.resolve(__dirname,'../../app/src/main/assets/franjas_exp63');
const raster=s=>sharp(Buffer.from(s),{density:288}).png().toBuffer();
async function make(n){
  const [base,full,normal,pressed]=await Promise.all([raster(ext(n,0,false,'track')),raster(ext(n,1,false,'track')),raster(ext(n,.5,false,'thumb')),raster(ext(n,.5,true,'thumb'))]);
  const crop=b=>sharp(b).extract({left:510,top:0,width:80,height:104}).png().toBuffer();
  const output=await sharp({create:{width:1100,height:312,channels:4,background:'#00000000'}}).composite([
    {input:base,left:0,top:0},{input:full,left:0,top:104},
    {input:await crop(normal),left:0,top:208},{input:await crop(pressed),left:80,top:208}
  ]).png().toBuffer();
  fs.writeFileSync(path.join(dir,n.toLowerCase().replace(/[^a-z0-9]/g,'')+'.png'),output);
}
(async()=>{fs.mkdirSync(dir,{recursive:true});for(const n of names)await make(n);console.log('Generated '+names.length+' atlases');})().catch(e=>{console.error(e);process.exitCode=1});

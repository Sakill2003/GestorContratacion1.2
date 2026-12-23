// Herramienta de empaquetado en la estación Angular. Solo operaciones locales.
import {lstatSync, readFileSync, mkdirSync, writeFileSync} from 'node:fs';
import {dirname, join, resolve} from 'node:path';
import {fileURLToPath} from 'node:url';
import {isDeepStrictEqual} from 'node:util';

const script=fileURLToPath(import.meta.url);
const fuentes=resolve(dirname(script),'../sigep');
const fallo=mensaje=>{throw new Error(mensaje)};

function origen(valor){
  const m=/^https:\/\/([a-z0-9.-]{3,253})(?::([1-9]\d{0,4}))?\/?$/.exec(valor);
  if(!m || m[0]!==valor || Number(m[2])>65535) fallo('Use un origen HTTPS exacto, sin ruta, usuario, consulta ni fragmento.');
  const partes=m[1].split('.');
  if(partes.length<2 || !/^[a-z]{2,63}$/.test(partes.at(-1)) ||
     partes.some(p=>!/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/.test(p))) fallo('Revise el dominio DNS en minúsculas.');
  const u=new URL(valor);
  if(u.hostname!==m[1]) fallo('El nombre debe coincidir con el origen del navegador.');
  return u;
}

export function preparar(valor, destino){
  const u=origen(valor);
  const leer=nombre=>{
    const ruta=join(fuentes,nombre);
    if(!lstatSync(ruta).isFile()) fallo('Se requiere el original de '+nombre+'.');
    return readFileSync(ruta,'utf8');
  };
  const m=JSON.parse(leer('manifest.json'));
  const previsto={
    manifest_version:3,name:m.name,description:m.description,version:'0.16.0',
    permissions:['activeTab','scripting','storage'],action:{default_title:m.action?.default_title},
    background:{service_worker:'operador.js'},
    content_scripts:[{matches:['http://127.0.0.1/*'],js:['origen.js','gestor.js'],run_at:'document_idle'}]
  };
  if(!isDeepStrictEqual(m,previsto) || [m.name,m.description,m.action?.default_title].some(s=>typeof s!=='string'||!s))
    fallo('El manifiesto de partida no coincide con los permisos y scripts aprobados para 0.16.0.');
  const ficheros=Object.fromEntries(['gestor.js','operador.js','portal.js'].map(n=>[n,leer(n)]));
  if(leer('origen.js').trim()!=="const ORIGEN_GESTOR='http://127.0.0.1:18763';" ||
     !ficheros['gestor.js'].includes('location.origin===ORIGEN_GESTOR') ||
     !ficheros['gestor.js'].includes('e.origin!==ORIGEN_GESTOR') ||
     !ficheros['operador.js'].includes('remitente.origin!==ORIGEN_GESTOR') ||
     !ficheros['operador.js'].includes('remitente.frameId!==0')) fallo('Revise los controles de origen de la extensión.');
  // El patrón fija también el puerto. La comparación de location.origin usa la forma canónica del navegador.
  m.content_scripts[0].matches=[`https://${u.hostname}:${u.port||'443'}/*`];
  ficheros['origen.js']="const ORIGEN_GESTOR='"+u.origin+"';\n";
  ficheros['manifest.json']=JSON.stringify(m,null,2)+'\n';
  const carpeta=resolve(destino);
  if(carpeta.startsWith(fuentes+'/')||carpeta.startsWith(fuentes+'\\')) fallo('Elija una carpeta nueva fuera de sigep.');
  mkdirSync(carpeta,{mode:0o700});
  for(const [nombre,contenido] of Object.entries(ficheros)){
    writeFileSync(join(carpeta,nombre),contenido,{encoding:'utf8',flag:'wx',mode:0o600});
  }
  return u.origin;
}

if(process.argv[1] && resolve(process.argv[1])===script){
  try{
    if(process.argv.length!==4) fallo('Uso: node dtic/preparar-sigep.mjs https://gestor.entidad.test carpeta-nueva');
    console.log('Extensión preparada para '+preparar(process.argv[2],process.argv[3])+'.');
  }catch(e){
    console.error(e.code==='EEXIST'?'El destino ya existe. Elija una carpeta nueva.':e.message);
    process.exitCode=1;
  }
}

// Generación local de la extensión de IA. No consulta el modelo ni modifica el original.
import {lstatSync, readFileSync, mkdirSync, writeFileSync} from 'node:fs';
import {dirname, join, resolve, sep} from 'node:path';
import {fileURLToPath} from 'node:url';
import {isDeepStrictEqual} from 'node:util';
import {modeloValido} from '../ia-terminal/motor.mjs';

const script=fileURLToPath(import.meta.url);
const fuentes=resolve(dirname(script),'../ia-terminal');
function exigir(ok,msg){if(!ok)throw new Error(msg)}

function origen(valor){
  if(valor==='http://127.0.0.1:18763')return new URL(valor);
  const m=/^https:\/\/([a-z0-9.-]{3,253})(?::([1-9]\d{0,4}))?\/?$/.exec(valor);
  exigir(m && m[0]===valor && !(Number(m[2])>65535),'Use el origen HTTPS íntegro del Gestor, sin ruta, usuario, consulta ni fragmento.');
  const partes=m[1].split('.');
  exigir(partes.length>=2 && /^[a-z]{2,63}$/.test(partes.at(-1)) &&
    partes.every(p=>/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/.test(p)),'Revise el dominio DNS en minúsculas.');
  const u=new URL(valor);
  exigir(u.hostname===m[1],'El dominio debe coincidir con el origen del navegador.');
  return u;
}

export function preparar(valor,modelo,destino){
  const u=origen(valor);
  exigir(modeloValido(modelo),'Indique un modelo local autorizado sin URL ni referencia a la nube.');
  const carpeta=resolve(destino);
  exigir(carpeta!==fuentes && !carpeta.startsWith(fuentes+sep),'Elija una carpeta nueva fuera de ia-terminal.');
  function leer(nombre){
    const ruta=join(fuentes,nombre);
    exigir(lstatSync(ruta).isFile(),'Falta el original de '+nombre+'.');
    return readFileSync(ruta,'utf8');
  }
  const m=JSON.parse(leer('manifest.json'));
  const esperado={
    manifest_version:3,name:m.name,version:'0.16.0',description:m.description,
    action:{default_title:m.action?.default_title,default_popup:'consulta.html'},
    permissions:[],host_permissions:[],
    content_security_policy:{extension_pages:"script-src 'self'; object-src 'none'; connect-src 'none'; base-uri 'none'"}
  };
  exigir(isDeepStrictEqual(m,esperado) &&
    leer('configuracion.js').trim()==='const ORIGEN_IA_CNSC = "";\nconst MODELO_IA_CNSC = "";',
    'Compruebe las fuentes desactivadas y permisos de la extensión de IA 0.16.0.');
  const archivos=Object.fromEntries(['consulta.html','consulta.css','consulta.mjs','motor.mjs','enlace.js'].map(n=>[n,leer(n)]));
  // El patrón del navegador selecciona el host y el script comprueba también el puerto.
  m.content_scripts=[{matches:[u.protocol+'//'+u.hostname+'/*'],js:['configuracion.js','enlace.js'],run_at:'document_idle'}];
  m.host_permissions=['http://127.0.0.1/*'];
  m.content_security_policy.extension_pages="script-src 'self'; object-src 'none'; connect-src http://127.0.0.1:11434; base-uri 'none'";
  archivos['configuracion.js']='const ORIGEN_IA_CNSC = '+JSON.stringify(u.origin)+';\nconst MODELO_IA_CNSC = '+JSON.stringify(modelo)+';\n';
  archivos['manifest.json']=JSON.stringify(m,null,2)+'\n';
  mkdirSync(carpeta,{mode:0o700});
  for(const [nombre,contenido] of Object.entries(archivos)){
    writeFileSync(join(carpeta,nombre),contenido,{encoding:'utf8',flag:'wx',mode:0o600});
  }
  return u.origin;
}

if(process.argv[1] && resolve(process.argv[1])===script){
  try{
    exigir(process.argv.length===5,'Uso: node dtic/preparar-ia.mjs https://gestor.entidad.test modelo-local carpeta-nueva');
    console.log('Extensión de IA preparada para '+preparar(...process.argv.slice(2))+'.');
  }catch(e){
    console.error(e.code==='EEXIST'?'El destino ya existe. Elija una carpeta nueva.':e.message);
    process.exitCode=1;
  }
}

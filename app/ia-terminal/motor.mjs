// Contrato del numeral 4. No existe una operación de consulta de propósito libre.
const RUTA='http://127.0.0.1:11434/v1/chat/completions';
const LIMITE=128*1024;
const campos=['vigencia','necesidadTexto','alcance','justificacion','entregables','perfil',
  'objetoAnterior','obligacionesAnteriores','cambio','objeto','obligaciones'];
const textos=['objeto','obligaciones','analisis','alertas'];
const exigir=(ok,codigo='FORMATO')=>{if(!ok)throw new Error(codigo)};
const textoPlano=(t)=>typeof t==='string' && !/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]|\p{Cf}/u.test(t);
const bytes=(t)=>new TextEncoder().encode(t).byteLength;

export function modeloValido(modelo){
  return typeof modelo==='string' && /^[A-Za-z0-9][A-Za-z0-9_.:/+-]{0,106}$/.test(modelo) &&
    !/cloud|https?:|\.{2}|\/\/|\d{7}/i.test(modelo);
}

function leerJSON(t){
  try{return JSON.parse(t)}catch{throw new Error('FORMATO')}
}
function estructura(obj,claves){
  return obj && typeof obj==='object' && !Array.isArray(obj) && Object.keys(obj).length===claves.length &&
    claves.every(k=>Object.hasOwn(obj,k));
}

export function preparar(texto){
  exigir(textoPlano(texto) && texto.length<=131072 && texto.startsWith('Prepara un borrador de la sección 4 del F-GC-003 V14 de la CNSC en español de Colombia.\n'));
  const fin=texto.indexOf('\nPara el intercambio manual agrega dos campos de texto al mismo objeto JSON.\n');
  exigir(fin>0);
  const datos=/\nValor exacto del sello\n"([a-f0-9]{64})"\n\nFicha de trabajo para analizar\n(\{[^\n]*\})\n?$/.exec(texto);
  exigir(datos && datos.index>fin);
  const ficha=leerJSON(datos[2]);
  exigir(estructura(ficha,campos) && campos.every(k=>textoPlano(ficha[k])));
  exigir(campos.reduce((n,k)=>n+ficha[k].length,0)<=32000 && ficha.necesidadTexto.trim() &&
    (ficha.alcance.trim() || ficha.entregables.trim()));
  exigir(/^\d{4}$/.test(ficha.vigencia) && Number(ficha.vigencia)>=2026 && Number(ficha.vigencia)<=2100);
  // Se transmiten solo las instrucciones del servidor y los campos permitidos. El sello queda en el panel.
  return {sello:datos[1],messages:[
    {role:'system',content:texto.slice(0,fin)},
    {role:'user',content:JSON.stringify(ficha,null,2)}
  ]};
}

async function leerAcotado(res){
  exigir(res.status===200 && res.body && !res.redirected,'SERVICIO');
  exigir(/^application\/json(?:;|$)/i.test(res.headers.get('Content-Type')||''),'FORMATO');
  exigir(Number(res.headers.get('Content-Length')||0)<=LIMITE,'LIMITE');
  const reader=res.body.getReader();
  const decoder=new TextDecoder('utf-8',{fatal:true});
  let total=0, texto='';
  try {
    while(true){
      const {done,value}=await reader.read();
      if(done)break;
      total+=value.byteLength;
      exigir(total<=LIMITE,'LIMITE');
      texto+=decoder.decode(value,{stream:true});
    }
    return leerJSON(texto+decoder.decode());
  }catch(e){
    try{await reader.cancel()}catch{}
    throw e;
  }finally{reader.releaseLock()}
}

function vincular(propuesta,sello,modelo){
  exigir(typeof propuesta==='string');
  const p=leerJSON(propuesta);
  exigir(estructura(p,[...textos,'diferenciaSustancial']) &&
    typeof p.diferenciaSustancial==='boolean' && textos.every(k=>textoPlano(p[k]) && p[k].length<=12000));
  // Todas las propiedades son primitivas. La cuenta conserva la detección de claves duplicadas.
  exigir(propuesta.match(/"(?:[^"\\]|\\.)*"|:/g)?.filter(t=>t===':').length===5);
  const respuesta=JSON.stringify({sello,modelo:'Equipo / '+modelo,...p});
  exigir(bytes(respuesta)<=LIMITE,'LIMITE');
  return respuesta;
}

export async function consultar(texto,modelo,autorizada,signal){
  exigir(autorizada===true && modeloValido(modelo),'PERMISO');
  const {sello,messages}=preparar(texto);
  const res=await fetch(RUTA,{
    method:'POST',cache:'no-store',credentials:'omit',redirect:'error',referrerPolicy:'no-referrer',
    headers:{'Content-Type':'application/json','Accept':'application/json'},
    body:JSON.stringify({model:modelo,messages,stream:false,response_format:{type:'json_object'}}),
    signal
  });
  const data=await leerAcotado(res);
  const opcion=data?.choices?.[0];
  exigir(data?.model===modelo && data?.choices?.length===1 && opcion?.finish_reason==='stop' &&
    opcion?.message?.role==='assistant' && !opcion.message.tool_calls && !opcion.message.function_call);
  return vincular(opcion.message.content,sello,modelo);
}

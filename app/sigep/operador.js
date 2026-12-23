importScripts('origen.js','portal.js');
function autorizado(url){
  try{
    const u=new URL(url);
    return u.protocol==='https:'&&!u.port&&/(^|\.)(funcionpublica|sigep)\.gov\.co$/.test(u.hostname)
  }catch{return false}
}
async function estado(tabId,text,title){
  await chrome.action.setBadgeText({tabId,text});
  await chrome.action.setBadgeBackgroundColor({tabId,color:text==='OK'?'#00695d':'#894808'});
  await chrome.action.setTitle({tabId,title});
}
async function inspeccionar(tabId,op,doc,origen,apartado=''){
  const [r]=await chrome.scripting.executeScript({target:{tabId},func:portalSigep,args:[op,doc,origen,apartado]});
  if(!r?.result||r.result.error)throw Error('VERIFICAR_PANTALLA');
  return r.result;
}
chrome.action.onClicked.addListener(async tab=>{
  await chrome.storage.session.remove('operador');
  try{
    if(!autorizado(tab.url))throw Error();
    const origen=new URL(tab.url).origin;
    await inspeccionar(tab.id,'habilitar','',origen);
    await chrome.storage.session.set({operador:{tab:tab.id,origen,hasta:Date.now()+15*60000}});
    await estado(tab.id,'OK','Pestaña habilitada por 15 minutos. Vuelva al Gestor para consultar.');
  }catch{
    await estado(tab.id,'!','Abra Gestionar hoja de vida en SIGEP II con el rol institucional y vuelva a pulsar aquí.');
  }
});
const esperar=ms=>new Promise(r=>setTimeout(r,ms));
let ocupado=false;
async function consultar(documento){
  const op=(await chrome.storage.session.get("operador")).operador;
  if(!op||!Number.isFinite(op.hasta))throw Error();
  async function comprobar(){
    const activa=(await chrome.storage.session.get('operador')).operador;
    if(!activa||activa.tab!==op.tab||activa.origen!==op.origen||activa.hasta!==op.hasta)throw Error();
    if(Date.now()>=op.hasta){
      await estado(op.tab,'!','Habilitación vencida. Vuelva a Gestionar hoja de vida y pulse el icono.');
      throw Error();
    }
    const tab=await chrome.tabs.get(op.tab);
    if(!autorizado(tab.url)||new URL(tab.url).origin!==op.origen)throw Error();
  }
  const paso=async (etapa,apartado)=>{
    await comprobar();
    return await inspeccionar(op.tab,etapa,documento,op.origen,apartado);
  };
  // Los únicos controles accionables son Buscar, Ver detalle y los apartados de consulta.
  await paso('buscar');
  async function esperarPagina(operacion,apartado){
    for(let n=0;n<22;n++){
      await esperar(450);
      const r=await paso(operacion,apartado);
      if(!r.esperar)return r;
    }
    throw Error();
  }
  const persona=await esperarPagina('resultado');
  const datos=await esperarPagina('detalle');
  const lectura={documento,nombre:persona.nombre,origen:op.origen,formacion:datos.formacion,experiencia:datos.experiencia};
  for(const tipo of ['formacion','experiencia']){
    if(lectura[tipo].length)continue;
    const cambio=await paso('ver-'+tipo);
    if(!cambio.abierto)continue;
    // Una pestaña puede mostrar la tabla anterior mientras termina la carga.
    const otras=await esperarPagina('detalle',tipo);
    lectura[tipo]=otras[tipo];
  }
  if(!lectura.formacion.length&&!lectura.experiencia.length)throw Error();
  await comprobar();
  return lectura;
}
// Una comprobación sin datos del candidato nunca hace búsquedas ni prolonga el permiso.
async function listaParaConsulta(){
  const copia=(await chrome.storage.session.get('operador')).operador;
  if(!copia||!Number.isFinite(copia.hasta)||Date.now()>=copia.hasta)return false;
  const tab=await chrome.tabs.get(copia.tab);
  if(!autorizado(tab.url)||new URL(tab.url).origin!==copia.origen)return false;
  const r=await inspeccionar(copia.tab,'habilitar','',copia.origen);
  const actual=(await chrome.storage.session.get('operador')).operador;
  return !!(r.habilitado&&actual?.tab===copia.tab&&actual.origen===copia.origen&&actual.hasta===copia.hasta&&Date.now()<actual.hasta);
}
chrome.runtime.onMessage.addListener((mensaje,remitente,responder)=>{
  if(mensaje?.estado===true){
    if(remitente.id!==chrome.runtime.id||remitente.origin!==ORIGEN_GESTOR||remitente.frameId!==0||
      typeof mensaje.id!=='string'||!/^[a-f0-9-]{36}$/.test(mensaje.id)||ocupado){
      responder({lista:false});return;
    }
    listaParaConsulta().then(lista=>responder({lista})).catch(()=>responder({lista:false}));
    return true;
  }
  if(remitente.id!==chrome.runtime.id||remitente.origin!==ORIGEN_GESTOR||remitente.frameId!==0||
    !/^[0-9]{1,20}$/.test(mensaje?.documento)||!/^[a-f0-9-]{36}$/.test(mensaje?.id)||ocupado){
    responder({error:'NO_DISPONIBLE'});return;
  }
  ocupado=true;
  consultar(mensaje.documento).then(lectura=>responder({lectura})).catch(()=>responder({error:'VERIFICAR_PANTALLA'}))
    .finally(()=>{ocupado=false});
  return true;
});

import {modeloValido,preparar,consultar} from './motor.mjs';

const el=id=>document.getElementById(id);
const informar=(mensaje,error=false)=>{
  el('estado').textContent=mensaje;
  el('estado').classList.toggle('error',error);
};
const mensajes={
  SERVICIO:'No se pudo consultar el modelo local. Revise el servicio de este equipo con la DTIC.',
  FORMATO:'La consulta o la respuesta no cumple el formato del numeral 4. Revise la ficha y el modelo autorizado.',
  LIMITE:'La respuesta excede el límite de 128 KiB. Revise el modelo con la DTIC.',
  CAMBIO:'El estudio o la respuesta cambió. La propuesta se descartó. Prepare la consulta de nuevo.',
  PENDIENTE:'Abra un borrador guardado del estudio en el Gestor, pulse Preparar consulta y deje vacía la respuesta.',
  PERMISO:'La DTIC debe preparar esta extensión con el origen y el modelo autorizados.'
};
let peticion;
function terminar(mensaje,error=false){
  el('revision').hidden=true;
  el('permiso').checked=false;
  el('texto').value='';
  informar(mensaje,error);
}
async function abrir(){
  if(!ORIGEN_IA_CNSC || !modeloValido(MODELO_IA_CNSC))return terminar(mensajes.PERMISO,true);
  el('modelo').textContent=MODELO_IA_CNSC+' · 127.0.0.1:11434';
  const [pestana]=await chrome.tabs.query({active:true,currentWindow:true});
  if(!Number.isInteger(pestana?.id))return terminar(mensajes.PENDIENTE,true);
  const enviar=mensaje=>chrome.tabs.sendMessage(pestana.id,mensaje,{frameId:0});
  const {consulta}=await enviar({tipo:'FICHA_4'});
  if(!consulta)return terminar(mensajes.PENDIENTE,true);
  const {messages}=preparar(consulta);
  el('texto').value=messages.map(m=>m.content).join('\n\n');
  el('revision').hidden=false;
  informar('Revise la ficha y las instrucciones. Mantenga este panel abierto hasta recibir la respuesta.');
  el('permiso').checked=false;
  el('permiso').addEventListener('change',()=>{
    el('enviar').disabled=!el('permiso').checked || !!peticion;
  });
  el('enviar').addEventListener('click',async e=>{
    if(!e.isTrusted || peticion || !el('permiso').checked)return;
    peticion=new AbortController();
    const {signal}=peticion;
    el('enviar').disabled=el('permiso').disabled=true;
    el('cancelar').hidden=false;
    informar('Preparando la propuesta en este equipo…');
    const reloj=setTimeout(()=>peticion.abort(),45000);
    try{
      const vigente=await enviar({tipo:'FICHA_4'});
      if(vigente?.consulta!==consulta)return terminar(mensajes.CAMBIO,true);
      signal.throwIfAborted();
      const respuesta=await consultar(consulta,MODELO_IA_CNSC,el('permiso').checked,signal);
      signal.throwIfAborted();
      clearTimeout(reloj);
      el('cancelar').hidden=true;
      const acuse=await enviar({tipo:'PROPUESTA_4',consulta,respuesta});
      if(!acuse?.recibida)return terminar(mensajes.CAMBIO,true);
      terminar('Propuesta disponible en el Gestor. Revísela y confirme su procedencia antes de incorporarla.');
    }catch(err){
      if(signal.aborted)return terminar('Consulta cancelada o tiempo agotado. El borrador se conserva.',true);
      terminar(Object.hasOwn(mensajes,err?.message)?mensajes[err.message]:mensajes.SERVICIO,true);
    }finally{
      clearTimeout(reloj);
    }
  });
}
el('cancelar').addEventListener('click',()=>peticion?.abort());
el('cerrar').addEventListener('click',()=>window.close());
window.addEventListener('pagehide',()=>peticion?.abort());
abrir().catch(err=>terminar(err?.message==='FORMATO'?mensajes.FORMATO:mensajes.PENDIENTE,true));

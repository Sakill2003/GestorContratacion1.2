// Solo el gestor configurado y la ventana principal. Ningún dato se escribe en disco.
if(window===top && location.origin===ORIGEN_GESTOR){
  window.addEventListener("message",async e=>{
    if(e.source!==window||e.origin!==ORIGEN_GESTOR)return;
    if(e.data?.tipo==='CNSC_COMPROBAR_SIGEP'){
      const id=e.data.id;
      if(typeof id!=='string'||!/^[a-f0-9-]{36}$/.test(id))return;
      let lista=false;
      try{lista=(await chrome.runtime.sendMessage({estado:true,id}))?.lista===true}catch{}
      window.postMessage({tipo:'CNSC_ESTADO_SIGEP',id,lista},ORIGEN_GESTOR);
      return;
    }
    if(e.data?.tipo!=='CNSC_CONSULTAR_SIGEP')return;
    const {id,documento}=e.data;
    let respuesta;
    try{ respuesta=await chrome.runtime.sendMessage({id,documento}) }catch{}
    window.postMessage({tipo:'CNSC_RESULTADO_SIGEP',id,...(respuesta||{error:'SIN_CONEXION'})},ORIGEN_GESTOR);
  });
}

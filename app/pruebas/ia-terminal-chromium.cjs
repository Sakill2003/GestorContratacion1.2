'use strict';
// Comprobación optativa con perfil aislado. Todo el tráfico HTTP se sustituye por respuestas en memoria.
const {test}=require('node:test');
const assert=require('node:assert/strict');
const {mkdtempSync,readFileSync,rmSync}=require('node:fs');
const {tmpdir}=require('node:os');
const {join,resolve}=require('node:path');
const {setTimeout:pausa}=require('node:timers/promises');
const {chromium}=require('playwright-core');
const {preparar}=require('../dtic/preparar-ia.mjs');

const app='https://gestor.entidad.test:9443';
const modelo='ficticio:1b';
const local='http://127.0.0.1:11434/v1/chat/completions';
const sello='e'.repeat(64);
const ficha={vigencia:'2027',necesidadTexto:'Elaborar inventario de ensayo.',alcance:'Presentar cuadro de indicadores.',
  justificacion:'',entregables:'Cuadro',perfil:'3D',objetoAnterior:'',obligacionesAnteriores:'',cambio:'',objeto:'',obligaciones:''};
const java=readFileSync(resolve(__dirname,'../backend/src/main/java/co/gov/cnsc/gestor/IaEstudio.java'),'utf8');
const reglas=/String REGLAS = """\n(.*?)        """;/s.exec(java)[1].replace(/^ {8}/gm,'');
const intercambio=/return REGLAS \+ """\n(.*?)                    """\.formatted/s.exec(java)[1].replace(/^ {20}/gm,'');
const consulta=reglas+intercambio.replace('%s',JSON.stringify(sello)).replace('%s',JSON.stringify(ficha));
const propuesta={objeto:'Elaborar inventario de ensayo.',obligaciones:'Entregar el cuadro de indicadores.',
  analisis:'No hay antecedente.',alertas:'',diferenciaSustancial:false};

test('MV3 de IA por equipo con página ficticia, autorización real y modelo simulado',{timeout:40000},async t=>{
  const tmp=mkdtempSync(join(tmpdir(),'ia-ficticia-'));
  let contexto;
  t.after(async()=>{
    try{await contexto?.close()}finally{rmSync(tmp,{recursive:true,force:true})}
  });
  const fuente=join(tmp,'extension');
  preparar(app,modelo,fuente);
  contexto=await chromium.launchPersistentContext(join(tmp,'perfil'),{
    headless:true,timeout:12000,executablePath:process.env.IA_CHROMIUM,channel:process.env.IA_CHROMIUM?undefined:'chromium',
    ignoreDefaultArgs:['--disable-extensions'],
    args:['--enable-unsafe-extension-debugging','--host-resolver-rules=MAP * ~NOTFOUND','--no-proxy-server',
      '--disable-background-networking','--disable-component-update','--disable-gpu','--renderer-process-limit=2']
  });
  t.diagnostic('Chromium '+contexto.browser().version());
  const cdp=await contexto.browser().newBrowserCDPSession();
  const {id}=await cdp.send('Extensions.loadUnpacked',{path:fuente});
  const peticiones=[];
  const ensayo='<!doctype html><html><meta charset="utf-8"><title>Página ficticia</title><body>'+
    '<section data-cnsc-ia="numeral-4"><textarea data-consulta readonly>'+consulta+'</textarea>'+
    '<textarea data-respuesta oninput="document.title=\'Propuesta\'"></textarea><input type="checkbox"></section>';
  await contexto.route('**/*',ruta=>{
    const req=ruta.request();
    if(req.url()===local){
      peticiones.push(req.postDataJSON());
      return ruta.fulfill({contentType:'application/json',json:{model:modelo,choices:[
        {finish_reason:'stop',message:{role:'assistant',content:JSON.stringify(propuesta)}}]}});
    }
    if(req.url().startsWith('chrome-extension://'+id+'/'))return ruta.continue();
    if([app+'/','https://gestor.entidad.test/'].includes(req.url()))
      return ruta.fulfill({contentType:'text/html; charset=utf-8',body:ensayo});
    return ruta.abort();
  });
  const pagina=await contexto.newPage();
  await pagina.goto('https://gestor.entidad.test/');
  await pausa(180);
  assert.equal(await pagina.locator('html[data-cnsc-ia-equipo]').count(),0);
  await pagina.goto(app);
  await pagina.waitForSelector('html[data-cnsc-ia-equipo]',{timeout:3000});
  assert.equal(peticiones.length,0);
  const {targetInfos}=await cdp.send('Target.getTargets',{filter:[{type:'tab'}]});
  const [tab]=targetInfos.filter(t=>t.url===pagina.url());
  assert.ok(tab);
  await cdp.send('Extensions.triggerAction',{id,targetId:tab.targetId});
  // Los paneles de acción MV3 son destinos independientes, no pestañas de Playwright.
  let panel;
  for(let i=0;i<32&&!panel;i++){
    await pausa(100);
    panel=(await cdp.send('Target.getTargets')).targetInfos.find(t=>t.url==='chrome-extension://'+id+'/consulta.html');
  }
  assert.ok(panel,'El navegador debe presentar la extensión.');
  const {sessionId}=await cdp.send('Target.attachToTarget',{targetId:panel.targetId,flatten:false});
  let sec=0;
  const callbacks=new Map();
  function comando(method,params={}){
    return new Promise((resolve,reject)=>{
      const id=++sec;
      const tiempo=setTimeout(()=>{callbacks.delete(id);reject(Error(method))},2800);
      callbacks.set(id,res=>{clearTimeout(tiempo);if(res.error)reject(Error(res.error.message));else resolve(res.result)});
      cdp.send('Target.sendMessageToTarget',{sessionId,message:JSON.stringify({id,method,params})}).catch(reject);
    });
  }
  cdp.on('Target.receivedMessageFromTarget',e=>{
    if(e.sessionId!==sessionId)return;
    const m=JSON.parse(e.message);
    if(m.id){callbacks.get(m.id)?.(m);callbacks.delete(m.id)}
    else if(m.method==='Fetch.requestPaused'){
      const {requestId,request}=m.params;
      if(request.url!==local||request.method!=='POST')return void comando('Fetch.failRequest',{requestId,errorReason:'BlockedByClient'});
      peticiones.push(JSON.parse(request.postData));
      const body=Buffer.from(JSON.stringify({model:modelo,choices:[{finish_reason:'stop',message:{role:'assistant',content:JSON.stringify(propuesta)}}]})).toString('base64');
      void comando('Fetch.fulfillRequest',{requestId,responseCode:200,responseHeaders:[{name:'Content-Type',value:'application/json'}],body});
    }
  });
  const evaluar=async expression=>{
    const res=await comando('Runtime.evaluate',{expression,returnByValue:true});
    assert.equal(res.exceptionDetails,undefined);
    return res.result.value;
  };
  async function pulsar(id){
    const {x,y}=await evaluar('(()=>{const el=document.getElementById("'+id+'");el.scrollIntoView({block:"center"});const b=el.getBoundingClientRect();return{x:b.left+b.width/2,y:b.top+b.height/2}})()');
    for(const type of ['mousePressed','mouseReleased'])await comando('Input.dispatchMouseEvent',{type,x,y,button:'left',clickCount:1});
  }
  await comando('Fetch.enable',{patterns:[{urlPattern:'http*'}]});
  await pausa(200);
  assert(await evaluar('!document.querySelector("#revision").hidden'),await evaluar('document.querySelector("#estado").textContent'));
  assert(!(await evaluar('document.querySelector("#texto").value')).includes(sello));
  assert(await evaluar('document.querySelector("#enviar").disabled'));
  await pulsar('permiso');
  assert.equal(peticiones.length,0);
  assert(await evaluar('!document.querySelector("#enviar").disabled'));
  await pulsar('enviar');
  await pausa(300);
  t.diagnostic(await evaluar('document.querySelector("#estado").textContent'));
  await pagina.waitForFunction(()=>document.title==='Propuesta',null,{timeout:4500});
  assert.equal(peticiones.length,1);
  assert.deepEqual(JSON.parse(peticiones[0].messages[1].content),ficha);
  assert(!JSON.stringify(peticiones[0]).includes(sello));
  assert.deepEqual(JSON.parse(await pagina.locator('[data-respuesta]').inputValue()),
    {sello,modelo:'Equipo / '+modelo,...propuesta});
  assert.equal(await pagina.locator('input[type=checkbox]').isChecked(),false);
});

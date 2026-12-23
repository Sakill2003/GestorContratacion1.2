'use strict';
// Prueba explícita del navegador. Véase docs/CONECTOR.md.
const test=require('node:test');
const assert=require('node:assert/strict');
const {cpSync,mkdtempSync,readFileSync,rmSync}=require('node:fs');
const {tmpdir}=require('node:os');
const {join,resolve}=require('node:path');
const {setTimeout:pausa}=require('node:timers/promises');
const {runInNewContext}=require('node:vm');
const {chromium}=require('playwright-core');
const {preparar}=require('../dtic/preparar-sigep.mjs');

const carpeta=resolve(__dirname,'../sigep');
const local=runInNewContext(readFileSync(join(carpeta,'origen.js'),'utf8')+'\nORIGEN_GESTOR;');
const portal='https://simulacion-aislada.sigep.gov.co';
const base='<!doctype html><html lang="es"><meta charset="utf-8"><link rel="icon" href="data:,"><title>Ensayo local</title><body>';
const inicio=base+`
<h1>Gestionar hoja de vida</h1>
<form onsubmit="return false">
 <label>Tipo de documento<select id="tipo"><option value="P">Pasaporte</option><option value="CC">Cédula de ciudadanía</option></select></label>
 <label>Número de identificación<input type="text" id="numero"></label>
 <button type="button" id="buscar">Buscar</button>
</form>
<div id="resultado"></div>
<script>
 const acciones=[];
 document.querySelector('#buscar').onclick=()=>{
   if(document.querySelector('#numero').value!=='00001234'||document.querySelector('#tipo').value!=='CC')return;
   acciones.push('buscar');
   document.querySelector('#resultado').innerHTML='<table><thead><tr><th>Número de documento</th><th>Tipo de documento</th><th>Nombres</th><th>Apellidos</th><th>Acción</th></tr></thead>'+
     '<tbody><tr><td>0000.1234</td><td>CC</td><td>Persona</td><td>Ficticia</td><td><button id="ver">Ver detalle</button></td></tr></tbody></table>';
   document.querySelector('#ver').onclick=()=>{
     acciones.push('detalle');
     document.body.innerHTML='<h1>Hoja de vida</h1><p>C.C. 0000.1234</p><button id="estudios">Educación formal</button>'+
       '<button id="experiencia">Experiencia laboral</button><button id="editar">Editar</button><div id="datos"></div>';
     document.querySelector('#editar').onclick=()=>acciones.push('edición indebida');
     document.querySelector('#estudios').onclick=()=>{
       acciones.push('formación');
       document.querySelector('#datos').innerHTML='<table><thead><tr><th>Título</th><th>SNIES</th><th>Graduado</th></tr></thead>'+
         '<tbody><tr><td>Profesional</td><td>001234</td><td>Sí</td></tr></tbody></table>';
     };
     document.querySelector('#experiencia').onclick=()=>{
       acciones.push('experiencia');
       setTimeout(()=>{document.querySelector('#datos').innerHTML='<table><thead><tr><th>Cargo</th><th>Fecha de inicio</th><th>Actual</th><th>Funciones</th></tr></thead>'+
         '<tbody><tr><td>Analista</td><td>01/02/2025</td><td>Sí</td><td>Revisar contratos</td></tr></tbody></table>'},950);
     };
   };
 };
</script>`;

// Otras vistas de ensayo con columnas de uso interno, pestañas y encabezados abreviados.
function vista(origen){
  if(origen===local)return inicio;
  if(origen.endsWith(':9443'))return inicio
    .replaceAll('Tipo de documento','Tipo de identificación')
    .replaceAll('Número de documento','N.º de identificación')
    .replaceAll('Número de identificación','N.º de identificación')
    .replace('Cédula de ciudadanía','C.C.')
    .replace('C.C. 0000.1234','Número de identificación: 0000.1234');
  return inicio
    .replaceAll('<thead><tr>','<thead><tr><th hidden>Interno</th>')
    .replaceAll('<tbody><tr>','<tbody><tr><td hidden>Dato omitido</td>')
    .replace('<button id="estudios">Educación formal</button>','<div role="tab"><button id="estudios">Educación formal</button></div>');
}

async function consultar(pagina,espera=7500){
  return pagina.evaluate(ms=>new Promise(resolve=>{
    const id=crypto.randomUUID();
    const fin=resultado=>{window.removeEventListener('message',recibir);clearTimeout(reloj);resolve(resultado)};
    const recibir=e=>{
      if(e.source===window&&e.origin===location.origin&&e.data?.tipo==='CNSC_RESULTADO_SIGEP'&&e.data.id===id)
        fin(e.data.lectura||e.data.error);
    };
    const reloj=setTimeout(()=>fin('SIN_RESPUESTA'),ms);
    window.addEventListener('message',recibir);
    window.postMessage({tipo:'CNSC_CONSULTAR_SIGEP',documento:'00001234',id},location.origin);
  }),espera);
}

async function disponible(pagina){
  return pagina.evaluate(()=>new Promise(resolve=>{
    const id=crypto.randomUUID();
    const fin=valor=>{window.removeEventListener('message',recibir);clearTimeout(reloj);resolve(valor)};
    const recibir=e=>{
      if(e.source===window&&e.origin===location.origin&&e.data?.tipo==='CNSC_ESTADO_SIGEP'&&e.data.id===id)
        fin(e.data.lista);
    };
    const reloj=setTimeout(()=>fin('SIN_RESPUESTA'),3000);
    window.addEventListener('message',recibir);
    window.postMessage({tipo:'CNSC_COMPROBAR_SIGEP',id},location.origin);
  }));
}

async function activar(cdp,pagina,id){
  const {targetInfos}=await cdp.send('Target.getTargets',{filter:[{type:'tab'}]});
  const tabs=targetInfos.filter(t=>t.url===pagina.url());
  assert.equal(tabs.length,1,'Debe haber una pestaña de ensayo');
  await cdp.send('Extensions.triggerAction',{id,targetId:tabs[0].targetId});
  for(let i=0;i<40;i++){
    const operador=pagina.context().serviceWorkers().find(w=>w.url()==='chrome-extension://'+id+'/operador.js');
    if(operador&&await operador.evaluate(async()=>!!(await chrome.storage.session.get('operador')).operador))return;
    await pausa(100);
  }
  assert.fail('La extensión no habilitó la pestaña ficticia.');
}

for(const origen of [local,'https://gestion.entidad.test','https://gestion.entidad.test:9443']){
  test('Manifest V3 en Chromium con '+origen,{timeout:45000},async t=>{
    const temporal=mkdtempSync(join(tmpdir(),'sigep-chromium-'));
    let contexto;
    t.after(async()=>{
      try{await contexto?.close()}finally{rmSync(temporal,{recursive:true,force:true})}
    });
    const ruta=join(temporal,'extension');
    if(origen===local)cpSync(carpeta,ruta,{recursive:true});
    else assert.equal(preparar(origen,ruta),origen);
    contexto=await chromium.launchPersistentContext(join(temporal,'perfil'),{
      headless:true,timeout:12000,executablePath:process.env.SIGEP_CHROMIUM,channel:process.env.SIGEP_CHROMIUM?undefined:'chromium',
      ignoreDefaultArgs:['--disable-extensions'],
      args:['--enable-unsafe-extension-debugging','--host-resolver-rules=MAP * ~NOTFOUND',
        '--no-proxy-server','--disable-background-networking','--disable-component-update']
    });
    t.diagnostic('Versión de Chromium '+contexto.browser().version());
    const cdp=await contexto.browser().newBrowserCDPSession();
    const {id}=await cdp.send('Extensions.loadUnpacked',{path:ruta});
    assert.ok(id);
    const ajeno=new URL(origen);ajeno.port='19577';
    const peticiones=[];
    await contexto.route('**/*',ruta=>{
      const url=new URL(ruta.request().url());
      if(![origen,ajeno.origin,portal].includes(url.origin)||ruta.request().resourceType()!=='document')return ruta.abort();
      peticiones.push(url.origin);
      return ruta.fulfill({contentType:'text/html; charset=utf-8',body:url.origin===portal?vista(origen):base+'<h1>Gestor de prueba</h1>'});
    });
    const app=await contexto.newPage();
    await app.goto(origen);
    await pausa(150);
    assert.equal(await consultar(app),'VERIFICAR_PANTALLA','El origen esperado debe recibir la respuesta previa a la habilitación');
    assert.equal(await disponible(app),false);
    const otra=await contexto.newPage();
    await otra.goto(ajeno.href);
    assert.equal(await consultar(otra,500),'SIN_RESPUESTA','Un puerto diferente no puede consultar');
    const pagina=await contexto.newPage();
    await pagina.goto(portal+'/ensayo');
    await activar(cdp,pagina,id);
    await app.bringToFront();
    assert.equal(await disponible(app),true);
    assert.deepEqual(await pagina.evaluate(()=>acciones),[],'La comprobación de estado no debe hacer búsquedas');
    assert.deepEqual(await consultar(app),{
      documento:'00001234',nombre:'Persona Ficticia',origen:portal,
      formacion:['Profesional | SNIES: 001234 | Graduado: Sí'],
      experiencia:['Analista | 01/02/2025 | Actual: Sí | Funciones: Revisar contratos']
    });
    assert.deepEqual(await pagina.evaluate(()=>acciones),['buscar','detalle','formación','experiencia']);
    assert.deepEqual(peticiones,[origen,ajeno.origin,portal]);
    await pagina.close();
    assert.equal(await disponible(app),false);
    assert.equal(await consultar(app),'VERIFICAR_PANTALLA');
  });
}

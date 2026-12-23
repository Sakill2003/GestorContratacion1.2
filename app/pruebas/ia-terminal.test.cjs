'use strict';
// node --test pruebas/ia-terminal.test.cjs
const {test,before}=require('node:test');
const assert=require('node:assert/strict');
const {readFileSync,mkdtempSync,rmSync,existsSync}=require('node:fs');
const {join,resolve}=require('node:path');
const {tmpdir}=require('node:os');
const vm=require('node:vm');

const raiz=resolve(__dirname,'..');
const leer=(...partes)=>readFileSync(join(raiz,...partes),'utf8');
const modelo='ficticio:1b';
const origen='https://gestor.entidad.test:8443';
const sello='f'.repeat(64);
const ficha={
  vigencia:'2027',necesidadTexto:'Preparar un diagnóstico técnico para el ensayo.',
  alcance:'Establecer los puntos de control y presentar la matriz.',justificacion:'',
  entregables:'Inventario',perfil:'3D',objetoAnterior:'',obligacionesAnteriores:'',
  cambio:'',objeto:'',obligaciones:''
};
const salida={objeto:'Elaborar el diagnóstico del ejercicio.',obligaciones:'Verificar los soportes.\nPresentar la matriz.',
  analisis:'Objetivo: normalizar la revisión. No hay antecedente.',alertas:'',diferenciaSustancial:false};

// Cotejar la interfaz con los textos que emite realmente Spring Boot.
const java=leer('backend/src/main/java/co/gov/cnsc/gestor/IaEstudio.java');
const reglas=/String REGLAS = """\n(.*?)        """;/s.exec(java)[1].replace(/^ {8}/gm,'');
const intercambio=/return REGLAS \+ """\n(.*?)                    """\.formatted/s.exec(java)[1].replace(/^ {20}/gm,'');
const consulta=(datos=ficha)=>reglas+intercambio.replace('%s',JSON.stringify(sello)).replace('%s',JSON.stringify(datos));
const retorno=(propuesta=JSON.stringify(salida),params={})=>new Response(JSON.stringify({
  model:modelo,choices:[{finish_reason:'stop',message:{role:'assistant',content:propuesta}}],...params}),
  {headers:{'Content-Type':'application/json; charset=utf-8'}});
let motor,empaquetar;
before(async()=>{
  motor=await import('../ia-terminal/motor.mjs');
  empaquetar=(await import('../dtic/preparar-ia.mjs')).preparar;
});
function prepararCarpeta(t){
  const ruta=mkdtempSync(join(tmpdir(),'ensayo-ia-terminal-'));
  t.after(()=>rmSync(ruta,{recursive:true,force:true}));
  return ruta;
}
test('conector original apagado y sin permisos',()=>{
  const manifest=JSON.parse(leer('ia-terminal/manifest.json'));
  assert.deepEqual(manifest.permissions,[]);
  assert.deepEqual(manifest.host_permissions,[]);
  assert.equal(manifest.content_scripts,undefined);
  assert.match(manifest.content_security_policy.extension_pages,/connect-src 'none'/);
  assert.equal(leer('ia-terminal/configuracion.js').match(/= "";/g).length,2);
});
test('preparación para un origen y un modelo designados. Conserva la instalación previa',t=>{
  const destino=join(prepararCarpeta(t),'extension');
  assert.equal(empaquetar(origen+'/',modelo,destino),origen);
  const manifest=JSON.parse(readFileSync(join(destino,'manifest.json'),'utf8'));
  assert.deepEqual(manifest.content_scripts[0].matches,['https://gestor.entidad.test/*']);
  assert.deepEqual(manifest.host_permissions,['http://127.0.0.1/*']);
  assert.deepEqual(manifest.permissions,[]);
  assert.match(manifest.content_security_policy.extension_pages,/connect-src http:\/\/127\.0\.0\.1:11434;/);
  const config=readFileSync(join(destino,'configuracion.js'),'utf8');
  assert(config.includes(JSON.stringify(origen)) && config.includes(JSON.stringify(modelo)));
  assert.throws(()=>empaquetar(origen,modelo,destino),e=>e.code==='EEXIST');
});
test('no acepta orígenes imprecisos, modelos en nube, URL ni scripts',t=>{
  const destino=join(prepararCarpeta(t),'extension');
  for(const u of ['http://gestor.entidad.test','https://*.entidad.test','https://usuario@gestor.test','https://gestor.test/ruta',
    'https://gestor.test?q=token','https://gestor.test:99999','https://127.0.0.1','http://127.0.0.1:8888','https://gestor.test\n']){
    assert.throws(()=>empaquetar(u,modelo,destino));
  }
  for(const modeloInvalido of ['','https://modelo.test','grupo/ia:cloud','x";alert()','cloud-only','\n','m'.repeat(108)]){
    assert.throws(()=>empaquetar(origen,modeloInvalido,destino));
  }
  assert.equal(existsSync(destino),false);
});
test('cotejo del formato de la consulta generada por el servidor y lista cerrada de campos',()=>{
  const x=motor.preparar(consulta());
  assert.equal(x.sello,sello);
  assert.equal(x.messages[0].content,reglas.trimEnd());
  assert.deepEqual(JSON.parse(x.messages[1].content),ficha);
  assert(!JSON.stringify(x.messages).includes(sello));
  assert.throws(()=>motor.preparar('consulta libre'));
  assert.throws(()=>motor.preparar(consulta({...ficha,documento:'12345'})));
  assert.throws(()=>motor.preparar(consulta({...ficha,perfil:{persona:'Dato'}})));
  assert.throws(()=>motor.preparar(consulta({...ficha,entregables:'x'.repeat(32000)})));
  assert.throws(()=>motor.preparar(consulta().replace(sello,'otra revisión')));
});
test('sin autorización o ficha válida se hacen cero conexiones',async t=>{
  const red=t.mock.method(globalThis,'fetch',()=>{throw Error('No se debe invocar')});
  const signal=new AbortController().signal;
  await assert.rejects(motor.consultar(consulta(),modelo,false,signal),/PERMISO/);
  await assert.rejects(motor.consultar(consulta(),modelo,'true',signal),/PERMISO/);
  await assert.rejects(motor.consultar(consulta(),'otro:cloud',true,signal),/PERMISO/);
  await assert.rejects(motor.consultar('texto libre',modelo,true,signal),/FORMATO/);
  assert.equal(red.mock.callCount(),0);
});
test('servidor simulado. Una sola consulta local, sin cookies, herramientas, archivos ni credenciales',async t=>{
  const red=t.mock.method(globalThis,'fetch',async()=>retorno());
  const signal=new AbortController().signal;
  const resultado=JSON.parse(await motor.consultar(consulta(),modelo,true,signal));
  assert.equal(red.mock.callCount(),1);
  const [url,peticion]=red.mock.calls[0].arguments;
  assert.equal(url,'http://127.0.0.1:11434/v1/chat/completions');
  assert.equal(peticion.credentials,'omit');
  assert.equal(peticion.redirect,'error');
  assert.equal(peticion.cache,'no-store');
  assert.equal(peticion.referrerPolicy,'no-referrer');
  assert.equal(peticion.signal,signal);
  assert.deepEqual(Object.keys(peticion.headers).sort(),['Accept','Content-Type']);
  assert.deepEqual(JSON.parse(peticion.body),{model:modelo,stream:false,
    messages:motor.preparar(consulta()).messages,response_format:{type:'json_object'}});
  assert.deepEqual(resultado,{...salida,sello,modelo:'Equipo / '+modelo});
});
test('descarta respuestas no vinculables, duplicados y campos imprevistos',async t=>{
  let respuesta;
  t.mock.method(globalThis,'fetch',async()=>respuesta);
  for(respuesta of [retorno('texto'),retorno(JSON.stringify(salida).replace('{','{"objeto":"Duplicado",')),
    retorno(JSON.stringify({...salida,modelo:'Otro'})),retorno(JSON.stringify({...salida,diferenciaSustancial:1})),
    retorno(JSON.stringify({...salida,foo:1})),retorno(JSON.stringify({...salida,analisis:'x'.repeat(12001)})),
    retorno(undefined,{model:'distinto'}),retorno(undefined,{choices:[]}),
    retorno(undefined,{choices:[{finish_reason:'length',message:{role:'assistant',content:JSON.stringify(salida)}}]}),
    retorno(undefined,{choices:[{finish_reason:'stop',message:{role:'assistant',tool_calls:[],content:JSON.stringify(salida)}}]})]){
    await assert.rejects(motor.consultar(consulta(),modelo,true,new AbortController().signal),/FORMATO/);
  }
});
test('limita los bytes sin confiar en Content-Length. No acepta redirecciones, HTML ni errores de servicio',async t=>{
  let respuesta;
  t.mock.method(globalThis,'fetch',async()=>respuesta);
  for(respuesta of [new Response('x'.repeat(131073),{headers:{'Content-Type':'application/json'}}),
    new Response('',{headers:{'Content-Type':'application/json','Content-Length':'300000'}})]){
    await assert.rejects(motor.consultar(consulta(),modelo,true,new AbortController().signal),/LIMITE/);
  }
  respuesta=new Response('contenido privado',{status:500});
  await assert.rejects(motor.consultar(consulta(),modelo,true,new AbortController().signal),/^Error: SERVICIO$/);
  respuesta=Response.redirect('https://invalido.test');
  await assert.rejects(motor.consultar(consulta(),modelo,true,new AbortController().signal),/SERVICIO/);
  respuesta=new Response('<body>Fallo</body>',{headers:{'Content-Type':'text/html'}});
  await assert.rejects(motor.consultar(consulta(),modelo,true,new AbortController().signal),/FORMATO/);
});

function navegador(url=origen,anidado=false){
  const runtime={id:'id-simulacion',getURL:n=>'chrome-extension://id-simulacion/'+n,
    onMessage:{addListener:fn=>{runtime.escucha=fn}}};
  const emisor={id:runtime.id,url:runtime.getURL('consulta.html'),origin:'chrome-extension://'+runtime.id};
  const campo={readOnly:true,value:consulta()};
  const eventos=[];
  const destino={value:'',dispatchEvent:e=>eventos.push(e.type)};
  const panel={querySelector:selector=>selector.includes('data-consulta')?campo:destino};
  const document={documentElement:{setAttribute:()=>{}},querySelectorAll:()=>[panel]};
  const window={};
  vm.runInNewContext(leer('ia-terminal/enlace.js'),{
    chrome:{runtime},ORIGEN_IA_CNSC:origen,document,location:{origin:url},window,top:anidado?{}:window,Event
  });
  const enviar=(mensaje,autor=emisor)=>{
    let respuesta;
    runtime.escucha?.(mensaje,autor,r=>{respuesta=r});
    return respuesta;
  };
  return {enviar,campo,destino,eventos,emisor,escucha:!!runtime.escucha};
}
test('comprueba el puerto, la ventana principal y la identidad del panel antes de leer',()=>{
  assert.equal(navegador('https://gestor.entidad.test').escucha,false);
  assert.equal(navegador(origen,true).escucha,false);
  const {enviar,emisor}=navegador();
  const leer={tipo:'FICHA_4'};
  assert.equal(enviar(leer).consulta,consulta());
  for(const falso of [{id:'distinto'},{url:origen},{origin:'chrome-extension://ajena'}]){
    assert.equal(enviar(leer,{...emisor,...falso}),undefined);
  }
  assert.equal(enviar({tipo:'SIGEP'}),undefined);
});
test('la devolución no reemplaza un texto manual, otro expediente ni una revisión posterior',()=>{
  const {enviar,campo,destino,eventos}=navegador();
  const mensaje={tipo:'PROPUESTA_4',consulta:consulta(),respuesta:'prueba'};
  campo.value=consulta().replace(sello,'1'.repeat(64));
  assert.equal(enviar(mensaje).error,'CAMBIO');
  campo.value=consulta();
  destino.value='Pendiente de revisión';
  assert.equal(enviar(mensaje).error,'PENDIENTE');
  assert.equal(destino.value,'Pendiente de revisión');
  destino.value='';
  destino.disabled=true;
  assert.equal(enviar(mensaje).error,'PENDIENTE');
  assert.equal(eventos.length,0);
  destino.disabled=false;
  assert.equal(enviar(mensaje).recibida,true);
  assert.equal(destino.value,'prueba');
  assert.deepEqual(eventos,['input']);
  assert.equal(enviar(mensaje).error,'PENDIENTE');
});

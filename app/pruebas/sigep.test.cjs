'use strict';
// node --test pruebas/sigep.test.cjs
const test=require('node:test');
const assert=require('node:assert/strict');
const {readFileSync}=require('node:fs');
const {join}=require('node:path');
const {Script,createContext,runInNewContext}=require('node:vm');
const {documento,detalle,nodo,busqueda,fila,tabla,resultados,ficha}=require('./portal-ficticio.cjs');

const carpeta=join(__dirname,'../sigep');
const manifest=JSON.parse(readFileSync(join(carpeta,'manifest.json'),'utf8'));
const codigo=nombre=>new Script(readFileSync(join(carpeta,nombre),'utf8'),{filename:nombre});
const gestor=new Script(
  readFileSync(join(carpeta,'origen.js'),'utf8')+'\nORIGEN_GESTOR;').runInNewContext({});
const portal='https://portal.sigep.gov.co';
const id='11111111-1111-4111-8111-111111111111';
const solicitud={tipo:'CNSC_CONSULTAR_SIGEP',id,documento};
const respuesta={tipo:'CNSC_RESULTADO_SIGEP',id};
const fallo={...respuesta,error:'VERIFICAR_PANTALLA'};
const sinAcceso={...respuesta,error:'NO_DISPONIBLE'};
const lectura={
  documento,nombre:'Persona Ficticia',origen:portal,
  formacion:['Profesional | SNIES: 001234 | Graduado: Sí'],
  experiencia:['Analista | 01/02/2025 | Actual: Sí | Funciones: Revisar contratos | Verificado: No']
};

// Se ejecutan los tres archivos distribuidos en contextos separados. Solo se simulan
// el reloj, las API del navegador, la ventana del gestor y los controles del portal.
function entorno(opciones={}){
  const sesion={},acciones=[],mensajes=[],envios=[],pasos=[],marcas=[];
  const pestaña={id:7,url:portal+'/gestion'};
  const remitente={id:'extension-ficticia',origin:gestor,frameId:0,...opciones.remitente};
  const inicio=busqueda();
  const ver=nodo('Ver detalle');
  const editar=nodo('Editar');
  const registro=fila([documento,'CC','Persona','Ficticia',''],[editar,ver]);
  const lista=resultados(registro);
  const vista=ficha();
  const estudios=nodo('Educación formal');
  const experiencia=nodo('Experiencia laboral');
  vista.dom['a,button,[role=tab]']=[estudios,experiencia,editar];
  const formacion=tabla(['Título','Código SNIES','Graduado','Correo'],[
    fila(['Profesional','001234','SI','privado@example.org'])
  ]);
  const empleo=tabla(['Cargo','Fecha de inicio','Actual','Funciones','Verificado'],[
    fila(['Analista','01/02/2025','Sí','Revisar contratos','no'])
  ]);
  const sim={sesion,acciones,mensajes,envios,pasos,marcas,pestaña,remitente,inicio,ver,editar,lista,vista,formacion,empleo,
    pagina:inicio,ahora:100000,antesDeInyectar:null,alEsperar:null};
  let pendiente;
  function pulsar(n,accion,fn){
    n.click=()=>{acciones.push(accion);n.clics++;fn()};
  }
  function abrir(seccion){
    vista.dom.table=[];
    pendiente={seccion,disponible:sim.ahora+(opciones.demora||0)};
  }
  pulsar(inicio.buscar,'buscar',()=>{sim.pagina=lista});
  pulsar(ver,'ver',()=>{sim.pagina=vista});
  pulsar(estudios,'formación',()=>abrir(formacion));
  pulsar(experiencia,'experiencia',()=>abrir(empleo));
  function esperar(fn,ms){
    sim.ahora+=ms;
    if(pendiente&&sim.ahora>=pendiente.disponible){
      vista.dom.table=[pendiente.seccion];
      pendiente=undefined;
    }
    sim.alEsperar?.();
    queueMicrotask(fn);
  }

  let alPulsar,alMensaje;
  const chrome={
    action:{
      onClicked:{addListener:fn=>{alPulsar=fn}},
      setBadgeText:async m=>marcas.push(structuredClone(m)),
      setBadgeBackgroundColor:async()=>{},setTitle:async()=>{}
    },
    runtime:{id:'extension-ficticia',onMessage:{addListener:fn=>{alMensaje=fn}}},
    storage:{session:{
      async get(k){return {[k]:structuredClone(sesion[k])}},
      async set(datos){Object.assign(sesion,structuredClone(datos))},
      async remove(k){delete sesion[k]}
    }},
    tabs:{async get(tabId){
      if(tabId!==pestaña.id||sim.cerrada)throw Error('Pestaña simulada cerrada');
      return {...pestaña};
    }},
    scripting:{async executeScript({target,func,args}){
      if(target.tabId!==pestaña.id||target.allFrames)throw Error('Destino no permitido');
      pasos.push(args[0]);
      sim.antesDeInyectar?.(args[0]);
      // Chrome copia la función al documento. No se hereda el ámbito del operador.
      const resultado=runInNewContext('('+func.toString()+')(...args)',{
        args:structuredClone(args),document:sim.pagina.document,location:new URL(pestaña.url),Event
      });
      return [{result:structuredClone(resultado),frameId:0}];
    }}
  };
  const worker=createContext({chrome,URL,Date:{now:()=>sim.ahora},setTimeout:esperar,
    importScripts:(...archivos)=>archivos.forEach(n=>codigo(n).runInContext(worker))});
  codigo(manifest.background.service_worker).runInContext(worker);
  sim.habilitar=()=>alPulsar({...pestaña});
  const runtime={async sendMessage(datos){
    envios.push(structuredClone(datos));
    if(sim.desconectada)throw Error('Sin comunicación');
    return new Promise((resolve,reject)=>{
      let recibido=false;
      const abierto=alMensaje(structuredClone(datos),{...remitente},r=>{recibido=true;resolve(structuredClone(r))});
      if(!recibido&&abierto!==true)reject(Error('Se cerró el canal antes de responder'));
    });
  }};
  let recibir;
  const ventana={
    addEventListener:(tipo,fn)=>{if(tipo==='message')recibir=fn},
    postMessage:(datos,origen)=>mensajes.push({datos:structuredClone(datos),origen})
  };
  const contenido=createContext({window:ventana,top:opciones.iframe?{}:ventana,
    chrome:{runtime},location:{origin:opciones.origen||gestor}});
  for(const n of manifest.content_scripts[0].js)codigo(n).runInContext(contenido);
  sim.enviar=async(cambios={},evento={})=>{
    const previos=mensajes.length;
    await recibir?.({origin:gestor,source:ventana,data:{...solicitud,...cambios},...evento});
    return mensajes[previos]?.datos;
  };
  return sim;
}

test('la ventana, el operador y el portal devuelven juntos la lectura al origen previsto',async()=>{
  const s=entorno();
  await s.habilitar();
  assert.deepEqual(s.marcas,[{tabId:7,text:'OK'}]);
  assert.deepEqual(s.sesion,{operador:{tab:7,origen:portal,hasta:s.ahora+900000}});
  assert.deepEqual(s.acciones,[]);
  assert.deepEqual(await s.enviar(),{...respuesta,lectura});
  assert.deepEqual(s.mensajes,[{datos:{...respuesta,lectura},origen:gestor}]);
  assert.deepEqual(s.envios,[{id,documento}]);
  assert.deepEqual(s.acciones,['buscar','ver','formación','experiencia']);
  assert.equal(s.inicio.tipo.value,'C');
  assert.equal(s.inicio.numero.value,documento);
  assert.equal(s.editar.clics,0);
  assert.deepEqual(Object.keys(s.sesion.operador).sort(),['hasta','origen','tab']);
});

test('espera a que aparezcan los datos de cada apartado si la carga supera 800 ms',async()=>{
  const s=entorno({demora:1550});
  await s.habilitar();
  assert.deepEqual(await s.enviar(),{...respuesta,lectura});
  assert.deepEqual(s.acciones,['buscar','ver','formación','experiencia']);
});

test('lee ambas tablas en la vista inicial sin abrir apartados redundantes',async()=>{
  const s=entorno();
  s.vista.dom.table=[s.formacion,s.empleo];
  await s.habilitar();
  assert.deepEqual(await s.enviar(),{...respuesta,lectura});
  assert.deepEqual(s.acciones,['buscar','ver']);
});

test('distingue una tabla vacía identificada de un apartado que no carga',async()=>{
  for(const vacia of [true,false]){
    const s=entorno();
    s.empleo.selectores['tbody tr']=[];
    if(vacia)s.empleo.selectores['.ui-datatable-empty-message']=[nodo('Sin registros')];
    await s.habilitar();
    assert.deepEqual(await s.enviar(),vacia?{...respuesta,lectura:{...lectura,experiencia:[]}}:fallo);
    assert.deepEqual(s.acciones,['buscar','ver','formación','experiencia']);
  }
});

test('omite paginadores ocultos o inactivos y no devuelve lecturas parciales',async()=>{
  for(const inactivo of [true,false]){
    const s=entorno();
    const oculto=nodo();
    oculto.oculto=true;
    s.empleo.parentElement.querySelectorAll=()=>[oculto,nodo('',{class:inactivo?'ui-state-disabled':''})];
    await s.habilitar();
    assert.deepEqual(await s.enviar(),inactivo?{...respuesta,lectura}:fallo);
  }
});

test('omite ventanas secundarias, orígenes distintos y eventos de otros tipos',async()=>{
  for(const configuracion of [{iframe:true},{origen:gestor+'9'}]){
    const s=entorno(configuracion);
    assert.equal(await s.enviar(),undefined);
    assert.deepEqual(s.envios,[]);
  }
  const s=entorno();
  assert.equal(await s.enviar({},{origin:gestor+'9'}),undefined);
  assert.equal(await s.enviar({},{source:{}}),undefined);
  assert.equal(await s.enviar({tipo:'OTRO'}),undefined);
  assert.deepEqual(s.envios,[]);
  assert.deepEqual(s.mensajes,[]);
});

test('el operador rechaza remitente, marco, origen y parámetros inválidos sin tocar el portal',async()=>{
  for(const remitente of [{id:'otro'},{frameId:1},{origin:gestor+'9'}]){
    const s=entorno({remitente});
    assert.deepEqual(await s.enviar(),sinAcceso);
    assert.deepEqual(s.pasos,[]);
  }
  const s=entorno();
  await s.habilitar();
  for(const valor of ['123 456','CC 0001','1'.repeat(21),null]){
    assert.deepEqual(await s.enviar({documento:valor}),sinAcceso);
  }
  assert.deepEqual(await s.enviar({id:'invalido'}),{...sinAcceso,id:'invalido'});
  assert.deepEqual(s.pasos,['habilitar']);
});

test('requiere habilitación, la limita a 15 minutos y comprueba la caducidad durante la lectura',async()=>{
  const s=entorno();
  assert.deepEqual(await s.enviar(),fallo);
  await s.habilitar();
  s.ahora+=900000;
  assert.deepEqual(await s.enviar(),fallo);
  assert.deepEqual(s.acciones,[]);
  await s.habilitar();
  s.ahora+=899950;
  assert.deepEqual(await s.enviar(),fallo);
  assert.deepEqual(s.acciones,['buscar']);
});

test('un origen indebido o la pantalla de ingreso no habilitan la pestaña',async()=>{
  for(const url of ['http://sigep.gov.co','https://sigep.gov.co.example.test',portal+':8443']){
    const s=entorno();
    s.pestaña.url=url;
    await s.habilitar();
    assert.equal(s.marcas.at(-1).text,'!');
    assert.deepEqual(s.sesion,{});
    assert.deepEqual(s.pasos,[]);
  }
  const s=entorno();
  await s.habilitar();
  s.inicio.dom['input[type=password]']=[nodo()];
  await s.habilitar();
  assert.deepEqual(s.sesion,{});
  assert.deepEqual(await s.enviar(),fallo);
  assert.deepEqual(s.acciones,[]);
});

test('detiene la consulta si la pestaña cambia de origen antes de ejecutar la búsqueda',async()=>{
  const s=entorno();
  await s.habilitar();
  s.antesDeInyectar=()=>{s.pestaña.url='https://otra.sigep.gov.co/'};
  assert.deepEqual(await s.enviar(),fallo);
  assert.deepEqual(s.acciones,[]);
});

test('una pestaña cerrada, la retirada de la habilitación y un cambio de origen detienen la lectura',async()=>{
  for(const cambio of [s=>{s.cerrada=true},s=>{delete s.sesion.operador},s=>{s.pestaña.url='https://otro.example.org'}]){
    const s=entorno();
    await s.habilitar();
    s.alEsperar=()=>cambio(s);
    assert.deepEqual(await s.enviar(),fallo);
    assert.deepEqual(s.acciones,['buscar']);
  }
});

test('las coincidencias múltiples, una lista paginada o un documento distinto en el detalle fallan sin devolver datos',async()=>{
  for(const caso of ['duplicado','paginada','persona']){
    const s=entorno();
    await s.habilitar();
    const t=s.lista.dom.table[0];
    if(caso==='duplicado')t.selectores['tbody tr'].push(t.selectores['tbody tr'][0]);
    if(caso==='paginada')t.parentElement=tabla([],[],true).parentElement;
    if(caso==='persona')s.vista.dom[detalle]=[nodo('CC 00009999')];
    assert.deepEqual(await s.enviar(),fallo);
    assert.equal(s.ver.clics,caso==='persona'?1:0);
    assert.equal(s.editar.clics,0);
  }
});

test('evita activar controles deshabilitados o que abren una ventana distinta',async()=>{
  for(const control of ['buscar','ver','experiencia']){
    const s=entorno();
    await s.habilitar();
    if(control==='buscar')s.inicio.buscar.formTarget='_blank';
    if(control==='ver')s.ver.disabled=true;
    if(control==='experiencia')s.vista.dom['a,button,[role=tab]'][1].target='_blank';
    assert.deepEqual(await s.enviar(),fallo);
    assert.equal(s.acciones.includes(control),false);
  }
});

test('la espera termina si el portal no entrega un resultado y la comunicación fallida no expone datos',async()=>{
  const s=entorno();
  s.lista.dom.table=[];
  await s.habilitar();
  assert.deepEqual(await s.enviar(),fallo);
  assert.equal(s.pasos.filter(p=>p==='resultado').length,22);
  s.desconectada=true;
  assert.deepEqual(await s.enviar(),{...respuesta,error:'SIN_CONEXION'});
  assert.equal(s.inicio.buscar.clics,1);
});

test('impide otra consulta simultánea y conserva la primera',async()=>{
  const s=entorno();
  await s.habilitar();
  const primera=s.enviar();
  const otro='22222222-2222-4222-8222-222222222222';
  await s.enviar({id:otro});
  await primera;
  assert.deepEqual(s.mensajes.map(m=>m.datos),[{...sinAcceso,id:otro},{...respuesta,lectura}]);
  assert.equal(s.inicio.buscar.clics,1);
});

test('habilitación automática comprueba la sesión sin enviar cédula ni iniciar búsqueda',async()=>{
  const s=entorno(),sol={tipo:'CNSC_COMPROBAR_SIGEP'};
  const esperado={tipo:'CNSC_ESTADO_SIGEP',id,lista:false};
  assert.deepEqual(await s.enviar(sol),esperado);
  await s.habilitar();
  const hasta=s.sesion.operador.hasta;
  assert.deepEqual(await s.enviar(sol),{...esperado,lista:true});
  assert.deepEqual(s.envios,[{estado:true,id},{estado:true,id}]);
  assert.deepEqual(s.acciones,[]);
  assert.equal(s.sesion.operador.hasta,hasta);
  s.ahora=hasta;
  assert.deepEqual(await s.enviar(sol),esperado);
  assert.deepEqual(s.acciones,[]);
});
test('una pestaña cerrada o un mensaje desde un marco ajeno impide la espera automática',async()=>{
  const sol={tipo:'CNSC_COMPROBAR_SIGEP'};
  for(const configuracion of [{remitente:{frameId:1}},{remitente:{origin:gestor+'9'}},{}]){
    const s=entorno(configuracion);
    await s.habilitar();
    if(!configuracion.remitente)s.cerrada=true;
    assert.deepEqual(await s.enviar(sol),{tipo:'CNSC_ESTADO_SIGEP',id,lista:false});
    assert.deepEqual(s.acciones,[]);
  }
});

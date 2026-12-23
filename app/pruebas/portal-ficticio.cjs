'use strict';
const {readFileSync}=require('node:fs');
const {join}=require('node:path');
const {Script}=require('node:vm');

const portal=new Script(readFileSync(join(__dirname,'../sigep/portal.js'),'utf8')+'\nportalSigep;',
  {filename:'portal.js'});
const documento='00001234';
const campos='input:not([type]),input[type=text],input[type=number],input[type=search]';
const controles='button,a,input[type=submit],input[type=button]';
const detalle='td,dd,span,p,strong,div';

// Cada nodo expone solo las consultas y eventos que usa la extensión. Sin acceso a la red.
function nodo(innerText='',atributos={}){
  return {
    innerText,children:[],value:'',eventos:[],clics:0,selectores:{},
    classList:{contains:clase=>(atributos.class||'').split(' ').includes(clase)},
    getClientRects(){return this.oculto?[]:[{}]},
    contains(x){return this===x||this.children.includes(x)},
    closest(selector){return selector==='tr'?this.fila:null},
    getAttribute(nombre){return atributos[nombre]??null},
    querySelectorAll(selector){return this.selectores[selector]??[]},
    querySelector(selector){return this.querySelectorAll(selector)[0]??null},
    dispatchEvent(evento){this.eventos.push([evento.type,evento.bubbles])},
    click(){this.clics++}
  };
}
function pagina(texto='Gestionar hoja de vida',url='https://www.funcionpublica.gov.co'){
  const document=nodo();
  document.body=nodo(texto);
  const fn=portal.runInNewContext({document,location:new URL(url),Event});
  return {document,dom:document.selectores,ejecutar:(op,id=documento)=>structuredClone(fn(op,id,new URL(url).origin))};
}
function busqueda(){
  const p=pagina();
  const numero=nodo('',{'aria-label':'Número de identificación'});
  const tipo=nodo('',{'aria-label':'Tipo de documento'});
  const buscar=nodo('Buscar');
  tipo.options=[{text:'Pasaporte',value:'P'},{text:'Cédula de ciudadanía',value:'C'}];
  numero.form=nodo();
  numero.form.selectores={[controles]:[nodo('Editar'),buscar],select:[tipo]};
  p.dom[campos]=[numero];
  return {...p,numero,tipo,buscar};
}
function fila(valores,botones=[]){
  const tr=nodo();
  tr.cells=valores.map(v=>nodo(v));
  tr.selectores['a,button']=botones;
  return tr;
}
function tabla(columnas,filas,paginada=false){
  const t=nodo();
  t.selectores={'thead th':columnas.map(v=>nodo(v)),'tbody tr':filas};
  t.parentElement={querySelectorAll:s=>paginada&&s.includes('paginator-next')?[nodo()]:[]};
  return t;
}
function resultados(...filas){
  const p=pagina();
  p.dom.table=[tabla(['Número de documento','Tipo de documento','Nombres','Apellidos','Acciones'],filas)];
  return p;
}
function ficha(){
  const p=pagina('Hoja de vida · Datos personales');
  p.dom[detalle]=[nodo('C.C. 0000.1234')];
  return p;
}

module.exports={documento,campos,controles,detalle,nodo,pagina,busqueda,fila,tabla,resultados,ficha};

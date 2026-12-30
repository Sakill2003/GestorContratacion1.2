import {Paa} from './paa';
import {Envio} from './envio';
import {Portal} from './portal';
import {CarpetasContratistas} from './carpetas';
import {NecesidadesPlan} from './necesidades-plan';
import {SolicitudCdp} from './solicitud-cdp';
import {EvaluacionPlan} from './evaluacion-plan';
import {Memorando} from './memorando';
import {Tablero} from './tablero';
import {Soportes} from './soportes';
import {EstudioPlan} from './estudio-plan';
import {Presupuesto} from './presupuesto';
import {Component, provideZoneChangeDetection} from '@angular/core';
import {bootstrapApplication} from '@angular/platform-browser';
import {provideAnimationsAsync} from '@angular/platform-browser/animations/async';
import {FormsModule} from '@angular/forms';
import {CommonModule} from '@angular/common';
import {providePrimeNG} from 'primeng/config';
import Aura from '@primeuix/themes/aura';
import {ButtonModule} from 'primeng/button';
import {TableModule} from 'primeng/table';
import {InputTextModule} from 'primeng/inputtext';
import {DialogModule} from 'primeng/dialog';
import {Honorarios} from './honorarios';
import {Salario} from './salario';

const pesos=new Intl.NumberFormat('es-CO',{style:'currency',currency:'COP',maximumFractionDigits:2,minimumFractionDigits:0});
const hoy=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Bogota'}).format(new Date());
const norm=(s:any)=>String(s??'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();

@Component({
 selector:'gestor-app',standalone:true,
 imports:[CommonModule,FormsModule,TableModule,ButtonModule,InputTextModule,DialogModule,Honorarios,Salario,Presupuesto,EstudioPlan,Soportes,Envio,Portal,CarpetasContratistas,SolicitudCdp,EvaluacionPlan,Memorando,Tablero,Paa,NecesidadesPlan],
 templateUrl:'./app.html'
})
class App {
 actualizacion=0; portal=location.hash==='#contratista'; estudioLinea:number|null=null; cdpLinea:number|null=null; evaluacionLinea:number|null=null; memoLinea:number|null=null; yo:any=null; ctx:any; pagina='Inicio'; menu=false; listo=false; cargando=false;
 solicitud:any=null; buscarCuenta=''; login=''; clave=''; nueva=''; repetir=''; cambiando=false; msg=''; error=''; token='';
 y=Math.max(2027,new Date().getFullYear()+1); years=Array.from({length:75},(_,i)=>2026+i);
 areas:any[]=[]; cuentas:any[]=[]; tiempos:any[]=[]; lista:any[]=[]; alta:any={rol:'ENLACE'}; seleccion:any=null;
 q=''; filtro=''; ambito=''; tipo=''; f:any=null; c:any={}; edit=false; desde=''; cambios=false;
 archivo:File|null=null; previo:any; motivo=''; proyeccion=false; nota=''; sec=0; reloj:any; toast:any;
 meses=['Enero','Febrero','Marzo','Abril','Mayo','Junio','Julio','Agosto','Septiembre','Octubre','Noviembre','Diciembre'];
 estados:Record<string,string>={BORRADOR:'Borrador',ENVIADA:'En revisión',DEVUELTA:'Devuelta',PRIORIZADA:'Priorizada',ARCHIVADA:'Archivada'};
 tipos:Record<string,string>={PERSONAL:'Personal',FINANCIERA:'Financiera',TECNOLOGICA:'Tecnológica'};
 roles:Record<string,string>={SUPERVISOR:'Supervisor general',CANDIDATO:'Candidato',SG:'Secretaría General',TH:'Talento Humano',OAJ:'Enlace de la OAJ',JEFEOAJ:'Jefatura de la OAJ',OAP:'Oficina Asesora de Planeación',DAC:'Dirección de Apoyo Corporativo',ENLACE:'Enlace',CONSOLIDADOR:'Consolidación',ADMIN:'Administración'};
 iconos:Record<string,string>={'Enviar documentos':'pi-upload','Carpetas de candidatos':'pi-folder','CDP':'pi-file-check','Evaluación de experiencia':'pi-id-card','Memorando':'pi-send','Inicio':'pi-home','Plan de necesidades':'pi-book','Documentos':'pi-folder-open','Estudios previos':'pi-file-edit','Necesidades':'pi-list','Avance en Excel':'pi-file-import','Por dependencia':'pi-building','Proyecto de PAA':'pi-briefcase','Honorarios':'pi-wallet','Accesos':'pi-users','Conciliación':'pi-calculator','Normas y cierre':'pi-verified'};
 get enlace(){return this.yo?.rol==='ENLACE'}
 get coordina(){return ['CONSOLIDADOR','OAP','DAC'].includes(this.yo?.rol)}
 get admin(){return this.yo?.rol==='ADMIN'}
 get juridico(){return ['OAJ','JEFEOAJ'].includes(this.yo?.rol)}
 get documentos(){return ['CANDIDATO','SG','TH','SUPERVISOR'].includes(this.yo?.rol)}
 get nav(){return this.yo.rol==='SUPERVISOR'?['Inicio','Plan de necesidades']:this.documentos?(this.yo.rol==='SG'?['Inicio','CDP','Evaluación de experiencia','Memorando','Carpetas de candidatos','Plan de necesidades']:['Documentos']):this.juridico?['Inicio','Estudios previos','Carpetas de candidatos','CDP','Plan de necesidades']:this.admin?['Accesos','Honorarios']:this.enlace?['Inicio','Plan de necesidades','Necesidades','Estudios previos','Evaluación de experiencia','CDP','Enviar documentos','Carpetas de candidatos','Memorando','Normas y cierre','Honorarios','Avance en Excel']:['Inicio','Plan de necesidades','Necesidades','Por dependencia','Conciliación',...(['OAP','DAC'].includes(this.yo.rol)?['CDP']:[]),'Proyecto de PAA','Honorarios']}
 get filas(){
  return this.lista.filter(r=>(this.pagina==='Proyecto de PAA'?r.estado==='PRIORIZADA':this.filtro?this.filtro===r.estado:r.estado!=='ARCHIVADA')
   &&(!this.ambito||this.ambito===r.area)&&(!this.tipo||this.tipo===r.tipo)
   &&(!this.q||norm([r.id,r.objeto,r.rubro,r.idAnterior,r.idPaa,r.perfil,r.legado].join(' ')).includes(norm(this.q.trim()))))
    .sort((a,b)=>(a.prioridad||999999)-(b.prioridad||999999)||a.id-b.id)
 }
 get activas(){return this.lista.filter(n=>n.estado!=='ARCHIVADA')}
 get suma(){return this.total(this.filas,'total')}
 total(rs:any[],campo:string){return rs.reduce((s,r)=>s+Number(r[campo]||0),0)}
 cuenta(estado:string){return this.lista.filter(n=>n.estado===estado).length}
 resumen(a:string,estado?:string){return this.activas.filter(n=>n.area===a&&(!estado||n.estado===estado))}
 area(a:string){return this.areas.find(x=>x.codigo===a)?.nombre||a}
 get referencia(){return this.ctx?.tarifas.find((t:any)=>t.codigo===this.f?.perfil)}
 get proy(){return this.ctx?.escenario&&this.ctx.base<this.y}
 get perfilado(){return this.f?.tipo==='PERSONAL'}
 cop=(x:any)=>pesos.format(Number(x||0));
 perfiles:any[]=[];
 entrarPrueba(usuario:string){if(usuario)this.ejecutar(async()=>{
   await this.api('/pruebas/ingreso',{usuario});
   this.token='';this.yo=await this.api('/yo');this.clave='';await this.abrir();
 })}
 async ngOnInit(){
  this.api('/pruebas/perfiles').then(p=>this.perfiles=p||[]).catch(()=>{});
  try{this.yo=await this.api('/yo');await this.abrir()}catch(e:any){if(this.yo)this.error=e.message}finally{this.listo=true}
 }
 async api(url:string,body?:any):Promise<any>{
  let opts:RequestInit={cache:'no-store',credentials:'same-origin'};
  if(body!==undefined){
   if(!this.token)this.token=(await this.api('/csrf')).token;
   const raw=body instanceof FormData||body instanceof URLSearchParams;
   opts={...opts,method:'POST',headers:{'X-CSRF-TOKEN':this.token,...(raw?{}:{'Content-Type':'application/json'})},body:raw?body:JSON.stringify(body)};
  }
  const r=await fetch('/api'+url,opts);
  if(!r.ok){
   if(r.status===401||r.status===403){this.token='';if(url!=='/ingreso'){this.limpiar();throw Error('La sesión expiró o su cuenta no tiene permiso. Ingrese de nuevo.')}}
   const d=await r.json().catch(()=>({}));
   throw Error(d.mensaje||(r.status===401?'Revise usuario y contraseña. Tras varios intentos espere cinco minutos.':r.status===409?'Hubo cambios. Actualice la bandeja y revise la última versión.':'No se pudo realizar la operación. Revise los datos y vuelva a intentarlo.'));
  }
  const t=await r.text();return t?JSON.parse(t):null
 }
 async ejecutar(fn:()=>Promise<void>){
  if(this.cargando)return;this.error='';this.msg='';this.cargando=true;
  try{await fn()}catch(e:any){this.error=e?.message==='Failed to fetch'?'No hay conexión con el servidor. Vuelva a intentar.':e.message}
  finally{this.cargando=false}
 }
 aviso(msg:string){this.msg=msg;clearTimeout(this.toast);this.toast=setTimeout(()=>this.msg='',5000)}
 limpiar(){this.yo=null;this.ctx=null;this.solicitud=null;this.buscarCuenta='';this.cierre=null;this.normas=[];this.areas=[];this.lista=[];this.cuentas=[];this.lista=[];this.f=null;this.token='';this.nueva='';this.repetir='';this.clave='';this.cambiando=false;this.alta={rol:'ENLACE'};this.reset();this.sec++}
 reset(){this.solicitud=null;this.alta={rol:'ENLACE'};this.q='';this.filtro='';this.ambito='';this.tipo='';this.archivo=null;this.previo=null;this.constancia='';this.motivo='';this.seleccion=null;this.f=null;this.menu=false;this.changesOff()}
 changesOff(){clearTimeout(this.reloj);this.changes(false);this.sec++}
 changes(on=true){this.cambios=on}
 ingresar(){this.ejecutar(async()=>{
   await this.api('/ingreso',new URLSearchParams({username:this.login.trim(),password:this.clave}));
   this.token='';this.yo=await this.api('/yo');this.clave='';await this.abrir();
 })}
 async abrir(){this.cambiando=this.yo.temporal;if(!this.cambiando){
   if(this.yo.rol==='CANDIDATO'){
    const asignacion=await this.api('/vigencia-candidato');
    if(this.years.includes(asignacion.vigencia))this.y=asignacion.vigencia;
   }
   this.pagina=this.nav[0];await this.cargar()
  }}
 cambiar(){this.ejecutar(async()=>{
   if(this.nueva!==this.repetir)throw Error('Las contraseñas nuevas no coinciden.');
   await this.api('/clave',{anterior:this.clave,nueva:this.nueva});this.limpiar();this.aviso('Contraseña guardada. Ingrese con su nueva contraseña.');
 })}
 salir(){if(this.descartar())this.ejecutar(async()=>{await this.api('/salir',{});this.limpiar();this.login=''})}
 cierre:any; normas:any[]=[]; constancia='';
 finalizar(){this.ejecutar(async()=>{await this.api('/'+this.y+'/cierre',{ultima:this.cierre.ultima,constancia:this.constancia});this.constancia='';await this.cargar();this.aviso('Reporte de la dependencia cerrado.')})}
 async cargar(){const a='/'+this.y;if(this.enlace){this.cierre=await this.api(a+'/cierre');this.normas=(await this.api(a+'/normas')).actos}const [ctx,datos]=await Promise.all([this.api(a+'/contexto'),(this.documentos||this.juridico)?Promise.resolve([]):this.api(this.admin?'/cuentas':a+'/necesidades')]);this.ctx=ctx;this.areas=ctx.areas;if(this.admin){this.cuentas=datos;this.tiempos=await this.api(a+'/admin/tiempos').catch(()=>[])}else this.lista=datos}
 descartar(){return !this.cambios||confirm('Hay cambios sin guardar. ¿Desea descartarlos?')}
 ir(p:string,area=''){if(!this.descartar())return;this.reset();this.pagina=p;this.ambito=area;this.error='';window.scrollTo({top:0})}
 anio(y:number){if(!this.descartar())return;const previo=this.y;this.ejecutar(async()=>{this.y=+y;try{await this.cargar();this.reset();if(previo!==this.y)this.pagina=this.nav[0];this.actualizacion++}catch(e){this.y=previo;throw e}})}
 descargarExcel(ruta:string,nombre:string){
  this.ejecutar(async()=>{
   const r=await fetch('/api/'+this.y+'/'+ruta,{cache:'no-store',credentials:'same-origin'});
   if(!r.ok){
    if(r.status===401){this.limpiar();throw Error('La sesión expiró. Ingrese de nuevo.')}
    throw Error((await r.json().catch(()=>({}))).mensaje||'No fue posible generar el archivo. Actualice la información e intente de nuevo.');
   }
   const a=document.createElement('a');a.href=URL.createObjectURL(await r.blob());
   a.download=r.headers.get('Content-Disposition')?.match(/filename="([^"]+)"/)?.[1]||nombre;
   a.click();setTimeout(()=>URL.revokeObjectURL(a.href),5000)
  })
 }
 exportarArea(codigo:string){this.descargarExcel('necesidades/exportar?area='+encodeURIComponent(codigo),'F-GF-004-'+this.y+'-'+codigo+'.xlsx')}
 get filtradas(){
  const q=norm(this.buscarCuenta.trim());
  return this.cuentas.filter(u=>!q||norm([u.usuario,u.nombre,this.roles[u.rol],this.area(u.area)].join(' ')).includes(q))
 }
 prepararAcceso(u:any){
  this.solicitud={usuario:u.usuario,nombre:u.nombre,marca:u.marca,activa:u.activa,clave:'',referencia:''};
  this.changes();
  setTimeout(()=>document.getElementById('referencia-acceso')?.focus());
 }
 cancelarAcceso(){this.solicitud=null;this.changesOff()}
 recuperar(){
  const d=this.solicitud;
  if(!d||!d.confirmado||!d.clave||!d.referencia.trim())return;
  this.ejecutar(async()=>{
   await this.api('/cuentas/recuperar',{usuario:d.usuario,marca:String(d.marca),clave:d.clave,referencia:d.referencia});
   this.cancelarAcceso();this.aviso('Clave temporal registrada. Entregue la clave por el canal privado autorizado.');await this.cargar()
  })
 }
 crear(){this.ejecutar(async()=>{await this.api('/cuentas',this.alta);this.alta={rol:'ENLACE'};await this.cargar();this.aviso('Cuenta creada. El primer ingreso exige cambiar la contraseña.')})}
 baja(u:any){if(confirm('¿Desactivar el acceso de '+u.nombre+'? Se conservarán sus registros.'))this.ejecutar(async()=>{await this.api('/baja',{usuario:u.usuario});await this.cargar();this.aviso('Cuenta desactivada.')})}
 tarifas(d:any){this.ejecutar(async()=>{await this.api('/'+this.y+'/referencia',d);this.changesOff();await this.cargar();this.aviso('Referencia guardada. Se revisaron las necesidades de personal.')})}
 nuevo(){
  this.desde=this.pagina;this.edit=true;this.c={};this.f={fecha:hoy(),tipo:'PERSONAL',gasto:'',perfil:'',mes:1,duracion:1,unidad:'MESES',directo:0,indirecto:0,prioridad:this.activas.length+1,item:this.lista.reduce((m,n)=>Math.max(m,Number(n.item)||0),0)+1};
  this.recalcular(false);window.scrollTo(0,0)
 }
 abrirFila(r:any,edit=false){this.ejecutar(async()=>{
  this.f=await this.api('/necesidad/'+r.id);this.desde=this.pagina;this.c=this.f;this.edit=edit;this.proyeccion=false;this.nota='';this.changesOff();if(edit)this.recalcular(false);window.scrollTo(0,0)
 })}
 reclasificar(tipo:string){const cambio=this.perfilado!==(tipo==='PERSONAL');this.f.tipo=tipo;if(cambio){this.f.mensual=null;this.f.perfil='';this.f.actual=null;this.f.futura=null}this.recalcular()}
 recalcular(dirty=true){
   if(!this.edit||!this.f)return;
   if(dirty)this.changes();
   const seq=++this.sec;clearTimeout(this.reloj);
   this.reloj=setTimeout(async()=>{try{
    const datos=await this.api('/'+this.y+'/calcular',this.f);if(seq===this.sec)this.c=datos;
   }catch(e:any){if(seq===this.sec)this.error=e.message}},170)
 }
 guardar(){this.ejecutar(async()=>{
   const r=await this.api('/'+this.y+'/guardar',this.f);
   this.changesOff();this.edit=false;this.proyeccion=false;this.nota='';this.f=await this.api('/necesidad/'+r.id);this.c=this.f;await this.cargar();
   this.aviso('Borrador guardado. Revise la ficha antes de enviarla.');window.scrollTo(0,0)
 })}
 accion(accion:string){
  if(accion==='ARCHIVAR'&&!confirm('¿Archivar este borrador? Podrá restaurarlo desde el filtro Archivada.'))return;
  this.ejecutar(async()=>{
   await this.api('/necesidad/'+this.f.id+'/accion',{accion,revision:this.f.revision,nota:this.nota,aceptaProyeccion:this.proyeccion});
   this.reset();await this.cargar();this.aviso(({ENVIAR:'Enviada a consolidación.',DEVOLVER:'Devuelta a la dependencia.',PRIORIZAR:'Incluida en el proyecto de PAA.',ARCHIVAR:'Borrador archivado.',RESTAURAR:'Borrador restaurado.'} as any)[accion])
  })
 }
 elegir(ev:Event){this.archivo=(ev.target as HTMLInputElement).files?.[0]||null;this.previo=null;this.error=''}
 importar(aplicar=false){this.ejecutar(async()=>{
   if(!this.archivo)throw Error('Seleccione el archivo de avance.');
   const data=new FormData();data.set('archivo',this.archivo);
   if(aplicar){data.set('confirmar',this.previo.sello);data.set('motivo',this.motivo)}
   const r=await this.api('/'+this.y+'/importar',data);
   if(!aplicar){this.previo=r;return}
   await this.cargar();this.ir('Inicio');this.aviso('Lote '+r.lote+' · '+(r.filas.length-r.duplicados)+' borradores cargados. Revise cada uno.');
  })}
 descargar(){this.ejecutar(async()=>{
  const result=await this.api('/'+this.y+'/propuesta');
  const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([JSON.stringify(result,null,2)],{type:'application/json'}));a.download='Propuesta-PAA-'+this.y+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),2000)
 })}
}
bootstrapApplication(App,{providers:[provideZoneChangeDetection({eventCoalescing:true}),provideAnimationsAsync(),providePrimeNG({theme:{preset:Aura,options:{darkModeSelector:false}}})]}).catch(console.error);

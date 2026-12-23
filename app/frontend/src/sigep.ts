import {CommonModule} from '@angular/common';
import {Component,DoCheck,EventEmitter,Input,OnDestroy,Output} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';
import {ButtonModule} from 'primeng/button';

interface Tramo {
  desde:string;
  hasta:string;
  tipo:string;
  soporte:string;
  cotejado:boolean;
}
interface Asignacion {
  diasRequeridos:number;
  diasAsignados:number;
  diasFaltantes:number;
}
interface Clasificacion extends Asignacion {
  resumen:string;
  estado:string;
  dias:number;
  pendientes:number;
  alertas:string[];
  componentes:(Asignacion&{tipo:string,anios:number})[];
}

interface Lectura {
  id:string;
  corte:string;
  secuencia:number;
  tramos?:Tramo[];
  hito?:string;
  clasificacion?:Clasificacion;
  resumen:string;
  requisitos:{tipo:string,anios:number}[];
  motor?:{control:string,version?:string,programas?:string[],cruces?:string[],qr?:string,avisos:string[]};
  dias:number;
  alertas:string[];
  formacion:string;
  experienciaAcreditada:string;
  instante:string;
  autor:string;
  actual:boolean;
}
interface Informe {
  revision:string;
  disponible:boolean;
  motivo:string;
  lectura?:Lectura;
}

@Component({
  selector:'app-sigep',standalone:true,imports:[CommonModule,FormsModule,TableModule,ButtonModule],templateUrl:'./sigep.html',
  styles:[`
    :host{display:block;min-width:0;margin:16px 0}
    section{border:1px solid #c5dce7;background:#f5fafc;border-radius:12px;padding:16px;overflow-wrap:anywhere}
    .heading{margin:0 0 10px}
    .heading a{font-size:.94rem;font-weight:600}
    ol{font-size:.92rem;margin:12px 0;padding-left:20px}
    .actions{margin:12px 0}
    .pill{background:#e0edf6;color:#234965}
    .resultado{margin-top:14px;padding:14px;border:1px solid var(--border);border-radius:9px;background:white}
    .resultado p{white-space:pre-line}
    .resultado small{margin-top:8px}
    .resultado strong{font-size:.95rem}
    .periodos{border-top:1px solid var(--border);margin-top:16px;padding-top:16px;container-type:inline-size}
    .periodos h4{margin:0 0 8px}
    .periodos label{margin:8px 0}
    .periodos input[type=checkbox]{flex:none}
    .periodos p-table{display:block;margin:14px 0}
    .periodos tr th,.periodos tr td{padding:10px 8px;vertical-align:top;white-space:normal}
    .periodos th[scope=row]{width:29%;background:#f5fafc;font-size:.9rem}
    .periodos time{font-variant-numeric:tabular-nums;white-space:nowrap}
    .periodos .apoyo{white-space:pre-line}
    .periodos select{white-space:normal}
    .periodos .faltante{color:#8b3d0b;font-weight:600}
    .cuadre{padding:14px;background:#f4f8fb;border-radius:10px;margin-top:18px}
    .cuadre li{margin:10px 0}
    .cuadre small{margin:1px 0}
    .dias{font-variant-numeric:tabular-nums}
    @container (max-width:380px){
      .periodos tr{display:grid;grid-template-columns:minmax(0,1fr)}
      .periodos th[scope=row]{width:100%}
      .periodos th small,.periodos th time{display:inline;margin:0 4px}
      .periodos .acciones button{width:100%}
    }
    @media(max-width:640px){section,.resultado{padding:10px}}
  `]
})
export class Sigep implements DoCheck,OnDestroy {
  @Input() app:any;
  @Input() ficha:any;
  @Input() cambiosSoporte=false;
  @Output() verificado=new EventEmitter<any>();
  @Output() edicion=new EventEmitter<boolean>();
  @Output() desfase=new EventEmitter<boolean>();
  private referencia='';
  private secuencia=0;
  private retirar?:()=>void;
  informe?:Informe;
  estado:'inicio'|'vinculando'|'consultando'|'esperando'|'registrando'|'clasificando'|'inactivo'='inicio';
  error='';
  errorClasificacion='';
  aviso='';
  tramos:Tramo[]=[];
  hito='';
  cambios=false;
  desactualizado=false;
  primero=0;
  readonly porPagina=5;
  readonly estados:Record<string,string>={
    SIN_MINIMO:'Sin mínimo de experiencia',PENDIENTE:'Cotejo pendiente',
    TIEMPO_INSUFICIENTE:'Tiempo insuficiente',TIEMPO_CUBIERTO:'Tiempo cubierto según el cálculo'
  };
  readonly tipos=[
    {valor:'PENDIENTE',nombre:'Pendiente'},
    {valor:'GENERAL',nombre:'General'},
    {valor:'LABORAL',nombre:'Laboral'},
    {valor:'PROFESIONAL',nombre:'Profesional'},
    {valor:'RELACIONADA',nombre:'Relacionada'},
    {valor:'PROFESIONAL_RELACIONADA',nombre:'Profesional relacionada'},
    {valor:'EXCLUIDA',nombre:'Excluida'}
  ];
  get ruta(){return '/'+this.app.y+'/sigep/'+this.ficha.id}
  get ocupado(){return this.estado!=='inactivo'}
  get editable(){
    const l=this.informe?.lectura;
    return !!(!this.desactualizado&&this.app?.yo?.rol==='TH'&&this.informe?.disponible&&l?.actual&&l.id&&Array.isArray(l.tramos));
  }
  get permiteConstancia(){
    return this.ficha?.items?.find((item:any)=>item.codigo==='TH_SIGEP')?.subir!==false;
  }
  get profesional(){
    return !!this.informe?.lectura?.requisitos?.some(r=>r.tipo.toUpperCase().includes('PROFESIONAL'))||
      this.tramos.some(t=>t.tipo.startsWith('PROFESIONAL'));
  }
  get hitoPosterior(){
    const corte=this.informe?.lectura?.corte;
    return !!(this.profesional&&corte&&this.hito&&this.hito>corte);
  }
  get faltaSoporte(){return this.tramos.findIndex(t=>t.cotejado&&!t.soporte.trim())}
  nombreTipo(tipo:string){
    return this.tipos.find(t=>t.valor===tipo.toUpperCase().replaceAll(' ','_'))?.nombre||tipo;
  }
  private comprobarRevision(info:Informe,revision:string,esCambio=false){
    this.desactualizado=!info?.revision||this.ficha.revision!==revision||(!esCambio&&info.revision!==revision);
    this.desfase.emit(this.desactualizado);
    if(this.desactualizado)return false;
    if(esCambio){
      this.ficha.revision=info.revision;
      this.referencia=[this.app.y,this.ficha.id,info.revision].join('/');
    }
    return true;
  }
  private async comprobarConflicto(actual:number,revision:string){
    if(actual!==this.secuencia)return;
    try{
      const info:Informe=await this.app.api(this.ruta);
      if(actual===this.secuencia)this.comprobarRevision(info,revision);
    }catch{
      // Si falló la conexión, conservar los datos editados y el mensaje de la operación.
    }
  }
  private presentar(informe?:Informe){
    this.informe=informe;
    this.tramos=(informe?.lectura?.tramos??[]).map(t=>({
      desde:t.desde,hasta:t.hasta,tipo:t.tipo||'PENDIENTE',soporte:t.soporte||'',cotejado:t.cotejado===true
    }));
    this.hito=informe?.lectura?.hito||'';
    this.primero=0;
    this.cambios=false;
    this.aviso=this.errorClasificacion='';
  }
  private marcar(cambios:boolean){
    this.cambios=cambios;
    this.edicion.emit(cambios);
    this.app.changes(cambios||this.cambiosSoporte);
  }
  modificar(){
    this.aviso=this.errorClasificacion='';
    if(!this.cambios)this.marcar(true);
  }
  descartar(){
    if(this.ocupado||!confirm('¿Descartar los ajustes a los períodos y volver a la última clasificación guardada?'))return;
    this.presentar(this.informe);
    this.marcar(false);
  }
  mostrarFaltante(){
    this.primero=Math.max(0,Math.floor(this.faltaSoporte/this.porPagina)*this.porPagina);
  }
  usar(lectura:Lectura){
    if(!this.editable||!this.permiteConstancia||this.ocupado||this.cambios||this.app.cargando)return;
    if(!confirm('¿Copiar la propuesta de formación y experiencia al formulario de la constancia? Se reemplazarán ambos textos. Revise la información antes de firmar.'))return;
    this.verificado.emit(lectura);
    this.aviso='Textos copiados al formulario de la constancia. Revise los soportes antes de firmar.';
  }
  async guardar(){
    const l=this.informe?.lectura;
    if(!l||!this.editable||this.ocupado||this.app.cargando||!this.cambios||this.hitoPosterior||this.faltaSoporte>=0)return;
    const revision=this.ficha.revision;
    const envio={revision,id:l.id,secuencia:l.secuencia??0,hito:this.profesional?this.hito||'':'',
      tramos:this.tramos.map(t=>({...t,soporte:t.soporte.trim()}))};
    const actual=++this.secuencia;
    this.estado='clasificando';
    this.errorClasificacion=this.aviso='';
    try{
      const resultado:Informe=await this.app.api(this.ruta+'/clasificacion',envio);
      if(actual!==this.secuencia)return;
      if(!resultado?.lectura?.actual||resultado.lectura.id!==l.id){
        this.desactualizado=true;
        this.desfase.emit(true);
        this.errorClasificacion='La consulta ya no está vigente. Actualice el expediente y revise la última lectura.';
        return;
      }
      if(!this.comprobarRevision(resultado,revision,true))return;
      this.presentar(resultado);
      this.marcar(false);
      this.aviso='Clasificación registrada. Revise el cómputo de cada requisito y complete la constancia de Talento Humano.';
    }catch{
      await this.comprobarConflicto(actual,revision);
      if(actual===this.secuencia)this.errorClasificacion=this.desactualizado?'Se conservan sus ajustes en pantalla para que pueda revisarlos antes de actualizar.':'No se pudo guardar la clasificación. Revise la fecha, el tipo y los soportes de cada período.';
    }finally{if(actual===this.secuencia)this.estado='inactivo'}
  }
  ngDoCheck(){
    const clave=this.app?.yo?.rol==='TH'&&this.ficha?.id
      ?[this.app.y,this.ficha.id,this.ficha.revision].join('/'):'';
    if(this.referencia===clave)return;
    this.secuencia++;
    this.retirar?.();
    this.referencia=clave;
    this.desactualizado=false;
    this.presentar();
    this.error='';
    if(clave)void this.cargar();
  }
  ngOnDestroy(){
    this.secuencia++;
    this.retirar?.();
    this.informe=undefined;
  }
  async cargar(){
    if(!this.referencia)return;
    const actual=++this.secuencia;
    const revision=this.ficha.revision;
    this.estado='inicio';
    this.error='';
    try{
      const info:Informe=await this.app.api(this.ruta);
      if(this.secuencia===actual&&this.comprobarRevision(info,revision))this.presentar(info);
    }catch{
      if(this.secuencia===actual)this.error='No se pudo consultar la disponibilidad de SIGEP II. Verifique la sesión y vuelva a intentarlo.';
    }finally{if(this.secuencia===actual)this.estado='inactivo'}
  }
  private disponible(){
    return !this.desactualizado&&!this.cambios&&!this.cambiosSoporte&&!this.app.cargando&&this.informe?.disponible&&this.app.yo?.rol==='TH';
  }
  cancelarVinculo(){
    if(this.estado!=='vinculando')return;
    this.retirar?.();
    this.secuencia++;
    this.estado='inactivo';
  }
  async consultar(alHabilitar=false){
    if(this.ocupado||!this.disponible())return;
    const accion=alHabilitar?'Autorizar una única consulta automática durante los próximos cinco minutos al habilitar SIGEP II':'Consultar ahora en SIGEP II';
    if(!confirm('¿'+accion+' para el contrato '+this.ficha.contrato+'? La extensión buscará la hoja de vida con su sesión institucional. Talento Humano deberá cotejar los soportes.'))return;
    this.error='';
    if(!alHabilitar)return this.iniciarConsulta();
    const actual=++this.secuencia, revision=this.ficha.revision, referencia=this.referencia;
    this.estado='vinculando';
    const origen=window.location.origin, solicitud=crypto.randomUUID();
    const hasta=Date.now()+300000;
    let responde=false;
    const recibir=(e:MessageEvent)=>{
      if(e.source!==window||e.origin!==origen||e.data?.tipo!=='CNSC_ESTADO_SIGEP'||e.data.id!==solicitud||this.secuencia!==actual)return;
      responde=true;
      if(e.data.lista!==true)return;
      this.cancelarVinculo();
      if(Date.now()>=hasta||this.referencia!==referencia||this.ficha.revision!==revision||!this.disponible()){
        this.error='Cambió el expediente o venció el permiso. Compruebe el documento antes de autorizar otra consulta.';
        return;
      }
      void this.iniciarConsulta();
    };
    const probar=()=>{
      if(actual!==this.secuencia)return;
      if(Date.now()>=hasta){this.cancelarVinculo();this.error='Terminó la espera. Vuelva a autorizar la consulta.';return}
      window.postMessage({tipo:'CNSC_COMPROBAR_SIGEP',id:solicitud},origen);
    };
    const intervalo=window.setInterval(probar,3000);
    const comprobar=window.setTimeout(()=>{
      if(!responde&&this.secuencia===actual){
        this.cancelarVinculo();this.error='La extensión de SIGEP II no respondió. Verifique con DTIC la instalación de la versión 0.16.0 y recargue el Gestor.';
      }
    },12000);
    const cortar=window.setTimeout(()=>{
      if(this.secuencia===actual){this.cancelarVinculo();this.error='Terminó la espera. Vuelva a autorizar la consulta.'}
    },300000);
    this.retirar=()=>{
      window.clearInterval(intervalo);window.clearTimeout(cortar);window.clearTimeout(comprobar);
      window.removeEventListener('message',recibir);this.retirar=undefined;
    };
    window.addEventListener('message',recibir);
    probar();
  }
  private async iniciarConsulta(){
    const actual=++this.secuencia;
    const revision=this.ficha.revision;
    this.estado='consultando';
    this.error='';
    try{
      const solicitud=await this.app.api(this.ruta+'/consulta',{revision});
      if(actual!==this.secuencia)return;
      if(typeof solicitud?.id!=='string'||!solicitud.id||typeof solicitud.documento!=='string'||!solicitud.documento.trim())
        throw new Error();
      this.enviar(solicitud.id,solicitud.documento,revision,actual);
    }catch{
      await this.comprobarConflicto(actual,revision);
      if(actual!==this.secuencia)return;
      this.retirar?.();
      this.error='No se pudo iniciar la consulta. Actualice el expediente y compruebe que su sesión siga activa.';
      this.estado='inactivo';
    }
  }
  private enviar(id:string,documento:string,revision:string,actual:number){
    this.estado='esperando';
    const origen=window.location.origin;
    const recibir=(evento:MessageEvent)=>{
      if(actual!==this.secuencia||evento.source!==window||evento.origin!==origen)return;
      const datos=evento.data;
      if(datos?.tipo!=='CNSC_RESULTADO_SIGEP'||datos.id!==id)return;
      this.retirar?.();
      const {nombre,origen:portal,formacion,experiencia}=datos.lectura??{};
      if(datos.error||datos.lectura?.documento!==documento||
         typeof nombre!=='string'||!nombre.trim()||typeof portal!=='string'||!portal||
         !Array.isArray(formacion)||!Array.isArray(experiencia)||
         !(formacion.length||experiencia.length)||
         ![...formacion,...experiencia].every(fila=>typeof fila==='string'&&fila.trim())){
        this.estado='inactivo';
        this.error='No se obtuvo una lectura válida. Vuelva a Gestionar hoja de vida, compruebe la sesión y habilite la pestaña otra vez.';
        return;
      }
      void this.registrar(id,revision,{documento,nombre,origen:portal,formacion,experiencia},actual);
    };
    const reloj=window.setTimeout(()=>{
      this.retirar?.();
      if(actual!==this.secuencia)return;
      this.estado='inactivo';
      this.error='La extensión no respondió en 55 segundos. Verifique su instalación y mantenga abierta la pestaña de SIGEP II.';
    },55000);
    this.retirar=()=>{
      window.removeEventListener('message',recibir);
      window.clearTimeout(reloj);
      this.retirar=undefined;
    };
    window.addEventListener('message',recibir);
    window.postMessage({tipo:'CNSC_CONSULTAR_SIGEP',id,documento},origen);
  }
  private async registrar(id:string,revision:string,lectura:unknown,actual:number){
    this.estado='registrando';
    try{
      const resultado:Informe=await this.app.api(this.ruta+'/resultado',{id,revision,lectura});
      if(this.secuencia!==actual||!this.comprobarRevision(resultado,revision,true))return;
      this.presentar(resultado);
      if(resultado?.disponible&&resultado.lectura?.actual){
        if(!this.permiteConstancia)return;
        if(!this.cambiosSoporte)this.verificado.emit(resultado.lectura);
        else this.aviso='Se conservó el texto del formulario. Puede usar la propuesta una vez revisada.';
      }else{
        this.error='La lectura no está vigente para esta versión del expediente. Revise la información antes de continuar.';
      }
    }catch{
      await this.comprobarConflicto(actual,revision);
      if(this.secuencia===actual)this.error='El gestor no pudo registrar la lectura. Actualice el expediente y verifique los soportes de SIGEP II.';
    }finally{if(this.secuencia===actual)this.estado='inactivo'}
  }
}

import {Sigep} from './sigep';
import {Controles, type ControlPrevio} from './controles';
import {Carpeta} from './carpeta';
import {CommonModule} from '@angular/common';
import {Component,DoCheck,HostListener,Input,OnDestroy} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

interface Contrato {
  id:number;
  contrato:string;
  area:string;
  estado:string;
  nombre:string;
  usuario:string;
  asignado:boolean;
  certificado:boolean;
}
interface Soporte {
  codigo:string;
  titulo:string;
  rol:string;
  fuente:string;
  condicional:boolean;
  opcional:boolean;
  estado:string;
  nota:string;
  autor:string;
  version:number;
  archivo:boolean;
  estudio?:boolean;
  subir:boolean;
  revisar:boolean;
  excluir:boolean;
  firmaCandidato:boolean;
  firmaFija:boolean;
  firmaVerificada:boolean;
  configurarFirma:boolean;
  tipoFirma?:string;
  modelo?:boolean;
  subirModelo?:boolean;
  observar:boolean;
  retirar:boolean;
  adicional?:boolean;
  motivo?:string;
  indicacion?:string;
  solicitada?:string;
  historial?:{version:number,autor:string,instante:string,respuesta:string,
    controles:{accion:string,nota:string,motivo:string,autor:string,instante:string}[]}[];
}
interface Certificado {
  firmante?:string;
  fundamento?:string;
  fecha?:string;
  jefe?:string;
  perfil?:string;
  experienciaRequerida?:string;
  equivalencia?:string;
  formacion?:string;
  experienciaAcreditada?:string;
  planta?:string;
  reviso?:string;
  elaboro?:string;
  cumple?:boolean;
  cotejo?:boolean;
  diferenciaVrm?:boolean;
}
type Vista='documentos'|'cuenta'|'certificado'|'controles';
export interface Expediente extends Contrato {
  controles?:ControlPrevio;
  documento:string;
  objeto:string;
  perfil:string;
  revision:string;
  items:Soporte[];
  solicitar:boolean;
  retiradas?:{titulo:string,instante:string,nota:string,autor:string}[];
  pendientes:string[];
  justificacionVrm?:string;
  datos:Certificado;
  listo:boolean;
}
const solicitudVacia=()=>({titulo:'',indicacion:'',firmaCandidato:false});
const cuentaVacia=()=>({usuario:'',nombre:'',documento:'',clave:''});
const normalizar=(s:string)=>s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();

@Component({
  selector:'app-soportes',standalone:true,imports:[CommonModule,FormsModule,TableModule,Carpeta,Sigep,Controles],
  templateUrl:'./soportes.html',styleUrl:'./soportes.css'
})
export class Soportes implements DoCheck,OnDestroy {
  @Input() app:any;
  private contexto:any;
  private activo=true;
  filas?:Contrato[];
  ficha?:Expediente;
  seleccionado?:Soporte;
  cuenta=cuentaVacia();
  datos:Certificado={};
  archivo:File|null=null;
  modelo:File|null=null;
  nota='';
  motivo='';
  respuesta='';
  retiro='';
  pidiendo=false;
  solicitud=solicitudVacia();
  readonly modelosSolicitud=[
    {titulo:'Concepto de aptitud ocupacional',indicacion:'Adjunte únicamente el concepto vigente de aptitud ocupacional. Omita la historia clínica, los diagnósticos y los resultados de exámenes.'},
    {titulo:'Certificación de experiencia',indicacion:'Aporte la certificación que indique el contrato, las fechas y las actividades realizadas.'}
  ];
  readonly motivos=['Documento vencido','La certificación no corresponde','Falta la firma','Documento incompleto','PDF ilegible','Otro motivo'];
  readonly grupos=[
    {estado:'OBSERVADO',titulo:'Por corregir',icono:'pi-exclamation-circle'},
    {estado:'PENDIENTE',titulo:'Por enviar',icono:'pi-upload'},
    {estado:'CARGADO',titulo:'En revisión',icono:'pi-clock'},
    {estado:'VALIDADO',titulo:'Validados',icono:'pi-check-circle'}
  ];
  firmante=false;
  tipoFirma='';
  insumos:Record<string,string>={};
  firmaVerificada=false;
  buscar='';
  filtro='';
  area='';
  vista:Vista='documentos';
  cambios=false;
  edicionSigep=false;
  sigepDesactualizado=false;
  readonly estados:Record<string,string>={
    PENDIENTE:'Pendiente', CARGADO:'Cargado', OBSERVADO:'Con observaciones',
    VALIDADO:'Validado', NO_APLICA:'No aplica', PREPARADO:'Preparado'
  };
  readonly estudios:Record<string,string>={
    BORRADOR:'Borrador', EN_REVISION:'En revisión', DEVUELTO:'Con observaciones', REVISADO:'Visto bueno'
  };
  readonly firmas:Record<string,string>={
    MANUSCRITA:'Manuscrita escaneada', ELECTRONICA:'Electrónica', DIGITAL:'Digital'
  };
  get candidato(){return this.app.yo?.rol==='CANDIDATO'}
  get vistaControles(){return !!this.ficha?.controles&&(this.app.enlace||this.app.juridico||this.sg)}
  get sg(){return this.app.yo?.rol==='SG'}
  get ruta(){return '/'+this.app.y+'/soportes'}
  get url(){return '/api'+this.ruta}
  get certificadoUrl(){
    return this.url+'/'+this.ficha?.id+'/certificado?revision='+encodeURIComponent(this.ficha?.revision||'');
  }
  get visibles(){
    const q=normalizar(this.buscar.trim());
    return (this.filas||[]).filter(r=>
      (!this.area||r.area===this.area)&&(!q||normalizar([r.contrato,r.nombre,this.app.area(r.area)].join(' ')).includes(q)));
  }
  get documentos(){
    const lista=(this.ficha?.items||[]).filter(i=>!this.filtro||this.coincide(i,this.filtro));
    if(!this.candidato)return lista;
    const orden=(i:Soporte)=>i.estado==='OBSERVADO'?0:i.estado==='PENDIENTE'?(i.adicional?1:i.opcional?5:2):i.estado==='CARGADO'?3:4;
    return lista.sort((a,b)=>orden(a)-orden(b));
  }
  coincide(i:Soporte,estado:string){
    return i.estado===estado&&!(this.candidato&&estado==='PENDIENTE'&&i.opcional);
  }
  cantidad(estado:string){return this.ficha?.items.filter(i=>this.coincide(i,estado)).length||0}
  estadoVisible(i:Soporte){
    if(this.candidato){
      if(i.estado==='PENDIENTE')return i.opcional?'Opcional':'Por enviar';
      if(i.estado==='CARGADO')return 'En revisión';
      if(i.estado==='OBSERVADO')return 'Por corregir';
    }
    return this.estados[i.estado]||i.estado;
  }
  numeroVersion(i:Soporte,version:number){
    const posicion=i.historial?.findIndex(h=>h.version===version)??-1;
    return posicion<0?version:posicion+1;
  }
  observaciones(i:Soporte){
    return i.historial?.find(h=>h.version===i.version)?.controles.filter(c=>c.accion==='OBSERVADO')||[];
  }
  corregido(i:Soporte){return i.historial?.some(h=>h.controles.some(c=>c.accion==='OBSERVADO'&&i.version>h.version))}
  respuestaActual(i:Soporte){return i.historial?.find(h=>h.version===i.version)?.respuesta}
  abrirSolicitud(){
    if(!this.ficha?.solicitar||!this.app.descartar())return;
    this.limpiar();
    this.pidiendo=true;
    this.app.changesOff();
  }
  llenarSolicitud(valor:string){
    this.solicitud={...solicitudVacia(),...this.modelosSolicitud.find(s=>s.titulo===valor)};
    this.cambiar(!!valor);
  }
  cancelarSolicitud(f:Expediente){
    if(this.app.descartar())this.mostrar(f,'documentos');
  }
  solicitar(f:Expediente){
    if(!f.solicitar||!this.solicitud.titulo.trim()||!this.solicitud.indicacion.trim())return;
    const envio={revision:f.revision,...this.solicitud};
    this.app.ejecutar(async()=>{
      const r:Expediente=await this.app.api(this.ruta+'/'+f.id+'/solicitudes',envio);
      const nuevo=r.items.find(i=>i.adicional&&!f.items.some(j=>j.codigo===i.codigo));
      this.filtro='';
      this.mostrar(r,'documentos',nuevo?.codigo);
      this.app.aviso('Solicitud publicada en Mis documentos.');
    });
  }
  retirar(f:Expediente,i:Soporte){
    if(!i.retirar||!this.retiro.trim()||!confirm('¿Retirar la solicitud de '+i.titulo+'? Quedará registrada la razón del retiro.'))return;
    const envio={revision:f.revision,nota:this.retiro.trim()};
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.ruta+'/'+f.id+'/retirar/'+encodeURIComponent(i.codigo),envio);
      this.filtro='';
      this.mostrar(r,'documentos');
      this.app.aviso('Solicitud retirada.');
    });
  }
  get actual(){return this.seleccionado?[this.seleccionado]:[]}
  get recibidos(){return this.ficha?.items.filter(i=>i.archivo).length||0}
  get observados(){return this.ficha?.items.filter(i=>i.estado==='OBSERVADO').length||0}
  get porAportar(){
    return this.ficha?.items.filter(i=>i.subir&&!i.archivo&&!i.opcional&&i.estado!=='NO_APLICA').length||0;
  }
  get codigoCertificado(){return this.ficha?.items.find(i=>Number(i.codigo)===9)?.codigo||'09'}
  get faltaCuenta(){
    return !this.cuenta.usuario.trim()||!this.cuenta.nombre.trim()||!this.cuenta.documento.trim()||this.cuenta.clave.length<12;
  }
  get requiereFirma(){
    return ['04','TH_SIGEP'].includes(this.seleccionado?.codigo||'')||!!this.seleccionado?.firmaCandidato || (this.sg&&Number(this.seleccionado?.codigo)===9);
  }
  get faltaFirma(){
    return this.requiereFirma&&(!this.firmante||!!this.seleccionado?.firmaCandidato&&!this.tipoFirma);
  }
  ngDoCheck(){
    if(!this.app.ctx||this.app.cargando||this.contexto===this.app.ctx)return;
    this.contexto=this.app.ctx;
    this.filas=undefined;
    this.ficha=undefined;
    this.buscar=this.area=this.filtro='';
    this.limpiar();
    queueMicrotask(()=>{if(this.activo)this.listar(true)});
  }
  ngOnDestroy(){this.activo=false;this.limpiar()}
  @HostListener('window:beforeunload',['$event'])
  advertir(ev:BeforeUnloadEvent){
    if(this.cambios||this.edicionSigep){ev.preventDefault();ev.returnValue=true}
  }
  private limpiar(){
    this.edicionSigep=false;this.sigepDesactualizado=false;this.insumos={};this.cuenta=cuentaVacia();
    this.archivo=null;
    this.modelo=null;
    this.firmaVerificada=false;
    this.firmante=false;
    this.tipoFirma='';
    this.nota=this.motivo=this.respuesta=this.retiro='';
    this.pidiendo=false;
    this.solicitud=solicitudVacia();
    this.datos={};
    this.seleccionado=undefined;
    this.cambios=false;
  }
  cambiar(hay=true){
    this.cambios=hay;
    this.app.changes(hay||this.edicionSigep);
  }
  listar(inicial=false){
    this.app.ejecutar(async()=>{
      const filas:Contrato[]=(await this.app.api(this.ruta)).filas;
      if(!this.activo)return;
      this.filas=filas;
      if(inicial&&this.candidato&&filas.length===1)this.mostrar(await this.app.api(this.ruta+'/'+filas[0].id),'documentos');
    });
  }
  abrir(r:Contrato){
    this.app.ejecutar(async()=>{
      const f:Expediente=await this.app.api(this.ruta+'/'+r.id);
      this.filtro='';
      this.mostrar(f,this.app.enlace&&!f.asignado?'cuenta':'documentos');
      window.scrollTo({top:0});
    });
  }
  volver(){
    if(!this.app.descartar())return;
    this.limpiar();
    this.ficha=undefined;
    this.app.changesOff();
    this.listar();
    window.scrollTo({top:0});
  }
  private mostrar(f:Expediente,vista:Vista,codigo?:string){
    if(!this.activo)return;
    this.limpiar();
    this.ficha=f;
    this.vista=vista;
    this.datos={perfil:f.perfil,planta:'',...f.datos};
    if(vista==='documentos'){
      const items=this.documentos;
      this.seleccionado=items.find(i=>i.codigo===codigo)
        ||items.find(i=>i.estado==='OBSERVADO'&&i.subir)
        ||items.find(i=>i.revisar&&i.estado==='CARGADO')
        ||items.find(i=>i.subir&&!i.archivo&&!i.opcional&&i.estado!=='NO_APLICA')
        ||items[0];
    }
    this.app.changesOff();
    this.app.error='';
  }
  ir(vista:Vista,codigo?:string){
    if(!this.ficha||this.app.cargando)return;
    if(vista===this.vista&&(!codigo||codigo===this.seleccionado?.codigo))return;
    if(!this.app.descartar())return;
    this.filtro='';
    this.mostrar(this.ficha,vista,codigo);
  }
  actualizarControles(r:Expediente){
    if(this.ficha?.id===r.id)this.mostrar(r,'controles');
  }
  filtrar(estado:string){
    if(!this.ficha||!this.app.descartar())return;
    this.filtro=estado;
    this.mostrar(this.ficha,'documentos');
  }
  seleccionar(i:Soporte){
    if(!this.ficha||this.app.cargando)return;
    if(i!==this.seleccionado){
      if(!this.app.descartar())return;
      this.mostrar(this.ficha,'documentos',i.codigo);
    }
    if(this.candidato&&window.matchMedia('(max-width:720px)').matches){
      requestAnimationFrame(()=>document.getElementById('detalle-soporte')?.focus());
    }
  }
  asignar(f:Expediente){
    if(this.faltaCuenta)return;
    if(f.asignado&&!confirm('¿Reemplazar al candidato de '+f.contrato+'? Se abrirá un expediente nuevo y se conservará el expediente anterior.'))return;
    const solicitud={revision:f.revision,...this.cuenta};
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.ruta+'/'+f.id+'/candidato',solicitud);
      this.filtro='';
      this.mostrar(r,'documentos');
      this.app.aviso('Cuenta vinculada a este contrato. Entregue el acceso por un canal privado.');
    });
  }
  elegir(ev:Event,modelo=false){
    const input=ev.target as HTMLInputElement;
    const archivo=input.files?.[0];
    this.app.error='';
    if(archivo&&(!/\.pdf$/i.test(archivo.name)||archivo.size>15*1024*1024||!archivo.size)){
      this.app.error='Seleccione un PDF de hasta 15 MB.';
      input.value='';
    }
    const valido=(!this.app.error && archivo)||null;
    if(modelo)this.modelo=valido;
    else{
      this.archivo=valido;
      this.tipoFirma='';
      this.firmante=false;
    }
    this.cambiar(Object.values(this.insumos).some(x=>!!x.trim())||!!this.archivo||!!this.modelo||!!this.nota.trim()||!!this.motivo||!!this.respuesta.trim()||!!this.retiro.trim()||this.firmaVerificada);
  }
  aplicarVrm(lectura:any){
    if(this.app.yo?.rol!=='TH'||!lectura.actual)return;
    this.insumos['formacion']=lectura.formacion;
    this.insumos['experienciaAcreditada']=lectura.experienciaAcreditada;
    this.cambiar(true);
  }
  rutaArchivo(f:Expediente,i:Soporte){
    return this.ruta+'/'+f.id+'/archivo/'+encodeURIComponent(i.codigo);
  }
  cargar(f:Expediente,i:Soporte,input:HTMLInputElement){
    if(!this.archivo||!i.subir||this.nota.trim()||this.faltaFirma)return;
    if(i.codigo==='TH_SIGEP'&&this.sigepDesactualizado){this.app.error='Abra de nuevo el expediente para cargar la constancia.';return}
    if(i.codigo==='TH_SIGEP'&&this.edicionSigep){this.app.error='Guarde o descarte la clasificación de períodos antes de adjuntar la constancia.';return}
    if(i.archivo&&!confirm('¿Cargar una versión nueva de '+i.titulo+' para '+f.contrato+'? Se conservará la anterior.'))return;
    const envio=new FormData();
    envio.set('archivo',this.archivo); for(const [k,v] of Object.entries(this.insumos))envio.set(k,v);
    envio.set('revision',f.revision);
    if(i.estado==='OBSERVADO'&&this.respuesta.trim())envio.set('respuesta',this.respuesta.trim());
    if(this.requiereFirma)envio.set('firmante','true');
    if(i.firmaCandidato)envio.set('tipoFirma',this.tipoFirma);
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.rutaArchivo(f,i),envio);
      this.filtro='';
      this.mostrar(r,'documentos',i.codigo);
      input.value='';
      this.app.aviso(this.candidato?(i.estado==='OBSERVADO'?'Corrección enviada. El nuevo PDF está en revisión.':'PDF enviado para revisión.'):'PDF registrado en '+f.contrato+' · '+i.titulo+'.');
    });
  }
  firma(f:Expediente,i:Soporte){
    if(!i.configurarFirma||i.firmaFija||i.archivo||this.cambios)return;
    this.app.ejecutar(async()=>{
      const envio={revision:f.revision,exige:!i.firmaCandidato};
      const r=await this.app.api(this.ruta+'/'+f.id+'/firma/'+encodeURIComponent(i.codigo),envio);
      this.filtro='';
      this.mostrar(r,'documentos',i.codigo);
      this.app.aviso('Requisito de firma actualizado.');
    });
  }
  rutaModelo(f:Expediente,i:Soporte){
    return this.ruta+'/'+f.id+'/modelo/'+encodeURIComponent(i.codigo);
  }
  cargarModelo(f:Expediente,i:Soporte,input:HTMLInputElement){
    if(!this.modelo||!this.app.enlace)return;
    if(!confirm('¿Compartir este modelo en blanco con el candidato de '+f.contrato+'? Verifique que no contenga datos personales.'))return;
    const envio=new FormData();
    envio.set('archivo',this.modelo);
    envio.set('revision',f.revision);
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.rutaModelo(f,i),envio);
      this.filtro='';
      this.mostrar(r,'documentos',i.codigo);
      input.value='';
      this.app.aviso('Modelo en blanco disponible para el candidato.');
    });
  }
  control(f:Expediente,i:Soporte,accion:'VALIDADO'|'OBSERVADO'|'NO_APLICA'){
    if(this.archivo||this.modelo||(accion!=='VALIDADO'&&!this.nota.trim()))return;
    if(accion==='VALIDADO'&&i.firmaCandidato&&!this.firmaVerificada)return;
    const envio={revision:f.revision,version:i.version,accion,motivo:accion==='OBSERVADO'?this.motivo:'',nota:this.nota.trim(),firmaVerificada:this.firmaVerificada};
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.ruta+'/'+f.id+'/control/'+encodeURIComponent(i.codigo),envio);
      this.filtro='';
      this.mostrar(r,'documentos',i.codigo);
      this.app.aviso('Control registrado · '+this.estados[accion]+'.');
    });
  }
  guardarCertificado(f:Expediente){
    if(!this.sg||!f.asignado)return;
    const envio={revision:f.revision,datos:this.datos};
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.ruta+'/'+f.id+'/certificado',envio);
      this.mostrar(r,'certificado');
      this.app.aviso('Datos de la certificación guardados.');
    });
  }
}

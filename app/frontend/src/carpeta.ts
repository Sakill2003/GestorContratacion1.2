import {CommonModule} from '@angular/common';
import {Component,DoCheck,HostListener,Input,OnDestroy} from '@angular/core';
import {FormsModule} from '@angular/forms';

interface Documento {
  codigo:string;
  titulo:string;
  autor:string;
  estado:string;
  version:number;
  nota:string;
  archivo?:string;
  sha256?:string;
  tipoFirma?:string;
  firmaVerificada:boolean;
}
interface Indice {
  sello:string;
  revisionEstudio:number;
  documentos:Documento[];
}
interface Registro {
  id:number;
  accion:'DESCARGA'|'SECOP';
  sello:string;
  proceso:string;
  url:string;
  autor:string;
  instante:string;
  motivo:string;
}
interface VistaCarpeta extends Indice {
  noAplican:number;
  registro:number;
  historial:Registro[];
  duplicado:boolean;
  lista:boolean;
  pendientes:string[];
  cantidad:number;
  proceso:string;
  url:string;
  actual:boolean;
  autor:string;
  instante:string;
}
const dominios=['community.secop.gov.co','www.secop.gov.co','operaciones.colombiacompra.gov.co'];

@Component({
  selector:'app-carpeta',standalone:true,imports:[CommonModule,FormsModule],
  templateUrl:'./carpeta.html',
  styles:[`
   :host{display:block;min-width:0;overflow-wrap:anywhere}
   summary span{margin-left:8px}
   .estado{display:flex;flex-wrap:wrap;align-items:center;gap:8px;justify-content:space-between}
   .indice,.eventos{margin:14px 0 0;padding:0;list-style:none}
   .indice li,.eventos>li{padding:10px 0;border-bottom:1px solid var(--border)}
   .indice small,.eventos small{display:block;margin:4px 0}
   .sello{font:12px/1.45 monospace;overflow-wrap:anywhere}
   .detalle{margin-top:12px;padding:10px 14px;background:#f5f8fb;border-radius:8px}
   .texto{white-space:pre-line}
   .consulta{margin:8px 0 0}
   details details summary{cursor:pointer;color:var(--navy)}
   .pill.listo{color:#075344;background:#d5f3e8}
   .linea{border-top:1px solid var(--border);padding-top:16px;margin-top:16px}
   .descarga{display:inline-flex;align-items:center;gap:8px;background:#00675d;color:white;border-radius:8px;padding:10px 15px;font-size:.93rem;font-weight:600;text-decoration:none}
   .descarga:hover{background:#00534a}
   .descarga:focus-visible{outline:3px solid #118175;outline-offset:3px}
   dialog{width:min(510px,92vw);padding:24px;color:var(--navy);border:0;border-radius:14px;box-shadow:0 12px 60px #102d4733}
   dialog::backdrop{background:#102d4770}
   dialog label{margin-top:16px}
   dialog .actions{margin-top:22px;justify-content:flex-end}
   .aviso-local{color:#8f2a29;background:#fff1f0;border-radius:8px;padding:12px}
  `]
})
export class Carpeta implements DoCheck,OnDestroy {
  @Input() app:any;
  @Input() ficha:any;
  private revision='';
  private secuencia=0;
  private selloEdicion='';
  private registroEdicion=0;
  private secuenciaIndice=0;
  seleccionado=0;
  indice?:Indice;
  errorIndice='';
  motivo='';
  private inicialProceso='';
  private inicialUrl='';
  private modal?:HTMLDialogElement;
  vista?:VistaCarpeta;
  proceso='';
  url='';
  cargando=false;
  guardando=false;
  error='';
  errorEdicion='';
  get ruta(){return '/'+this.app.y+'/soportes/'+this.ficha.id+'/carpeta'}
  get descarga(){return '/api'+this.ruta+'/zip?sello='+encodeURIComponent(this.vista?.sello||'')}
  get mismaReferencia(){
    return this.proceso.trim().replace(/\s+/g,' ')===this.inicialProceso.trim()&&this.url.trim()===this.inicialUrl.trim();
  }
  get modificada(){return !this.mismaReferencia||!!this.motivo.trim()}
  get desactualizada(){return !this.vista?.lista||this.selloEdicion!==this.vista.sello||this.registroEdicion!==this.vista.registro}
  ngDoCheck(){
    if(!this.ficha?.id||!['OAJ','JEFEOAJ'].includes(this.app?.yo?.rol))return;
    const clave=[this.app.y,this.ficha.id,this.ficha.revision,this.ficha.controles?.revision].join('/');
    if(clave===this.revision)return;
    this.revision=clave;
    this.vista=undefined;
    void this.consultar();
  }
  ngOnDestroy(){this.secuencia++;this.secuenciaIndice++;this.modal?.close()}
  @HostListener('window:beforeunload',['$event'])
  advertir(ev:BeforeUnloadEvent){
    if(this.modal?.open&&(this.modificada||this.guardando)){ev.preventDefault();ev.returnValue=true}
  }
  async consultarIndice(r:Registro){
    const n=++this.secuenciaIndice;
    this.errorIndice='';
    this.indice=undefined;
    this.seleccionado=this.seleccionado===r.id?0:r.id;
    if(!this.seleccionado)return;
    try{
      const datos=await this.app.api(this.ruta+'/historial/'+r.id);
      if(n===this.secuenciaIndice)this.indice=datos;
    }catch(e:any){
      if(n===this.secuenciaIndice)this.errorIndice=e.message||'No se pudo consultar el índice.';
    }
  }
  async consultar(){
    this.secuenciaIndice++;
    this.seleccionado=0;
    this.indice=undefined;
    const actual=++this.secuencia;
    this.cargando=true;
    this.error='';
    try{
      const v=await this.app.api(this.ruta);
      if(actual===this.secuencia)this.vista=v;
    }catch(e:any){
      if(actual===this.secuencia){
        this.vista=undefined;
        this.error=e.message||'No se pudo consultar la carpeta.';
      }
    }finally{if(actual===this.secuencia)this.cargando=false}
  }
  oficial(url:string){
    try{
      const u=new URL(url);
      return u.protocol==='https:'&&!u.username&&!u.password&&!u.port&&dominios.includes(u.hostname)&&u.pathname!=='/';
    }catch{return false}
  }
  confirmar(e:Event){
    if(!this.vista?.lista||this.cargando||!confirm('El ZIP de '+this.ficha.contrato+' contiene datos personales. Consérvelo en un lugar restringido y seleccione qué documentos pueden publicarse. ¿Descargar la carpeta interna?'))e.preventDefault();
  }
  abrir(modal:HTMLDialogElement,v:VistaCarpeta){
    if(!v.lista||this.app.yo.rol!=='OAJ')return;
    this.modal=modal;
    this.errorEdicion='';
    this.selloEdicion=v.sello;
    this.registroEdicion=v.registro;
    this.motivo='';
    this.proceso=this.inicialProceso=v.proceso||'';
    this.url=this.inicialUrl=v.url||'';
    modal.showModal();
  }
  cancelar(){
    if(this.guardando)return;
    if(this.modificada&&!confirm('¿Descartar los cambios del registro de SECOP II?'))return;
    this.modal?.close();
  }
  async registrar(){
    if(this.guardando||this.desactualizada||(this.vista?.actual&&this.mismaReferencia)||!this.proceso.trim()||this.app.yo.rol!=='OAJ')return;
    const datos={sello:this.selloEdicion,registroAnterior:String(this.registroEdicion),
      proceso:this.proceso.trim(),url:this.url.trim(),motivo:this.motivo.trim()};
    if(datos.url&&!this.oficial(datos.url)){
      this.errorEdicion='Use el enlace HTTPS del proceso en uno de los dominios oficiales indicados.';
      return;
    }
    this.guardando=true;
    this.errorEdicion='';
    const actual=this.secuencia;
    try{
      const vista=await this.app.api(this.ruta+'/secop',datos);
      if(actual!==this.secuencia)return;
      this.vista=vista;
      this.modal?.close();
      this.app.aviso(vista.duplicado?'Esta referencia ya estaba registrada para la misma versión.':
        'Referencia de SECOP II registrada para la versión de la carpeta consultada.');
    }catch(e:any){
      if(actual===this.secuencia)this.errorEdicion=e.message||'No se pudo registrar la referencia.';
    }finally{this.guardando=false}
  }
}

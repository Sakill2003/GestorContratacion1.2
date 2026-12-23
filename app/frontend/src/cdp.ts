import {CommonModule} from '@angular/common';
import {Component,DoCheck,HostListener,Input,OnDestroy} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

type Archivo='SOLICITUD'|'CDP';
interface Contrato {
  id:number;
  necesidad:number;
  contrato:string;
  area:string;
  dependencia:string;
  objeto:string;
  valor:number;
  estado:string;
  revision:number;
  gasto:'FUNCIONAMIENTO'|'INVERSION';
  desactualizado:boolean;
  acciones:string[];
  controlesPendientes?:string[];
  puedeEditar:boolean;
  puedeDescargar:boolean;
}
interface Partida {
  rubro:string;
  linea:string;
  uso:string;
  valor:number;
  futura:number;
  soporteVF:string;
  recursoFuturo:string;
  disponible:number;
  cupoFuturo:number;
}
interface Detalle extends Contrato {
  huellaPresupuesto:string;
  revisionEstudio:number;
  disponibleFutura:number;
  fecha:string;
  solicitante:string;
  cargo:string;
  objetivo:string;
  anexos:string;
  plazo:string;
  honorarios:string;
  proyecto:string;
  producto:string;
  convocatoria:string;
  observaciones:string;
  profesional:string;
  responsableOap:string;
  responsableDac:string;
  ordenador:string;
  viabilidad:string;
  total:number;
  distribucion:Partida[];
  historial:{revision:number,accion:string,autor:string,instante:string,nota:string}[];
  numeroCdp:string;
  fechaCdp:string;
  solicitudFirmada:boolean;
  cdpExpedido:boolean;
}
interface Bandeja {
  habilitado:boolean;
  alertas:string[];
  estado:string;
  filas:Contrato[];
}
const normalizar=(s:string)=>s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();
const servicios=[
  'Construcción','Distribución, alojamiento y transporte','Financieros, inmobiliarios y leasing',
  'Servicios a empresas y producción','Comunidad, sociales y personales','Viáticos'
];
const usos=(inversion:boolean)=>servicios.map((nombre,i)=>({
  codigo:inversion?'1.3.'+(i+5):'2.3.'+(i+1),nombre
}));

@Component({
  selector:'app-cdp',standalone:true,imports:[CommonModule,FormsModule,TableModule],
  templateUrl:'./cdp.html',styleUrl:'./cdp.css'
})
export class Cdp implements DoCheck,OnDestroy {
  @Input() app:any;
  private contexto:any;
  private activo=true;
  bandeja?:Bandeja;
  detalle?:Detalle;
  archivo:File|null=null;
  nota='';
  numeroCdp='';
  fechaCdp='';
  buscar='';
  estado='';
  area='';
  gasto='';
  editada=false;
  firmado=false;
  readonly estados:Record<string,string>={
    SIN_SOLICITUD:'Sin solicitud',BORRADOR:'Borrador',REVISION_OAJ:'Revisión jurídica',
    CONTROL:'Control presupuestal',PARA_FIRMA:'Para firma',RADICADA:'Radicada',
    EXPEDIDA:'CDP expedido',DEVUELTA:'Devuelta'
  };
  readonly eventos:Record<string,string>={
    GUARDAR:'Guardó el borrador',ENVIAR:'Envió a Jurídica',REVISAR:'Registró revisión jurídica',
    AVALAR:'Registró el control presupuestal',DEVOLVER:'Devolvió al área',
    SOLICITUD:'Registró la solicitud firmada',CDP:'Incorporó el CDP expedido'
  };
  readonly usoInversion=usos(true);
  readonly usoFuncionamiento=usos(false);
  get ruta(){return '/'+this.app.y+'/cdp'}
  get url(){return '/api'+this.ruta+'/'+this.detalle?.id}
  get inversion(){return this.detalle?.gasto==='INVERSION'}
  get control(){return this.inversion?'OAP · Inversión':'DAC · Funcionamiento'}
  get filas(){
    const q=normalizar(this.buscar.trim());
    return (this.bandeja?.filas||[]).filter(r=>
      (!this.estado||this.estado===r.estado)&&(!this.gasto||this.gasto===r.gasto)&&(!this.area||this.area===r.area)
      &&(!q||normalizar([r.contrato,r.necesidad,r.objeto,r.dependencia].join(' ')).includes(q)));
  }
  get corriente(){return this.detalle?.distribucion.reduce((a,d)=>a+Number(d.valor||0),0)||0}
  get futura(){return this.detalle?.distribucion.reduce((a,d)=>a+Number(d.futura||0),0)||0}
  get diferencia(){return (this.detalle?.total||0)-this.corriente-this.futura}
  get excesos(){return this.detalle?.distribucion.filter(d=>d.valor>d.disponible||d.futura>d.cupoFuturo).length||0}
  get retorno(){
    return this.detalle?.historial?.filter(h=>h.accion==='DEVOLVER').sort((a,b)=>b.revision-a.revision)[0]?.nota;
  }
  permite(accion:string){return !!this.detalle?.acciones?.includes(accion)}
  get tipoArchivo():Archivo|undefined{
    return this.permite('SOLICITUD')?'SOLICITUD':this.permite('CDP')?'CDP':undefined;
  }
  get cambios(){return this.editada||!!this.archivo||!!this.nota.trim()||!!this.numeroCdp.trim()||!!this.fechaCdp||this.firmado}
  ngDoCheck(){
    if(!this.app.ctx||this.app.cargando||this.contexto===this.app.ctx)return;
    this.contexto=this.app.ctx;
    this.bandeja=undefined;
    this.detalle=undefined;
    this.buscar=this.estado=this.area=this.gasto='';
    this.limpiar();
    queueMicrotask(()=>{if(this.activo)this.listar()});
  }
  ngOnDestroy(){this.activo=false;this.limpiar()}
  @HostListener('window:beforeunload',['$event'])
  advertir(ev:BeforeUnloadEvent){
    if(this.cambios){ev.preventDefault();ev.returnValue=true}
  }
  private limpiar(){
    this.nota=this.numeroCdp=this.fechaCdp='';
    this.archivo=null;
    this.firmado=this.editada=false;
  }
  cambiar(ficha=false){
    if(ficha)this.editada=true;
    this.app.changes(this.cambios);
  }
  private mostrar(r?:Detalle){
    if(!this.activo)return;
    this.limpiar();
    this.detalle=r;
    this.app.changesOff();
    this.app.error='';
    window.scrollTo({top:0});
  }
  listar(){
    this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.ruta)});
  }
  abrir(r:Contrato){
    this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.ruta+'/'+r.id)));
  }
  volver(){
    if(!this.app.descartar())return;
    this.mostrar();
    this.listar();
  }
  guardar(d:Detalle){
    if(!d.puedeEditar)return;
    if(d.desactualizado&&!confirm('Cambió un antecedente. ¿Guardar la solicitud con los datos revisados y reiniciar los controles?'))return;
    const {controlesPendientes,...editables}=d;
    const datos={...editables,distribucion:d.distribucion.map(r=>({
      ...r,valor:r.valor??0,futura:r.futura??0,
      soporteVF:r.futura?r.soporteVF:'',recursoFuturo:r.futura?r.recursoFuturo:''
    }))};
    this.app.ejecutar(async()=>{
      this.mostrar(await this.app.api(this.ruta+'/'+d.id,datos));
      this.app.aviso('Solicitud guardada. Verifique el formato antes de enviarlo.');
    });
  }
  accion(d:Detalle,accion:string){
    if(!this.permite(accion)||this.editada||this.archivo)return;
    const textos:Record<string,string>={
      ENVIAR:'Solicitud enviada a revisión jurídica.',REVISAR:'Revisión jurídica registrada.',
      AVALAR:'Control presupuestal registrado.',DEVOLVER:'Solicitud devuelta al área.'
    };
    this.app.ejecutar(async()=>{
      const datos={revision:d.revision,accion,nota:this.nota.trim()};
      this.mostrar(await this.app.api(this.ruta+'/'+d.id+'/accion',datos));
      this.app.aviso(textos[accion]);
    });
  }
  elegir(ev:Event){
    const input=ev.target as HTMLInputElement;
    const file=input.files?.[0];
    this.firmado=false;
    this.app.error='';
    if(file&&(!/\.pdf$/i.test(file.name)||!file.size||file.size>15*1024*1024)){
      this.app.error='Seleccione un archivo PDF de hasta 15 MB.';
      input.value='';
      this.archivo=null;
    }else this.archivo=file||null;
    this.cambiar();
  }
  incorporar(d:Detalle,tipo:Archivo,input:HTMLInputElement){
    if(!this.archivo||!this.permite(tipo)||!this.firmado)return;
    const envio=new FormData();
    envio.set('revision',String(d.revision));
    envio.set('tipo',tipo);
    envio.set('firmado',String(this.firmado));
    envio.set('archivo',this.archivo);
    if(tipo==='CDP'){
      envio.set('numeroCdp',this.numeroCdp.trim());
      envio.set('fechaCdp',this.fechaCdp);
    }
    this.app.ejecutar(async()=>{
      this.mostrar(await this.app.api(this.ruta+'/'+d.id+'/archivo',envio));
      input.value='';
      this.app.aviso(tipo==='CDP'?'CDP registrado en el expediente.':'Solicitud firmada registrada.');
    });
  }
}

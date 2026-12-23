import {CommonModule} from '@angular/common';
import {Component, ElementRef, EventEmitter, Input, OnChanges, Output, QueryList, ViewChildren} from '@angular/core';
import {FormsModule} from '@angular/forms';
import type {Expediente} from './soportes';

interface Evidencia {
  codigo:string;
  titulo:string;
  version:number;
  autor?:string;
  instante?:string;
  revisionEstudio?:number;
  archivo:boolean;
  exigida:boolean;
}
interface Criterios {
  metodo:string;
  justificacion:string;
  clasificacion:string;
  motivo:string;
}
export interface ControlPrevio {
  revision:string;
  listo:boolean;
  editar:boolean;
  revisar:boolean;
  puedeObservar:boolean;
  pendientes:string[];
  decision:'VALIDADO'|'OBSERVADO'|'PENDIENTE';
  nota:string;
  ultimaDecision:string;
  autor:string;
  instante?:string;
  paa:{aprobado:boolean,version:number,incluido:boolean,lineas:string[],referencia:string};
  mercado:{metodo:string,justificacion:string};
  sala:{valor:number,smmlv:number,norma:string,tope:number,factor:number,clasificacion:string,
    motivo:string,requiere:boolean,razon:string,memorando:boolean};
  evidencias:Evidencia[];
}

@Component({
  selector:'app-controles', standalone:true, imports:[CommonModule,FormsModule],
  templateUrl:'./controles.html',styleUrl:'./controles.css'
})
export class Controles implements OnChanges {
  @Input({required:true}) app:any;
  @Input({required:true}) ficha!:Expediente;
  @Input({required:true}) control!:ControlPrevio;
  @Output() actualizado=new EventEmitter<Expediente>();
  @Output() cambios=new EventEmitter<boolean>();
  @Output() memorando=new EventEmitter<void>();
  @ViewChildren('pdf') private archivos?:QueryList<ElementRef<HTMLInputElement>>;
  readonly fuentes=[
    {codigo:'COTIZACIONES',nombre:'Cotizaciones'},
    {codigo:'HISTORICOS',nombre:'Precios históricos'},
    {codigo:'AMBOS',nombre:'Cotizaciones y precios históricos'},
    {codigo:'EXCEPCION',nombre:'Excepción justificada'}
  ];
  readonly tipos=[
    {codigo:'ORDINARIO',nombre:'Caso ordinario'},
    {codigo:'SELECCION',nombre:'Proceso de selección'},
    {codigo:'INTERADMINISTRATIVO',nombre:'Contrato interadministrativo'},
    {codigo:'PERFIL_DIFERENTE',nombre:'Perfil distinto de la tabla u honorarios especiales'},
    {codigo:'OTRO',nombre:'Otra causal de autorización'}
  ];
  readonly decisiones={VALIDADO:'Validado por Jurídica',OBSERVADO:'Devuelto al área',PENDIENTE:'Por validar'};
  datos!:Criterios;
  nota='';
  archivo?:File;
  codigo='';
  errorArchivo='';
  ngOnChanges(){
    this.archivos?.forEach(a=>a.nativeElement.value='');
    this.restablecer();
    this.nota=this.codigo=this.errorArchivo='';
    this.archivo=undefined;
  }
  restablecer(){
    const {mercado,sala}=this.control;
    this.datos={metodo:mercado.metodo||'',justificacion:mercado.justificacion||'',
      clasificacion:sala.clasificacion||'',motivo:sala.motivo||''};
  }
  get fuente(){return this.fuentes.find(f=>f.codigo===this.control.mercado.metodo)?.nombre||'Por definir'}
  get tipo(){return this.tipos.find(t=>t.codigo===this.control.sala.clasificacion)?.nombre||'Por definir'}
  get edicion(){
    const {metodo,justificacion,clasificacion,motivo}=this.datos;
    const {mercado,sala}=this.control;
    return metodo!==(mercado.metodo||'')||justificacion!==(mercado.justificacion||'')
      ||clasificacion!==(sala.clasificacion||'')||motivo!==(sala.motivo||'');
  }
  get exigeJustificacion(){return ['EXCEPCION','HISTORICOS'].includes(this.datos.metodo)}
  get criteriosValidos(){
    const d=this.datos;
    return !!d.metodo&&!!d.clasificacion&&(!this.exigeJustificacion||d.justificacion.trim().length>=6)
      &&(d.clasificacion!=='OTRO'||d.motivo.trim().length>=6);
  }
  get ruta(){return '/'+this.app.y+'/soportes/'+this.ficha.id+'/controles'}
  get exigidas(){return this.control.evidencias.filter(e=>e.exigida)}
  get recibidas(){return this.exigidas.filter(e=>e.archivo).length}
  get historicas(){return this.control.evidencias.filter(e=>!e.exigida&&e.archivo)}
  get precios(){
    return !!this.control.mercado.metodo&&this.exigidas
      .filter(e=>e.codigo==='PRE_COTIZACIONES'||e.codigo==='PRE_HISTORICOS').every(e=>e.archivo);
  }
  get estudio(){return this.exigidas.some(e=>e.codigo==='PRE_MERCADO'&&e.archivo)}
  get sala(){
    const s=this.control.sala;
    return !!s.clasificacion&&s.valor>0&&s.smmlv>0&&(!s.requiere||s.memorando&&this.exigidas
      .filter(e=>e.codigo==='PRE_FICHA'||e.codigo==='PRE_RELATORIA').every(e=>e.archivo));
  }
  get paa(){return this.control.paa.aprobado&&this.control.paa.incluido}
  get etapas(){
    return [
      {nombre:'Plan anual',hecho:this.paa,detalle:this.paa?'Aprobado e incluido':this.control.paa.aprobado?'Falta inclusión':'Sin aprobación vigente'},
      {nombre:'Precios',hecho:this.precios,detalle:this.precios?this.fuente:this.control.mercado.metodo?'Falta evidencia':'Fuente por definir'},
      {nombre:'Estudio de mercado',hecho:this.estudio,detalle:this.estudio?'PDF recibido':'Falta el estudio'},
      {nombre:'Sala Plena',hecho:this.sala,detalle:this.sala?(this.control.sala.requiere?'Soportes recibidos':'No requiere autorización'):'Por completar'}
    ];
  }
  avisar(){this.cambios.emit(this.edicion||!!this.archivo||!!this.nota.trim())}
  fuenteElegida(valor:string){
    this.datos.metodo=valor;
    if(!this.exigeJustificacion)this.datos.justificacion='';
    this.avisar();
  }
  restituir(){this.restablecer();this.avisar()}
  enlace(e:Evidencia){return '/api'+this.ruta+'/archivo/'+encodeURIComponent(e.codigo)+'?version='+e.version}
  elegir(ev:Event,e:Evidencia){
    const input=ev.target as HTMLInputElement;
    const pdf=input.files?.[0];
    this.errorArchivo='';
    this.app.error='';
    this.codigo=e.codigo;
    if(pdf&&(!/\.pdf$/i.test(pdf.name)||!pdf.size||pdf.size>15*1024*1024)){
      input.value='';
      this.archivo=undefined;
      this.errorArchivo='Seleccione un PDF de hasta 15 MB.';
    }else this.archivo=pdf;
    this.avisar();
  }
  quitar(input:HTMLInputElement){
    input.value='';
    this.codigo=this.errorArchivo='';
    this.archivo=undefined;
    this.avisar();
  }
  actualizar(){
    if(this.app.cargando||!this.app.descartar())return;
    this.app.ejecutar(async()=>{
      this.actualizado.emit(await this.app.api('/'+this.app.y+'/soportes/'+this.ficha.id));
      this.app.aviso('Expediente y controles actualizados.');
    });
  }
  private enviar(sufijo:string,datos:object,aviso:string){
    const ruta=this.ruta+sufijo;
    this.app.ejecutar(async()=>{
      const r:Expediente=await this.app.api(ruta,datos);
      this.actualizado.emit(r);
      this.app.aviso(aviso);
    });
  }
  guardar(){
    if(!this.control.editar||!this.edicion||!this.criteriosValidos||this.archivo)return;
    if(this.control.decision==='VALIDADO'&&!confirm('El cambio de criterios requiere otra revisión de Jurídica. ¿Guardar los cambios?'))return;
    const d=this.datos;
    this.enviar('',{revision:this.control.revision,metodo:d.metodo,clasificacion:d.clasificacion,
      justificacion:this.exigeJustificacion?d.justificacion.trim():'',motivo:d.motivo.trim()},
      'Criterios registrados. Revise los soportes exigidos.');
  }
  cargar(e:Evidencia,input:HTMLInputElement){
    if(!this.control.editar||!e.exigida||this.edicion||!this.archivo||this.codigo!==e.codigo)return;
    if(e.archivo&&!confirm('¿Reemplazar el PDF de '+e.titulo+'? Se conservará la versión previa y Jurídica deberá revisar el cambio.'))return;
    const datos=new FormData();
    datos.set('revision',this.control.revision);
    datos.set('archivo',this.archivo);
    this.app.ejecutar(async()=>{
      const r:Expediente=await this.app.api(this.ruta+'/archivo/'+encodeURIComponent(e.codigo),datos);
      input.value='';
      this.actualizado.emit(r);
      this.app.aviso('PDF registrado para '+this.ficha.contrato+'.');
    });
  }
  decidir(accion:'VALIDADO'|'OBSERVADO'){
    if(accion==='VALIDADO'&&!this.control.revisar)return;
    if(accion==='OBSERVADO'&&(!this.control.puedeObservar||this.nota.trim().length<6))return;
    if(accion==='OBSERVADO'&&this.control.decision==='VALIDADO'&&!confirm('¿Devolver los controles al área y dejar sin efecto la validación anterior?'))return;
    this.enviar('/revisar',{revision:this.control.revision,accion,nota:this.nota.trim()},
      accion==='VALIDADO'?'Controles validados por Jurídica.':'Observaciones remitidas al área.');
  }
}

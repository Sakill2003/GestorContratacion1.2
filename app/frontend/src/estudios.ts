import {CommonModule} from '@angular/common';
import {Component, DoCheck, HostListener, Input, OnDestroy} from '@angular/core';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

type Estado = 'BORRADOR' | 'EN_REVISION' | 'DEVUELTO' | 'REVISADO';
type Accion = 'ENVIAR' | 'DEVOLVER' | 'REVISAR';
interface Resumen {
  id: number;
  revision: number;
  contrato: string;
  area: string;
  necesidad: number | null;
  estado: Estado;
  objeto: string;
  autor?: string;
  responsable?: string;
  desactualizado?: boolean;
}
interface Estudio extends Resumen {
  antecedente: 'PENDIENTE' | 'EXISTE' | 'NUEVO';
  referenciaAnterior: string;
  objetoAnterior: string;
  obligacionesAnteriores: string;
  cambio: string;
  soporteNuevo: string;
  necesidadTexto: string;
  alcance: string;
  justificacion: string;
  entregables: string;
  perfil: string;
  plazo: string;
  valor: string;
  supervision: string;
  objetivo: string;
  estrategia: string;
  meta: string;
  formaPago: string;
  obligaciones: string;
  iaUsada?: boolean;
  objetoIA?: string;
  obligacionesIA?: string;
  objetoEditado?: boolean;
  obligacionesEditadas?: boolean;
  objetoPrevioWord?: string;
  obligacionesPreviasWord?: string;
  requiereNotaArea?: boolean;
  requiereNotaJuridica?: boolean;
  avisosRevision?: string[];
  nota?: string;
  iaDeclarada?: boolean;
  modelo?: string;
  analisis?: string;
  alertas?: string;
  comparacion?: {igual:boolean, similar:boolean, porcentaje:number, detalle:string};
  archivo?: boolean;
  historial?: {revision:number, autor:string, accion:string, nota:string, instante:string, archivo?:boolean}[];
}
interface Anterior {contrato:string, objeto:string, obligaciones:string}
interface Asignacion {area:string, usuario:string, nombre:string}
interface Bandeja {
  filas: Resumen[];
  necesidades: {id:number, area:string, objeto:string, perfil:string, duracion:number, estado:string}[];
  anteriores?: Anterior[];
  ia: boolean;
  modelo: string;
  asignaciones?: Asignacion[];
  juridicos?: {usuario:string, nombre:string}[];
}

@Component({
  selector:'app-estudios', standalone:true, imports:[CommonModule,FormsModule,TableModule],
  templateUrl:'./estudios.html', styleUrl:'./estudios.css'
})
export class Estudios implements DoCheck, OnDestroy {
  @Input() app:any;
  private contexto:any;
  private activo=true;
  bandeja?: Bandeja;
  ficha?: Estudio;
  archivo:File|null=null;
  responsable:Record<string,string>={};
  nota='';
  buscar='';
  filtro='';
  area='';
  editada=false;
  generando=false;
  consulta='';
  respuesta='';
  declarada=false;
  vistaPropuesta?:{modelo:string,objeto:string,obligaciones:string,analisis:string,alertas:string};
  get terminalIA(){return document.documentElement.hasAttribute('data-cnsc-ia-equipo')}
  estados:Record<string,string>={
    BORRADOR:'Borrador', EN_REVISION:'En revisión', DEVUELTO:'Con observaciones', REVISADO:'Visto bueno'
  };
  get jefe(){return this.app.yo?.rol==='JEFEOAJ'}
  get juridico(){return this.app.yo?.rol==='OAJ'}
  get edita(){
    return this.app.enlace && this.ficha &&
      (this.ficha.desactualizado || ['BORRADOR','DEVUELTO'].includes(this.ficha.estado));
  }
  get ruta(){return '/'+this.app.y+'/estudios'}
  get url(){return '/api'+this.ruta}
  get necesidad(){return this.bandeja?.necesidades.find(n=>n.id===this.ficha?.necesidad)}
  get observacion(){
    return this.ficha?.historial?.filter(h=>h.nota?.trim()).sort((a,b)=>b.revision-a.revision)[0]?.nota;
  }
  get asignadas(){return this.bandeja?.asignaciones?.filter(a=>a.usuario).length||0}
  get intercambioPendiente(){return !!this.respuesta.trim()}
  get pendientes(){
    const f=this.ficha;
    if(!f)return [];
    const faltan:string[]=[];
    if(!f.id || this.editada || f.desactualizado)faltan.push('Guardar la ficha actualizada.');
    if(f.antecedente==='PENDIENTE')faltan.push('Verificar si existe un contrato anterior.');
    if(f.antecedente==='EXISTE' && (!f.objetoAnterior?.trim() || !f.referenciaAnterior?.trim() || !f.cambio?.trim()))
      faltan.push('Identificar el contrato anterior, transcribir su objeto y explicar los cambios.');
    if(f.antecedente==='NUEVO'&&!f.soporteNuevo?.trim())faltan.push('Documentar la ausencia de antecedente.');
    if(!f.iaUsada)faltan.push('Preparar la propuesta con IA.');
    if(!f.objeto?.trim()||!f.obligaciones?.trim())faltan.push('Completar el objeto y las obligaciones.');
    if(f.antecedente==='EXISTE' && f.comparacion?.igual)faltan.push('Revisar el objeto repetido.');
    if(f.estado==='DEVUELTO')faltan.push('Cargar de nuevo el Word después de atender las observaciones.');
    else if(!f.archivo || this.archivo)faltan.push('Cargar el estudio en Word.');
    if(f.requiereNotaArea&&f.archivo&&!this.nota.trim())faltan.push('Explicar los cambios o el cotejo pendiente antes de enviar.');
    if(this.intercambioPendiente)faltan.push('Incorporar o descartar la respuesta de IA pendiente.');
    return faltan;
  }
  get visibles(){
    const normalizar=(s:string)=>s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();
    const texto=normalizar(this.buscar.trim());
    return (this.bandeja?.filas||[]).filter(r=>
      (!this.area||r.area===this.area)&&(!this.filtro||this.filtro===r.estado)&&
      (!texto||normalizar([r.contrato,r.objeto,r.necesidad,r.responsable,this.app.area(r.area)].join(' ')).includes(texto)));
  }
  // Para Jurídica esta puede ser la pantalla inicial. Cambiar de año o actualizar
  // reemplaza el contexto pero Angular puede conservar la instancia del componente.
  ngDoCheck(){
    if(!this.app.ctx || this.app.cargando || this.contexto===this.app.ctx)return;
    this.contexto=this.app.ctx;
    this.bandeja=undefined;
    this.ficha=undefined;
    this.limpiarIntercambio();
    this.archivo=null;
    this.nota=this.buscar=this.area=this.filtro='';
    queueMicrotask(()=>{if(this.activo)this.recargar()});
  }
  ngOnDestroy(){this.activo=false}
  @HostListener('window:beforeunload',['$event'])
  protegerCambios(ev:BeforeUnloadEvent){
    if(this.editada||this.archivo||this.intercambioPendiente||this.nota.trim()){
      ev.preventDefault();
      ev.returnValue=true;
    }
  }
  private recibir(b:Bandeja){
    this.bandeja=b;
    this.responsable=Object.fromEntries((b.asignaciones||[]).map(a=>[a.area,a.usuario||'']));
  }
  recargar(){
    this.app.ejecutar(async()=>this.recibir(await this.app.api(this.ruta)));
  }
  asignar(a:Asignacion){
    const usuario=this.responsable[a.area];
    if(!usuario||usuario===a.usuario)return;
    if(a.usuario&&!confirm('¿Cambiar el enlace jurídico de '+this.app.area(a.area)+'?'))return;
    this.app.ejecutar(async()=>{
      const pendientes={...this.responsable};
      const anteriores=this.bandeja?.asignaciones||[];
      this.recibir(await this.app.api(this.ruta+'/asignar',{area:a.area,usuario}));
      for(const fila of anteriores){
        if(fila.area!==a.area && pendientes[fila.area] && pendientes[fila.area]!==fila.usuario)
          this.responsable[fila.area]=pendientes[fila.area];
      }
      this.app.aviso('Enlace jurídico asignado a '+this.app.area(a.area)+'.');
    });
  }
  private mostrar(f?:Estudio,subir=false){
    this.ficha=f;
    this.limpiarIntercambio();
    this.archivo=null;
    this.nota='';
    this.editada=false;
    if(!this.activo)return;
    this.app.changesOff();
    this.app.error='';
    if(subir) window.scrollTo({top:0});
  }
  nuevo(){
    this.mostrar({
      id:0,revision:0,area:this.app.yo.area,estado:'BORRADOR',necesidad:null,contrato:'',
      antecedente:'PENDIENTE',referenciaAnterior:'',objetoAnterior:'',obligacionesAnteriores:'',
      cambio:'',soporteNuevo:'',necesidadTexto:'',alcance:'',justificacion:'',entregables:'',
      perfil:'',plazo:'',valor:'',supervision:'',objeto:'',obligaciones:'',
      objetivo:'',estrategia:'',meta:'',formaPago:''
    },true);
  }
  abrir(r:Resumen){
    this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.ruta+'/'+r.id),true));
  }
  volver(){
    if(!this.app.descartar())return;
    this.mostrar(undefined,true);
    this.recargar();
  }
  vincular(id:number|null){
    if(!this.ficha)return;
    const anterior=this.necesidad;
    this.ficha.necesidad=id;
    const actual=this.necesidad;
    if(!this.ficha.necesidadTexto || this.ficha.necesidadTexto===anterior?.objeto)this.ficha.necesidadTexto=actual?.objeto||'';
    if(!this.ficha.perfil || this.ficha.perfil===anterior?.perfil)this.ficha.perfil=actual?.perfil||'';
    this.modificar();
  }
  usarAnterior(a:Anterior,selector:HTMLSelectElement){
    selector.selectedIndex=0;
    if(!a||!this.ficha)return;
    if((this.ficha.objetoAnterior||this.ficha.referenciaAnterior||this.ficha.obligacionesAnteriores)
        &&!confirm('¿Reemplazar los datos del antecedente por los del estudio seleccionado?'))return;
    this.ficha.referenciaAnterior=a.contrato;
    this.ficha.objetoAnterior=a.objeto;
    this.ficha.obligacionesAnteriores=a.obligaciones;
    this.modificar();
  }
  modificar(){
    if(!this.edita)return;
    this.editada=true;
    this.app.changes();
  }
  guardar(f:Estudio){
    if(this.intercambioPendiente&&!confirm('La respuesta de IA pendiente corresponde a la versión anterior. ¿Descartarla y guardar los cambios de la ficha?'))return;
    if(this.archivo&&!confirm('El archivo seleccionado aún no se ha cargado. ¿Guardar la ficha y descartar la selección del archivo?'))return;
    if(f.desactualizado&&!confirm('La necesidad cambió. ¿Guardar una versión actualizada y reiniciar la revisión?'))return;
    if(f.archivo&&!confirm('El cambio desvinculará el Word actual. Se conservará en el historial. ¿Guardar y preparar una nueva versión?'))return;
    const datos={...f};
    if(datos.antecedente!=='EXISTE'){
      datos.referenciaAnterior=datos.objetoAnterior=datos.obligacionesAnteriores=datos.cambio='';
    }
    if(datos.antecedente!=='NUEVO')datos.soporteNuevo='';
    this.app.ejecutar(async()=>{
      this.mostrar(await this.app.api(this.ruta,datos));
      this.app.aviso('Borrador guardado.');
    });
  }
  proponer(f:Estudio){
    if(!confirm('El motor de IA configurado recibirá el texto de la necesidad, su justificación, alcance, entregables, perfil, antecedentes, cambios, objeto y obligaciones. Revise que no contengan datos personales o reservados. La propuesta reemplazará el objeto y las obligaciones de la ficha y deberá revisarse. ¿Continuar?'))return;
    this.app.ejecutar(async()=>{
      this.generando=true;
      try{
        this.mostrar(await this.app.api(this.ruta+'/'+f.id+'/ia',{revision:f.revision}));
        this.app.aviso('Propuesta guardada. Coteje el objeto y revise cada obligación antes de preparar el Word.');
      }finally{this.generando=false}
    });
  }
  private limpiarIntercambio(){
    this.consulta='';
    this.respuesta='';
    this.vistaPropuesta=undefined;
    this.declarada=false;
  }
  descartarIntercambio(){
    if(this.intercambioPendiente&&!confirm('¿Descartar la respuesta pendiente sin incorporarla a la ficha?'))return;
    this.limpiarIntercambio();
    this.app.changes(this.editada||!!this.archivo);
  }
  preparar(f:Estudio){
    this.app.ejecutar(async()=>{
      const r=await this.app.api(this.ruta+'/'+f.id+'/consulta',{revision:f.revision});
      this.consulta=r.consulta;
    });
  }
  async copiar(campo:HTMLTextAreaElement){
    campo.focus();
    campo.select();
    try{
      await navigator.clipboard.writeText(this.consulta);
      this.app.aviso('Consulta copiada. Úsela solo en una herramienta de IA autorizada.');
    }catch{
      this.app.aviso('Texto seleccionado. Use la opción Copiar del navegador.');
    }
  }
  pegar(valor:string){
    this.respuesta=valor;
    this.declarada=false;
    this.vistaPropuesta=undefined;
    if(valor && valor.length<=131072){
      try{
        const datos=JSON.parse(valor);
        if(['modelo','objeto','obligaciones','analisis','alertas'].every(k=>typeof datos?.[k]==='string')){
          this.vistaPropuesta=datos;
        }
      }catch{ /* La respuesta puede estar todavía en edición. Spring valida el contenido completo. */ }
    }
    this.app.changes(this.editada||!!this.archivo||this.intercambioPendiente);
  }
  incorporar(f:Estudio){
    if(!this.declarada||!this.intercambioPendiente||this.editada||this.archivo)return;
    if((f.objeto||f.obligaciones||f.archivo)&&!confirm('La propuesta sustituirá el objeto y las obligaciones. Si hay un Word cargado, quedará solo en el historial. ¿Continuar?'))return;
    this.app.ejecutar(async()=>{
      const datos={revision:f.revision,respuesta:this.respuesta.trim(),declarada:this.declarada};
      this.mostrar(await this.app.api(this.ruta+'/'+f.id+'/respuesta',datos));
      this.app.aviso('Propuesta incorporada. Revise el objeto y las obligaciones antes de preparar el Word.');
    });
  }
  elegir(ev:Event){
    const input=ev.target as HTMLInputElement;
    const archivo=input.files?.[0];
    this.app.error='';
    this.archivo=null;
    if(archivo && (!/\.docx$/i.test(archivo.name)||archivo.size>10*1024*1024)){
      this.app.error='Elija un archivo DOCX de hasta 10 MB.';
      input.value='';
    }else this.archivo=archivo||null;
    this.app.changes(this.editada||!!this.archivo||this.intercambioPendiente);
  }
  cargar(f:Estudio,input:HTMLInputElement){
    if(!this.archivo)return;
    if(!confirm('¿Cargar '+this.archivo.name+' para '+f.contrato+'? El objeto y las obligaciones se tomarán del Word. Revise que correspondan a este contrato.'))return;
    const datos=new FormData();
    datos.set('archivo',this.archivo);
    datos.set('revision',String(f.revision));
    this.app.ejecutar(async()=>{
      this.mostrar(await this.app.api(this.ruta+'/'+f.id+'/archivo',datos));
      input.value='';
      this.app.aviso(this.ficha?.requiereNotaArea
        ? 'Hay cambios o antecedentes por cotejar. Revise el numeral 4 y documente su análisis.'
        : 'Estudio cargado. Revise el numeral 4 antes de enviar.');
    });
  }
  accion(f:Estudio,accion:Accion){
    const textos={
      ENVIAR:'Estudio enviado a la Oficina Asesora Jurídica.',
      DEVOLVER:'Estudio devuelto al área con observaciones.',
      REVISAR:'Visto bueno registrado para esta versión del estudio.'
    };
    if(accion==='REVISAR'&&!confirm('¿Dar visto bueno jurídico a la versión '+f.revision+' de '+f.contrato+'?'))return;
    this.app.ejecutar(async()=>{
      const datos={revision:f.revision,accion,nota:this.nota.trim()};
      this.mostrar(await this.app.api(this.ruta+'/'+f.id+'/accion',datos),true);
      this.app.aviso(textos[accion]);
    });
  }
}

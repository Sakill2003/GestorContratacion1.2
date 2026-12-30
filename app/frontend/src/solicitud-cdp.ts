import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';

@Component({selector:'app-solicitud-cdp',standalone:true,imports:[CommonModule,FormsModule],
 templateUrl:'./solicitud-cdp.html',styleUrl:'./necesidades-plan.css'})
export class SolicitudCdp implements OnInit {
 @Input() app:any;
 bandeja:any;ficha:any=null;d:any={};cambios=false;nota='';viabilidad='';numeroCdp='';fechaCdp='';revisoNombre='';archivo:File|null=null;centros:Record<string,any>={};
 ccEdit:any={codigo:'',nombre:'',tipo:'DIRECTO',responsable:''};
 estados:Record<string,string>={BORRADOR:'Firma 1 · área solicitante',FIRMA_JURIDICA:'Firma 2 · enlace OAJ',FIRMA_CONTROL:'Firma 3',
  FIRMA_ORDENADOR:'Firma 4 · ordenador del gasto',PARA_CDP:'Pendiente de CDP',EXPEDIDO:'CDP expedido',DEVUELTO:'Devuelta al área'};
 usosInv=['1.3.5','1.3.6','1.3.7','1.3.8','1.3.9','1.3.10'];usosFun=['2.3.1','2.3.2','2.3.3','2.3.4','2.3.5','2.3.6'];
 nombresUso:Record<string,string>={'1.3.5':'· Construcción','1.3.6':'· Alojamiento, comidas y bebidas','1.3.7':'· Financieros e inmobiliarios',
  '1.3.8':'· Servicios a las empresas y de producción','1.3.9':'· Comunidad, sociales y personales','1.3.10':'· Viáticos',
  '2.3.1':'· Construcción','2.3.2':'· Distribución y alojamiento','2.3.3':'· Financieros e inmobiliarios',
  '2.3.4':'· Servicios a las empresas y de producción','2.3.5':'· Comunidad, sociales y personales','2.3.6':'· Viáticos'};
 get base(){return '/'+this.app.y+'/solicitud-cdp'}
 get linea(){return this.base+'/linea/'+this.ficha.linea}
 get total(){return (this.d.distribucion||[]).reduce((s:number,f:any)=>s+Number(f.valor||0)+Number(f.futura||0),0)}
 get totalActual(){return (this.d.distribucion||[]).reduce((s:number,f:any)=>s+Number(f.valor||0),0)}
 get diferenciaDirecto(){return this.totalActual-Number(this.d.directo||0)-Number(this.d.indirecto||0)}
 todoDirecto(){this.d.directo=String(this.totalActual);this.d.indirecto='0';this.cambios=true}
 todoIndirecto(){this.d.indirecto=String(this.totalActual);this.d.directo='0';this.cambios=true}
 get pendientes():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>f.leToca)}
 get otras():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>!f.leToca)}
 estado(e:string,gasto:string){return e==='FIRMA_CONTROL'?(gasto==='INVERSION'?'Firma 3 · Oficina de Planeación':'Firma 3 · Apoyo Corporativo'):this.estados[e]}
 ngOnInit(){
  const id=this.app.cdpLinea;this.app.cdpLinea=null;
  this.app.ejecutar(async()=>{
   this.centros=await this.app.api(this.base+'/centros-costo').catch(()=>({}));
   this.bandeja=await this.app.api(this.base);
   if(id)this.mostrar(await this.app.api(this.base+'/linea/'+id))
  })
 }
 get codigosCentro():string[]{return Object.keys(this.centros)}
 get ultimoFirmado():any{return (this.ficha?.historial||[]).find((h:any)=>h.archivo)||null}
 get variosRubros():boolean{return (this.d?.distribucion?.length||0)>1}
 get sumaPorcentajes():number{return (this.d?.distribucion||[]).reduce((s:number,f:any)=>s+Number(f.porcentaje||0),0)}
 certRubros:File|null=null;
 calcularPorcentajes(){
  const t=this.total;
  if(!t)return;
  for(const f of this.d.distribucion||[]){
   const v=Number(f.valor||0)+Number(f.futura||0);
   f.porcentaje=Math.round((v*10000)/t)/100;
  }
  this.cambios=true;
 }
 elegirCertRubros(e:Event){this.certRubros=(e.target as HTMLInputElement).files?.[0]||null}
 subirCertRubros(){
  if(!this.certRubros)return;
  const fd=new FormData();fd.set('archivo',this.certRubros);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/certificacion-rubros',fd));
   this.certRubros=null;
   this.app.aviso('Certificación de porcentajes por rubro cargada.')
  })
 }
 centroInfo(codigo:string){const c=this.centros[String(codigo||'').trim()];return c?c.nombre+(c.tipo?' ('+c.tipo+')':''):''}
 mostrar(f:any){this.ficha=f;this.d=structuredClone(f.datos);this.cambios=false;this.nota=this.numeroCdp=this.fechaCdp='';this.viabilidad=f.estado==='FIRMA_CONTROL'?(f.datos?.viabilidad||f.viabilidadSugerida||''):'';this.archivo=null}
 abrir(id:number){this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.base+'/linea/'+id)))}
 cerrar(){this.ficha=null;this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base)})}
 agregar(){
  if(!confirm('¿Confirma agregar otra línea de centro de costos? Verifique contra los estudios previos si realmente se requiere más de un centro de costos.'))return;
  this.d.distribucion.push({...this.d.distribucion[0],valor:'',futura:'0',centroCostos:''});this.cambios=true
 }
 quitar(i:number){this.d.distribucion.splice(i,1);this.cambios=true}
 guardar(){
  const ccs=(this.d.distribucion||[]).map((f:any)=>String(f.centroCostos||'').trim()).filter((x:string)=>x);
  if(ccs.length>1&&!confirm('Está registrando '+ccs.length+' líneas de centro de costos ('+ccs.join(', ')+'). ¿Confirmó contra los estudios previos que se requieren varios centros de costos?'))return;
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea,{...this.d,revision:this.ficha.revision}));this.app.aviso('Solicitud '+this.ficha.numero+' guardada.')
  })
 }
 elegir(e:Event){this.archivo=(e.target as HTMLInputElement).files?.[0]||null}
 paso(accion:string){
  const f=new FormData();
  for(const [k,v] of Object.entries({revision:String(this.ficha.revision),accion,nota:this.nota.trim(),viabilidad:this.viabilidad.trim(),numeroCdp:this.numeroCdp.trim(),fechaCdp:this.fechaCdp,revisoNombre:this.revisoNombre.trim()}))f.set(k,v);
  if(this.archivo&&accion!=='DEVOLVER')f.set('archivo',this.archivo);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/paso',f));
   this.app.aviso(accion==='DEVOLVER'?'Devuelta al área.':'Documento cargado. '+this.estado(this.ficha.estado,this.ficha.datos.gasto)+'.')
  })
 }
 cupo(area:string,valor:string){
  this.app.ejecutar(async()=>{await this.app.api(this.base+'/cupo',{area,valor:String(valor??'').trim()});this.app.aviso('Cupo actualizado.')})
 }
 guardarCentro(){
  this.app.ejecutar(async()=>{
   this.centros=await this.app.api(this.base+'/centros-costo',this.ccEdit);
   this.ccEdit={codigo:'',nombre:'',tipo:'DIRECTO',responsable:''};
   this.app.aviso('Centro de costos guardado en el catálogo.')
  })
 }
}

import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

const norm=(s:any)=>String(s??'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase();

@Component({selector:'app-necesidades-plan',standalone:true,imports:[CommonModule,FormsModule,TableModule],
 templateUrl:'./necesidades-plan.html',styleUrl:'./necesidades-plan.css'})
export class NecesidadesPlan implements OnInit {
 @Input() app:any;
 datos:any;q='';ambito='';prioridad='';soloAlertas=false;detalle:any=null;
 archivo:File|null=null;previo:any=null;nueva:any=null;
 get base(){return '/'+this.app.y+'/plan'}
 get lineas():any[]{
  const q=norm(this.q.trim());
  return (this.datos?.lineas||[]).filter((l:any)=>(!this.ambito||l.area===this.ambito)
   &&(!this.prioridad||(this.prioridad==='SIN'?!l.prioridad:l.prioridad===this.prioridad))
   &&(!this.soloAlertas||l.alertas.length)
   &&(!q||norm([l.idNecesidad,l.idPaa,l.objeto,l.contratista,l.cedula,l.concepto,l.dependencia].join(' ')).includes(q)))
 }
 get suma(){return this.lineas.reduce((s,l)=>s+Number(l.total||0),0)}
 get conAlertas(){return (this.datos?.lineas||[]).filter((l:any)=>l.alertas.length).length}
 ngOnInit(){this.consultar()}
 consultar(){this.app.ejecutar(async()=>{this.datos=await this.app.api(this.base)})}
 priorizar(l:any,v:string){
  this.app.ejecutar(async()=>{
   await this.app.api(this.base+'/prioridad',{id:String(l.id),prioridad:v});l.prioridad=v||null;
  })
 }
 priorizarPredictiva(){
  this.app.ejecutar(async()=>{
   const r=await this.app.api(this.base+'/priorizar-predictiva',{});
   this.datos=await this.app.api(this.base);
   this.app.aviso('Prioridad predictiva aplicada a '+r.actualizadas+' necesidades (priorizando jurídico, contratación, atención al ciudadano y tutelas).')
  })
 }
 buscarCedula(cedula:string,destino:any){
  const c=String(cedula||'').replace(/\D/g,'');
  if(c.length<5)return;
  this.app.api(this.base+'/contratista/'+c).then((r:any)=>{
   if(r?.encontrado&&r.nombre&&!destino.contratista)destino.contratista=r.nombre;
  }).catch(()=>{});
 }
 guardarContratista(l:any){
  this.app.ejecutar(async()=>{
   await this.app.api(this.base+'/contratista',{id:String(l.id),cedula:String(l.cedula||'').trim(),contratista:String(l.contratista||'').trim()});
   this.app.aviso('Cédula y contratista actualizados en la necesidad '+l.idNecesidad+'.')
  })
 }
 estudio(l:any){this.app.estudioLinea=l.id;this.app.pagina='Estudios previos'}
 cdp(l:any){this.app.cdpLinea=l.id;this.app.pagina='CDP'}
 evaluacion(l:any){this.app.evaluacionLinea=l.id;this.app.pagina='Evaluación de experiencia'}
 memorando(l:any){this.app.memoLinea=l.id;this.app.pagina='Memorando'}
 editarLinea(l:any){
  this.app.ejecutar(async()=>{
   await this.app.api(this.base+'/editar',{id:String(l.id),idPaa:l.idPaa||'',objeto:l.objeto||'',modalidad:l.modalidad||'',
    categoria:l.categoria||'',total:String(l.total||''),proyecto:l.proyecto||'',producto:l.producto||'',actividad:l.actividad||''});
   this.consultar();
   this.app.aviso('Necesidad actualizada por Planeación.')
  })
 }
 elegir(e:Event){this.archivo=(e.target as HTMLInputElement).files?.[0]||null;this.previo=null}
 cargar(confirmar:boolean){
  if(!this.archivo)return;
  const d=new FormData();d.set('archivo',this.archivo);d.set('confirmar',String(confirmar));
  this.app.ejecutar(async()=>{
   const r=await this.app.api(this.base+'/carga',d);
   if(!confirmar){this.previo=r;return}
   this.previo=null;this.archivo=null;this.datos=await this.app.api(this.base);
   this.app.aviso('Plan '+this.app.y+' cargado: '+r.filas+' necesidades.')
  })
 }
 abrirNueva(){this.nueva={area:this.app.enlace?this.app.yo.area:this.ambito,objeto:'',total:'',mensual:'',duracion:'',cedula:'',contratista:''}}
 guardarNueva(){
  const d:any={};for(const [k,v] of Object.entries(this.nueva))d[k]=String(v??'').trim();
  this.app.ejecutar(async()=>{
   const r=await this.app.api(this.base+'/linea',d);
   this.nueva=null;this.datos=await this.app.api(this.base);this.q=r.idNecesidad;
   this.app.aviso('Necesidad '+r.idNecesidad+' creada a mano.')
  })
 }
}

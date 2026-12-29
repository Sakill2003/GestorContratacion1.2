import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {ESTADOS} from './estados-soporte';

@Component({selector:'app-carpetas',standalone:true,imports:[CommonModule,FormsModule],templateUrl:'./carpetas.html',styleUrl:'./necesidades-plan.css'})
export class CarpetasContratistas implements OnInit {
 @Input() app:any;
 filas:any[]|null=null;ficha:any=null;linea=0;codigo='';q='';nota:Record<string,string>={};radicadoCierre='';notaCierre='';estados=ESTADOS;
 nombres:Record<string,string>={'01_Estudio_previo':'1. Estudio previo','02_Solicitud_CDP':'2. Solicitud de CDP','03_Evaluacion_experiencia':'3. Evaluación de experiencia',
  '05_CDP_y_RP':'4. CDP y RP','06_Soportes_Contratista':'5. Soportes del candidato'};
 get etapasVisibles():string[]{return (this.ficha?.etapas||[]).filter((e:string)=>e!=='04_Memorando')}
 get base(){return '/'+this.app.y+'/carpetas'}
 get visibles(){const q=this.q.trim().toLowerCase();return (this.filas||[]).filter(f=>!q||[f.nombre,f.idNecesidad,f.dependencia].join(' ').toLowerCase().includes(q))}
 ngOnInit(){this.app.ejecutar(async()=>{this.filas=await this.app.api(this.base)})}
 abrir(l:number){this.app.ejecutar(async()=>{this.ficha=await this.app.api(this.base+'/'+l);this.linea=l;this.codigo='';this.nota={}})}
 cerrar(){this.ficha=null;this.ngOnInit()}
 de(etapa:string):string[]{return this.ficha.archivos.filter((a:string)=>a.startsWith(etapa+'/'))}
 enlace(ruta:string){return '/api'+this.base+'/'+this.linea+'/archivo?ruta='+encodeURIComponent(ruta)}
 darAcceso(){this.app.ejecutar(async()=>{this.codigo=(await this.app.api(this.base+'/'+this.linea+'/codigo',{})).codigo})}
 revisar(i:any,accion:string){this.app.ejecutar(async()=>{this.ficha=await this.app.api(this.base+'/'+this.linea+'/revisar',{codigo:i.codigo,accion,nota:(this.nota[i.codigo]||'').trim()})})}
 cerrarProceso(){
  if(!this.radicadoCierre.trim())return;
  if(!confirm('¿Confirmar radicación y cierre definitivo del proceso con radicado '+this.radicadoCierre.trim()+'?'))return;
  this.app.ejecutar(async()=>{
   this.ficha=await this.app.api(this.base+'/'+this.linea+'/cerrar',{radicado:this.radicadoCierre.trim(),nota:this.notaCierre.trim()});
   this.radicadoCierre='';this.notaCierre='';
   this.app.aviso('Proceso radicado y cerrado por la OAJ.')
  })
 }
 recalcularVrm(){
  this.app.ejecutar(async()=>{
   this.ficha.vrm=await this.app.api(this.base+'/'+this.linea+'/vrm',{});
   this.app.aviso('Análisis VRM actualizado.')
  })
 }
}

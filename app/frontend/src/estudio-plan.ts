import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';

@Component({selector:'app-estudio-plan',standalone:true,imports:[CommonModule,FormsModule],
 templateUrl:'./estudio-plan.html',styleUrls:['./necesidades-plan.css','./estudio-plan.css']})
export class EstudioPlan implements OnInit {
 @Input() app:any;
 banda=0;bandeja:any;ficha:any=null;d:any={};nota='';firmado:File|null=null;firmadoArea:File|null=null;existente:File|null=null;cambios=false;
 sniesQ='';sniesRes:any[]=[];
 estados:Record<string,string>={BORRADOR:'Borrador',ENVIADO:'En revisión de Jurídica',DEVUELTO:'Devuelto al área',APROBADO:'Firmado'};
 get base(){return '/'+this.app.y+'/estudio-plan'}
 get linea(){return this.base+'/linea/'+this.ficha.linea}
 ngOnInit(){
  const id=this.app.estudioLinea;this.app.estudioLinea=null;
  this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base);if(id)this.mostrar(await this.app.api(this.base+'/linea/'+id))})
 }
 mostrar(f:any){this.ficha=f;this.d={...f.datos};this.nota='';this.firmado=null;this.firmadoArea=null;this.cambios=false}
 abrir(id:number){this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.base+'/linea/'+id)))}
 cerrar(){this.ficha=null;this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base)})}
 guardar(){
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea,{...this.d,revision:this.ficha.revision}));this.app.aviso('Estudio guardado.')
  })
 }
 enviar(){
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/enviar',{revision:this.ficha.revision}));this.app.aviso('Enviado al enlace de la Oficina Asesora Jurídica.')
  })
 }
 esEjemplo(c:string){const e=this.ficha?.ejemplos?.[c];return !!e&&this.d[c]===e&&c!=='planta'&&c!=='poliza'&&c!=='estrategia'}
 get obligaciones():string[]{return String(this.d.obligaciones||'').split('\n')}
 private ponerObligaciones(l:string[]){this.d.obligaciones=l.join('\n');this.cambios=true}
 cambiarObligacion(i:number,v:string){
  const l=this.obligaciones;if(l[i]===v)return;
  // Varias obligaciones numeradas pegadas de una vez se reparten en casillas.
  const partes=v.split(/\n(?=\s*\d{1,2}[.)]\s)/);
  l.splice(i,1,...partes.map(p=>p.replace(/\s*\n\s*/g,' ').replace(partes.length>1?/^\s*\d{1,2}[.)]\s*/:/$^/,'')));
  this.ponerObligaciones(l)
 }
 agregarObligacion(){this.ponerObligaciones([...this.obligaciones,''])}
 quitarObligacion(i:number){this.ponerObligaciones(this.obligaciones.filter((_,n)=>n!==i))}
 analizar(t:string):any[]{
  const n=t.normalize('NFD').replace(/\p{M}/gu,'').toLowerCase().replace(/\s+/g,' ').trim();
  return n?(this.ficha.reglas||[]).filter((r:any)=>new RegExp(r.patron).test(n)):[]
 }
 get bloqueadas(){return this.obligaciones.filter(o=>this.analizar(o).some(a=>a.nivel==='BLOQUEA')).length}
 elegirArea(e:Event){this.firmadoArea=(e.target as HTMLInputElement).files?.[0]||null}
 elegirExistente(e:Event){this.existente=(e.target as HTMLInputElement).files?.[0]||null}
 cargarExistente(){
  if(!this.existente)return;
  const f=new FormData();f.set('archivo',this.existente);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/cargar-existente',f));
   this.existente=null;
   this.app.aviso('Documento analizado. Revise las alertas y edite lo necesario antes de guardar o enviar.')
  })
 }
 buscarSnies(q:string){
  this.sniesQ=q;
  if(q.trim().length<2){this.sniesRes=[];return}
  this.app.api('/snies?q='+encodeURIComponent(q.trim())).then((r:any)=>this.sniesRes=r||[]).catch(()=>this.sniesRes=[]);
 }
 elegirSnies(p:any){
  this.d.estudios=p.nivel+': '+p.nombre+' (SNIES '+p.codigo+')';
  this.d.nbc=p.nbc;
  this.sniesRes=[];this.sniesQ='';this.cambios=true;
 }
 enviarFirmado(){
  const f=new FormData();f.set('revision',String(this.ficha.revision));f.set('archivo',this.firmadoArea!);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/enviar-firmado',f));this.app.aviso('Estudio firmado enviado a la Oficina Asesora Jurídica.')
  })
 }
 elegir(e:Event){this.firmado=(e.target as HTMLInputElement).files?.[0]||null}
 revisar(accion:string){
  const f=new FormData();f.set('revision',String(this.ficha.revision));f.set('accion',accion);f.set('nota',this.nota.trim());
  if(accion==='APROBAR'&&this.firmado)f.set('archivo',this.firmado);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/revisar',f));this.app.aviso(accion==='APROBAR'?'Estudio firmado guardado en la carpeta.':'Estudio devuelto al área.')
  })
 }
 asignar(area:string,usuario:string){
  if(!usuario)return;
  this.app.ejecutar(async()=>{
   await this.app.api('/'+this.app.y+'/estudios/asignar',{area,usuario});this.bandeja=await this.app.api(this.base);this.app.aviso('Enlace designado.')
  })
 }
}

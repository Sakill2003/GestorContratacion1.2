import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';

@Component({selector:'app-memorando',standalone:true,imports:[CommonModule,FormsModule],
 templateUrl:'./memorando.html',styleUrl:'./necesidades-plan.css'})
export class Memorando implements OnInit {
 @Input() app:any;
 bandeja:any;ficha:any=null;d:any={};cambios=false;nota='';archivo:File|null=null;
 estados:Record<string,string>={BORRADOR:'Borrador del área',REMITIDO:'Remitido a Secretaría General',DEVUELTO:'Devuelto al área',RECIBIDO:'Recibido por Secretaría General'};
 get base(){return '/'+this.app.y+'/memorando'}
 get linea(){return this.base+'/linea/'+this.ficha.linea}
 get pendientes():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>f.leToca)}
 get otras():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>!f.leToca)}
 ngOnInit(){
  const id=this.app.memoLinea;this.app.memoLinea=null;
  this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base);if(id)this.mostrar(await this.app.api(this.base+'/linea/'+id))})
 }
 mostrar(f:any){this.ficha=f;this.d={...f.datos};this.cambios=false;this.nota='';this.archivo=null}
 abrir(id:number){this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.base+'/linea/'+id)))}
 cerrar(){this.ficha=null;this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base)})}
 guardar(){
  this.app.ejecutar(async()=>{this.mostrar(await this.app.api(this.linea,{...this.d,revision:this.ficha.revision}));this.app.aviso('Memorando guardado.')})
 }
 elegir(e:Event){this.archivo=(e.target as HTMLInputElement).files?.[0]||null}
 subirPdf(){
  if(!this.archivo)return;
  const f=new FormData();f.set('archivo',this.archivo);f.set('nota',this.nota.trim());
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/subir-pdf',f));
   this.app.aviso('Memorando PDF cargado y remitido a Secretaría General.')
  })
 }
 paso(accion:string){
  const f=new FormData();f.set('revision',String(this.ficha.revision));f.set('accion',accion);f.set('nota',this.nota.trim());
  if(this.archivo&&accion==='REMITIR')f.set('archivo',this.archivo);
  this.app.ejecutar(async()=>{this.mostrar(await this.app.api(this.linea+'/paso',f));this.app.aviso(this.estados[this.ficha.estado]+'.')})
 }
}

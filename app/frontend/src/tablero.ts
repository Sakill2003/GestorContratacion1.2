import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';

@Component({selector:'app-tablero',standalone:true,imports:[CommonModule,FormsModule],
 templateUrl:'./tablero.html',styleUrl:'./necesidades-plan.css'})
export class Tablero implements OnInit {
 @Input() app:any;
 datos:any=null;notifs:any[]=[];ambito='';verTodas=false;
 ngOnInit(){this.app.ejecutar(async()=>{
  this.datos=await this.app.api('/'+this.app.y+'/tablero');
  this.notifs=await this.app.api('/'+this.app.y+'/notificaciones').catch(()=>[]);
 })}
 leerNotif(id:number){this.app.ejecutar(async()=>{await this.app.api('/'+this.app.y+'/notificaciones/'+id+'/leer',{});this.notifs=this.notifs.filter((n:any)=>n.id!==id)})}
 total(campo:string):number{return this.datos.areas.reduce((s:number,a:any)=>s+a[campo],0)}
 get sugerencias():any[]{
  const orden:any={ALTA:0,MEDIA:1,BAJA:2};
  return this.datos.sugerencias.filter((s:any)=>!this.ambito||s.area===this.ambito)
   .sort((a:any,b:any)=>(orden[a.prioridad]??3)-(orden[b.prioridad]??3))
 }
 abrir(f:any){
  const campo=({'Estudios previos':'estudioLinea','CDP':'cdpLinea','Evaluación de experiencia':'evaluacionLinea','Memorando':'memoLinea'} as any)[f.pagina];
  this.app[campo]=f.linea;this.app.pagina=f.pagina
 }
}

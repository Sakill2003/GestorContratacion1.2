import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';

const hoy=()=>new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Bogota'}).format(new Date());

@Component({selector:'app-evaluacion-plan',standalone:true,imports:[CommonModule,FormsModule],
 templateUrl:'./evaluacion-plan.html',styleUrl:'./necesidades-plan.css'})
export class EvaluacionPlan implements OnInit {
 @Input() app:any;
 bandeja:any;ficha:any=null;d:any={};c:any={};cambios=false;nota='';archivo:File|null=null;
 estados:Record<string,string>={BORRADOR:'Borrador del área',FIRMADA:'En Secretaría General',DEVUELTA:'Devuelta al área',CERTIFICADA:'Certificada'};
 tipos:Record<string,string>={P:'Profesional',PR:'Profesional relacionada',R:'Relacionada',L:'Laboral'};
 get base(){return '/'+this.app.y+'/evaluacion-plan'}
 get linea(){return this.base+'/linea/'+this.ficha.linea}
 get pendientes():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>f.leToca)}
 get otras():any[]{return (this.bandeja?.filas||[]).filter((f:any)=>!f.leToca)}
 ngOnInit(){
  const id=this.app.evaluacionLinea;this.app.evaluacionLinea=null;
  this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base);if(id)this.mostrar(await this.app.api(this.base+'/linea/'+id))})
 }
 mostrar(f:any){
  this.ficha=f;this.d=structuredClone(f.datos);this.cambios=false;this.nota='';this.archivo=null;
  this.c={firmante:'Rafael Ricardo Acosta Rodríguez',fecha:hoy(),jefe:this.d.jefe||'',planta:'',formacion:[this.d.formacion,this.d.titulo].filter(Boolean).join(' · '),
   experienciaAcreditada:this.d.total||'',equivalencia:'',reviso:'',elaboro:'',...(this.d.certificado||{}),cotejado:false}
 }
 abrir(id:number){this.app.ejecutar(async()=>this.mostrar(await this.app.api(this.base+'/linea/'+id)))}
 cerrar(){this.ficha=null;this.app.ejecutar(async()=>{this.bandeja=await this.app.api(this.base)})}
 agregar(){this.d.experiencias.push({entidad:'',cargo:'',inicio:'',fin:'',tipo:''});this.cambios=true}
 quitar(i:number){this.d.experiencias.splice(i,1);this.cambios=true}
 guardar(){
  this.app.ejecutar(async()=>{this.mostrar(await this.app.api(this.linea,{...this.d,revision:this.ficha.revision}));this.app.aviso('Evaluación guardada y calculada.')})
 }
 elegir(e:Event){this.archivo=(e.target as HTMLInputElement).files?.[0]||null}
 paso(accion:string){
  const f=new FormData();f.set('revision',String(this.ficha.revision));f.set('accion',accion);f.set('nota',this.nota.trim());
  if(this.archivo&&accion!=='DEVOLVER')f.set('archivo',this.archivo);
  this.app.ejecutar(async()=>{
   this.mostrar(await this.app.api(this.linea+'/paso',f));this.app.aviso(this.estados[this.ficha.estado]+'.')
  })
 }
 certificado(){
  this.app.ejecutar(async()=>{
   if(!this.app.token)this.app.token=(await this.app.api('/csrf')).token;
   const r=await fetch('/api'+this.linea+'/certificado',{method:'POST',credentials:'same-origin',
    headers:{'X-CSRF-TOKEN':this.app.token,'Content-Type':'application/json'},body:JSON.stringify({...this.c,revision:this.ficha.revision})});
   if(!r.ok)throw Error((await r.json().catch(()=>({}))).mensaje||'No se pudo generar el certificado.');
   const a=document.createElement('a');a.href=URL.createObjectURL(await r.blob());a.download='F-GC-009_'+this.ficha.idNecesidad+'.docx';a.click();URL.revokeObjectURL(a.href);
   this.mostrar(await this.app.api(this.linea))
  })
 }
}

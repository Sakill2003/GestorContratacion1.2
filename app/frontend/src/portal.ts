import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {ESTADOS} from './estados-soporte';

@Component({selector:'app-portal',standalone:true,imports:[CommonModule,FormsModule],templateUrl:'./portal.html',styleUrl:'./necesidades-plan.css'})
export class Portal implements OnInit {
 @Input() app:any;
 ficha:any=null;codigo='';archivos:Record<string,File>={};confirmo:Record<string,boolean>={};estados=ESTADOS;
 cedula='';estudios:any[]=[];experiencias:any[]=[];examenMedico:any={lugar:'',nit:'',clase:'',fecha:''};
 juramento=false;
 async ngOnInit(){try{this.cargarFicha(await this.app.api('/portal'))}catch{this.ficha=null}}
 cargarFicha(f:any){
  this.ficha=f;
  const d=f?.detalle||{};
  this.cedula=d.cedula||'';
  this.estudios=Array.isArray(d.estudios)&&d.estudios.length?structuredClone(d.estudios):[{nivel:'Pregrado',institucion:'',titulo:'',fechaFin:''}];
  this.experiencias=Array.isArray(d.experiencias)&&d.experiencias.length?structuredClone(d.experiencias):[{entidad:'',cargo:'',inicio:'',fin:''}];
  this.examenMedico={lugar:'',nit:'',clase:'',fecha:'',...(d.examenMedico||{})};
  this.juramento=!!d.juramentoEnviado;
 }
 get obligatorios():any[]{return this.ficha.items.filter((i:any)=>!i.opcional)}
 get listos(){return this.obligatorios.filter(i=>!['PENDIENTE','DEVUELTO'].includes(i.estado)).length}
 get etapasListas(){return (this.ficha?.progreso||[]).filter((e:any)=>e.estado==='LISTO').length}
 puedeCargar(i:any){return !this.ficha?.cerrado&&!['VALIDADO','EN_SISTEMA','NO_APLICA'].includes(i.estado)}
 entrar(){this.app.ejecutar(async()=>{await this.app.api('/portal/ingreso',{codigo:this.codigo});this.app.token='';this.cargarFicha(await this.app.api('/portal'));this.codigo=''})}
 elegir(c:string,e:Event){const a=(e.target as HTMLInputElement).files?.[0];if(a)this.archivos[c]=a;else delete this.archivos[c];this.confirmo[c]=false}
 cargar(i:any){
  const f=new FormData();f.set('archivo',this.archivos[i.codigo]);f.set('confirmo','true');
  this.app.ejecutar(async()=>{this.cargarFicha(await this.app.api('/portal/archivo/'+i.codigo,f));delete this.archivos[i.codigo];this.app.aviso('Documento recibido: '+i.titulo)});
 }
 agregarEstudio(){this.estudios.push({nivel:'Posgrado',institucion:'',titulo:'',fechaFin:''})}
 quitarEstudio(idx:number){this.estudios.splice(idx,1)}
 agregarExperiencia(){this.experiencias.push({entidad:'',cargo:'',inicio:'',fin:''})}
 quitarExperiencia(idx:number){this.experiencias.splice(idx,1)}
 guardarDatos(){
  this.app.ejecutar(async()=>{
   this.cargarFicha(await this.app.api('/portal/datos',{cedula:this.cedula,estudios:this.estudios,experiencias:this.experiencias,examenMedico:this.examenMedico}));
   this.app.aviso('Información estructurada guardada.')
  })
 }
 enviarJuramento(){
  if(!this.juramento){alert('Debe aceptar el juramento de veracidad antes de enviar sus documentos.');return}
  if(!confirm('DECLARACIÓN BAJO JURAMENTO:\n\nAl enviar estos documentos está haciendo un juramento de que todo lo enviado es verídico y que la entidad puede verificarlo.\n\n¿Desea confirmar y enviar su documentación?'))return;
  this.app.ejecutar(async()=>{
   await this.app.api('/portal/datos',{cedula:this.cedula,estudios:this.estudios,experiencias:this.experiencias,examenMedico:this.examenMedico});
   this.cargarFicha(await this.app.api('/portal/enviar',{juramento:true}));
   this.app.aviso('Documentación enviada bajo juramento de veracidad.')
  })
 }
 salir(){this.app.ejecutar(async()=>{await this.app.api('/portal/salir',{});this.ficha=null;this.app.portal=false})}
}

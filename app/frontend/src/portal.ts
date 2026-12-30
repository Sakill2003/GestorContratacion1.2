import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {ESTADOS} from './estados-soporte';

@Component({selector:'app-portal',standalone:true,imports:[CommonModule,FormsModule],templateUrl:'./portal.html',styleUrl:'./necesidades-plan.css'})
export class Portal implements OnInit {
 @Input() app:any;
 ficha:any=null;codigo='';archivos:Record<string,File>={};confirmo:Record<string,boolean>={};estados=ESTADOS;
 cedula='';estudios:any[]=[];experiencias:any[]=[];examenMedico:any={lugar:'',nit:'',clase:'',fecha:''};
 datosArl:any={tipoDoc:'CC',primerApellido:'',segundoApellido:'',primerNombre:'',segundoNombre:'',fechaNacimiento:'',sexo:'',correo:'',telefono:'',direccion:'',deptoDane:'11',municipioDane:'1',epsNit:'',afpNit:'',cargo:'1388',fechaInicio:'',fechaFin:''};
 arlCat:any={sexo:[],eps:[],afp:[]};
 datosPersonalesAceptados=false;tipoVinculacion='';personaDiscapacidad='';discapacidadDetalle='';tieneInhabilidad='';inhabilidadDetalle='';
 juramento=false;sniesIdx=-1;sniesRes:any[]=[];
 buscarSnies(idx:number,q:string,nivel?:string){
  this.sniesIdx=idx;
  const texto=String(q||'').trim();
  if(texto.length<2){this.sniesRes=[];return}
  const niv=String(nivel??this.estudios[idx]?.nivel??'').trim();
  const qs='q='+encodeURIComponent(texto)+(niv?'&nivel='+encodeURIComponent(niv):'')+'&limit=250';
  this.app.api('/snies?'+qs).then((r:any)=>{if(this.sniesIdx===idx)this.sniesRes=r||[]}).catch(()=>this.sniesRes=[]);
 }
 esConvalidado(nivel:string){return /convalidado|extranjero|bachiller/i.test(String(nivel||''))}
 onNivelChange(idx:number,e:any){
  this.sniesRes=[];
  if(this.esConvalidado(e?.nivel))return;
  if(String(e?.titulo||'').trim().length>=2)this.buscarSnies(idx,e.titulo,e.nivel);
 }
 elegirSnies(e:any,p:any){
  e.titulo=p.nombre+' (SNIES '+p.codigo+')';
  e.institucion=p.institucion;
  e.snies=p.codigo;
  if(/maestr/i.test(p.nivel))e.nivel='Maestría';
  else if(/doctor/i.test(p.nivel))e.nivel='Doctorado';
  else if(/especiali/i.test(p.nivel))e.nivel='Especialización';
  else if(/tecn/i.test(p.nivel))e.nivel='Técnico / Tecnólogo';
  else e.nivel='Pregrado';
  this.sniesRes=[];this.sniesIdx=-1;
 }
 async ngOnInit(){
  try{this.arlCat=await this.app.api('/portal/arl-catalogos')}catch{}
  try{this.cargarFicha(await this.app.api('/portal'))}catch{this.ficha=null}
 }
 cargarFicha(f:any){
  this.ficha=f;
  const d=f?.detalle||{};
  this.cedula=d.cedula||'';
  this.estudios=Array.isArray(d.estudios)&&d.estudios.length?structuredClone(d.estudios):[{nivel:'Pregrado',institucion:'',titulo:'',fechaFin:''}];
  this.experiencias=Array.isArray(d.experiencias)&&d.experiencias.length?structuredClone(d.experiencias):[{entidad:'',cargo:'',inicio:'',fin:''}];
  this.examenMedico={lugar:'',nit:'',clase:'',fecha:'',...(d.examenMedico||{})};
  this.datosArl={tipoDoc:'CC',primerApellido:'',segundoApellido:'',primerNombre:'',segundoNombre:'',fechaNacimiento:'',sexo:'',correo:'',telefono:'',direccion:'',deptoDane:'11',municipioDane:'1',epsNit:'',afpNit:'',cargo:'1388',fechaInicio:'',fechaFin:'',...(d.datosArl||{})};
  this.datosPersonalesAceptados=!!d.datosPersonalesAceptados;
  this.tipoVinculacion=d.tipoVinculacion||'';
  this.personaDiscapacidad=d.personaDiscapacidad||'';
  this.discapacidadDetalle=d.discapacidadDetalle||'';
  this.tieneInhabilidad=d.tieneInhabilidad||'';
  this.inhabilidadDetalle=d.inhabilidadDetalle||'';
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
 agregarExperiencia(){this.experiencias.push({entidad:'',cargo:'',tipo:'P',inicio:'',fin:''})}
 quitarExperiencia(idx:number){this.experiencias.splice(idx,1)}
 payloadDatos(){
  return {
   cedula:this.cedula,estudios:this.estudios,experiencias:this.experiencias,examenMedico:this.examenMedico,
   datosArl:this.datosArl,
   datosPersonalesAceptados:this.datosPersonalesAceptados,
   tipoVinculacion:this.tipoVinculacion,
   personaDiscapacidad:this.personaDiscapacidad,discapacidadDetalle:this.discapacidadDetalle,
   tieneInhabilidad:this.tieneInhabilidad,inhabilidadDetalle:this.inhabilidadDetalle
  };
 }
 guardarAutorizacion(aceptado:boolean){
  if(this.ficha?.cerrado)return;
  this.datosPersonalesAceptados=aceptado;
  this.app.ejecutar(async()=>{
   this.cargarFicha(await this.app.api('/portal/datos',this.payloadDatos()));
   this.app.aviso(aceptado?'Autorización de tratamiento de datos registrada.':'Autorización desmarcada.')
  })
 }
 guardarDatos(){
  this.app.ejecutar(async()=>{
   this.cargarFicha(await this.app.api('/portal/datos',this.payloadDatos()));
   this.app.aviso('Información estructurada guardada.')
  })
 }
 enviarJuramento(){
  if(!this.datosPersonalesAceptados){alert('Debe aceptar la autorización de tratamiento de datos personales antes de enviar sus documentos.');return}
  if(!this.juramento){alert('Debe aceptar el juramento de veracidad antes de enviar sus documentos.');return}
  if(!confirm('DECLARACIÓN BAJO JURAMENTO:\n\nAl enviar estos documentos está haciendo un juramento de que todo lo enviado es verídico y que la entidad puede verificarlo.\n\n¿Desea confirmar y enviar su documentación?'))return;
  this.app.ejecutar(async()=>{
   await this.app.api('/portal/datos',this.payloadDatos());
   this.cargarFicha(await this.app.api('/portal/enviar',{juramento:true}));
   this.app.aviso('Documentación enviada bajo juramento de veracidad.')
  })
 }
 salir(){this.app.ejecutar(async()=>{await this.app.api('/portal/salir',{});this.ficha=null;this.app.portal=false})}
}

import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';

@Component({selector:'app-envio',standalone:true,imports:[CommonModule],templateUrl:'./envio.html',styleUrl:'./necesidades-plan.css'})
export class Envio implements OnInit {
 @Input() app:any;
 filas:any[]|null=null;archivos:Record<string,File>={};
 docs=[
  {id:'estudio',nombre:'Estudio previo',pagina:'Estudios previos',llave:'estudioLinea',destino:'Enlace OAJ',tipo:'.pdf,.docx'},
  {id:'cdp',nombre:'Solicitud de CDP',pagina:'CDP',llave:'cdpLinea',destino:'Enlace OAJ',tipo:'.pdf'},
  {id:'evaluacion',nombre:'Evaluación de experiencia',pagina:'Evaluación de experiencia',llave:'evaluacionLinea',destino:'Secretaría General',tipo:'.pdf,.docx'},
  {id:'memorando',nombre:'Memorando (último documento)',pagina:'Memorando',llave:'memoLinea',destino:'Secretaría General',tipo:'.pdf,.docx'}];
 get base(){return '/'+this.app.y+'/envio'}
 ngOnInit(){this.app.ejecutar(async()=>{this.filas=await this.app.api(this.base)})}
 situacion(v:any){return !v?'Sin guardar':v.estado.startsWith('DEVUELT')?'Devuelto: corríjalo y guárdelo':v.estado==='BORRADOR'?'Por firmar y enviar':({ENVIADO:'Enviado a Jurídica',APROBADO:'Aprobado por Jurídica',FIRMA_JURIDICA:'Enviada a Jurídica',
  FIRMADA:'Enviada a Secretaría General',REMITIDO:'Remitido a Secretaría General',RECIBIDO:'Recibido',CERTIFICADA:'Certificada'} as Record<string,string>)[v.estado]||'En trámite'}
 pendiente(v:any){return v?.estado==='BORRADOR'}
 elegir(linea:number,doc:string,e:Event){const a=(e.target as HTMLInputElement).files?.[0];if(a)this.archivos[linea+doc]=a;else delete this.archivos[linea+doc]}
 listo(f:any){
  const p=this.docs.filter(d=>this.pendiente(f.documentos[d.id]));
  return p.length>0&&this.docs.every(d=>{const v=f.documentos[d.id];return v&&!v.estado.startsWith('DEVUELT')})&&p.every(d=>this.archivos[f.linea+d.id]);
 }
 abrir(d:any,linea:number){this.app[d.llave]=linea;this.app.ir(d.pagina)}
 enviar(f:any){
  const datos=new FormData();
  for(const d of this.docs){
   const v=f.documentos[d.id];if(!this.pendiente(v))continue;
   datos.set(d.id,this.archivos[f.linea+d.id]);datos.set(d.id+'Revision',String(v.revision));
  }
  this.app.ejecutar(async()=>{
   this.filas=await this.app.api(this.base+'/linea/'+f.linea,datos);this.archivos={};
   this.app.aviso('Documentos de la necesidad '+f.idNecesidad+' enviados.');
  });
 }
}

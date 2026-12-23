import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

@Component({selector:'app-paa',standalone:true,imports:[CommonModule,FormsModule,TableModule],
 templateUrl:'./paa.html',styleUrl:'./paa.css'})
export class Paa implements OnInit {
 @Input() app:any;
 datos:any;registro:any={};archivo:File|null=null;linea='';mostrar=false;
 get corte(){return this.datos?.corte}
 get base(){return '/'+this.app.y+'/paa'}
 get edita(){return ['OAP','DAC'].includes(this.app.yo.rol)}
 get detalle(){return this.corte.detalle.filter((r:any)=>r.linea===this.linea)}
 ngOnInit(){this.consultar(0)}
 consultar(v:number){
  if(!this.app.descartar())return;
  this.app.ejecutar(async()=>this.recibir(await this.app.api(this.base+'?version='+v)));
 }
 recibir(x:any){
  this.datos=x;this.registro={};this.linea='';this.archivo=null;this.mostrar=false;this.app.changesOff()
 }
 elegir(e:Event){this.archivo=(e.target as HTMLInputElement).files?.[0]||null;this.app.changes()}
 abrir(l:string){this.linea=this.linea===l?'':l}
 guardar(){
  if(!this.archivo)return;
  const d=new FormData();
  d.set('archivo',this.archivo);d.set('huella',this.corte.huella);d.set('anterior',String(this.corte.soportes.length));
  for(const k of ['referencia','motivo','fecha','cotejado'])d.set(k,String(this.registro[k]??''));
  this.app.ejecutar(async()=>{
   this.recibir(await this.app.api(this.base+'/'+this.corte.version+'/aprobacion',d));
   this.app.aviso('Se registró el soporte de aprobación de la versión '+this.corte.version+'.')
  })
 }
}

import {Component,Input,OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {TableModule} from 'primeng/table';

@Component({selector:'app-presupuesto',standalone:true,imports:[CommonModule,FormsModule,TableModule],templateUrl:'./presupuesto.html'})
export class Presupuesto implements OnInit{
 @Input() app:any;
 e:any; inf:any; historial:any[]=[]; seleccion=0; motivo=''; soporte=''; buscar=''; actual:any;
 pestana='Balance'; tab=['Balance','Fuentes y partidas','Distribución','Conformidades'];
 titulos=['Presupuesto nacional','Liquidación y anexo','Adopción CNSC','Desagregación CNSC'];
 get edita(){return ['OAP','DAC'].includes(this.app.yo.rol)}
 get base(){return '/'+this.app.y}
 get a(){return this.e.actos[this.seleccion]}
 get pendientes(){return this.inf.cierres.filter((c:any)=>!c.lista).length}
 get asignables(){return this.app.lista.filter((n:any)=>n.estado==='PRIORIZADA')}
 get regs(){return this.a.partidas.filter((p:any)=>[p.codigo,p.nombre,p.recurso].join(' ').toLowerCase().includes(this.buscar.trim().toLowerCase()))}
 get techos(){return this.inf.techos.filter((p:any)=>(p.rubro+' '+p.nombre).toLowerCase().includes(this.buscar.trim().toLowerCase()))}
 get avalado(){return this.inf.conformidades.some((c:any)=>c.rol===this.app.yo.rol)}
 get pdf(){return '/api'+this.base+'/pdf/'}
 get firmaPendiente(){return this.e.actos.slice(0,2).some((a:any)=>!a.verificado)}
 ngOnInit(){this.app.ejecutar(async()=>{this.recibir(await this.app.api(this.base+'/presupuesto'))})}
 recibir(x:any){this.e=x.expediente;this.actual=undefined;
  const grupos=new Map<number,any[]>();
  for(const d of this.e.distribucion){const a=grupos.get(d.id)||[];a.push(d);grupos.set(d.id,a)}
  for(const [id,a] of grupos)if(a.length===1&&a[0].futura==null)a[0].futura=this.fuente(id)?.futura||0;
  this.inf=x.informe;this.historial=x.historial;this.motivo='';this.soporte='';this.app.changesOff()}
 sucio(){if(this.edita)this.app.changes()}
 ir(t:string){this.pestana=t;this.buscar=''}
 partida(p:any){return p.codigo+'|'+p.recurso}
 padre(clase:string){return this.e.actos[this.seleccion-1]?.partidas.filter((x:any)=>x.clase===clase)}
 invalidar(){this.a.verificado=false;this.sucio()}
 nueva(){this.a.partidas.push({clase:'GASTO',codigo:'',recurso:'20',valor:0,nombre:'',padre:'',pagina:''});this.buscar='';this.invalidar()}
 quitar(lista:any[],x:any){lista.splice(lista.indexOf(x),1);this.sucio()}
 preparar(){
  this.a.partidas=this.e.actos[this.seleccion-1].partidas.map((p:any)=>({...p,pagina:'',padre:this.partida(p)}));this.invalidar()
 }
 cargar(ev:Event){
  let file=(ev.target as HTMLInputElement).files?.[0];if(!file)return;
  const f=new FormData();f.set('archivo',file);const a=this.a;
  this.app.ejecutar(async()=>{const data=await this.app.api(this.base+'/pdf/'+a.tipo,f);Object.assign(a,data,{verificado:false,url:'',cotejo:''});this.sucio();this.app.aviso('PDF recibido. Coteje los valores y guarde la revisión.')})
 }
 guardar(){
  if(this.inf.conformidades.length&&!confirm('El ajuste exigirá dos nuevas conformidades. ¿Guardar otra revisión?'))return;
  this.app.ejecutar(async()=>{this.recibir(await this.app.api(this.base+'/presupuesto',{...this.e,motivo:this.motivo}));this.app.aviso('Revisión guardada. Se actualizaron las diferencias y los saldos.')})
 }
 aval(){this.app.ejecutar(async()=>{this.recibir(await this.app.api(this.base+'/conformidad',{soporte:this.soporte,huella:this.inf.huella}));this.app.aviso('Conformidad registrada para esta revisión.')})}
 asignar(n:any){
  const previas=this.e.distribucion.filter((d:any)=>d.id===n.id);
  const libre=n.actual-previas.reduce((t:number,d:any)=>t+Number(d.valor),0);
  if(previas.length===1&&previas[0].futura==null)previas[0].futura=n.futura||0;
  const futura=Math.max(0,(n.futura||0)-previas.reduce((t:number,d:any)=>t+Number(d.futura||0),0));
  this.e.distribucion.push({id:n.id,revision:n.revision,linea:n.idPaa||'',futura,valor:Math.max(0,libre),rubro:'',proyecto:'',justificacion:'',soporteVF:''});this.sucio()
 }
 fuente(id:number){return this.app.lista.find((n:any)=>n.id===id)}
 agregarOtro(){this.e.otros.push({rubro:'',valor:0,soporte:''});this.sucio()}
 proyecto(i:number){
  this.app.ejecutar(async()=>{
   const r=await fetch('/api'+this.base+'/proyecto/'+this.e.actos[i].tipo);
   if(!r.ok)throw Error((await r.json().catch(()=>({}))).mensaje||'Revise los antecedentes del proyecto.');
   let l=document.createElement('a');l.href=URL.createObjectURL(await r.blob());l.download='PROYECTO-'+this.e.actos[i].tipo+'-'+this.app.y+'.docx';l.click();setTimeout(()=>URL.revokeObjectURL(l.href),3000)
  })
 }
 exportar(){
   const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([JSON.stringify({vigencia:this.app.y,revision:this.e.revision,cuadre:this.inf,distribucion:this.e.distribucion},null,2)],{type:'application/json'}));a.download='Cuadre-'+this.app.y+'-r'+this.e.revision+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(a.href),3000)
 }
}

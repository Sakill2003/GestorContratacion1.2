import {Component, HostListener, Input, OnChanges, OnDestroy} from '@angular/core';
import {FormsModule} from '@angular/forms';

interface Referencia {revision:number;smmlv:number;norma:string}

@Component({
  selector:'app-salario',standalone:true,imports:[FormsModule],
  template:`
    <section class="panel" aria-labelledby="titulo-salario">
      <div class="kicker">Sala Plena · {{vigencia}}</div>
      <h2 id="titulo-salario">Salario mínimo mensual legal vigente</h2>
      @if(registro;as r){
        <div class="heading">
          <div>
            @if(r.smmlv){
              <strong>{{app.cop(r.smmlv)}}</strong>
              <small>{{r.norma}} · Versión {{r.revision}}</small>
            }@else{
              <strong>Pendiente de registro</strong>
              <small>Se requiere para verificar el tope de autorización de Sala Plena.</small>
            }
          </div>
          <button [disabled]="app.cargando||app.cambios" (click)="abrir(editor,r)">
            {{r.smmlv?'Modificar salario mínimo':'Registrar salario mínimo'}}
          </button>
        </div>
        @if(app.cambios){<p class="muted">Guarde o descarte los cambios de honorarios antes de editar el salario.</p>}
      }@else if(error){
        <p role="alert" class="warn">{{error}}</p>
        <button (click)="consultar()" [disabled]="app.cargando">Reintentar consulta</button>
      }@else{<p role="status">Consultando la referencia salarial…</p>}
    </section>
    <dialog #editor aria-labelledby="registro-salario" (cancel)="$event.preventDefault();cerrar()">
      <h2 id="registro-salario">Salario mínimo de {{vigencia}}</h2>
      <p>Verifique el acto oficial y el valor en pesos enteros para esta vigencia.</p>
      <fieldset [disabled]="guardando">
        <label>Salario mínimo mensual (COP)
          <input type="number" required inputmode="numeric" step="1" min="1" max="6004799503160" [(ngModel)]="valor">
        </label>
        @if(valorValido){<small>{{app.cop(valor)}}</small>}
        @else if(valor!==null){<small role="alert">Indique un valor positivo en pesos enteros.</small>}
        <label>Acto que fija el salario mínimo
          <input type="text" required minlength="6" maxlength="500" [(ngModel)]="norma" placeholder="Número y fecha del acto oficial">
        </label>
        <small>Identifique la norma con al menos 6 caracteres.</small>
        @if(registro?.smmlv){
          <p class="warn">Si modifica esta referencia, Jurídica deberá revisar nuevamente los controles de la vigencia.</p>
        }
        @if(error){<p class="warn" role="alert">{{error}}</p>}
        <div class="actions">
          <button (click)="cerrar()">Cancelar</button>
          <button class="primary" [disabled]="!modificado||!valorValido||norma.trim().length<6" (click)="guardar()">Guardar salario mínimo</button>
        </div>
      </fieldset>
    </dialog>
  `,
  styles:[`
    :host{display:block;overflow-wrap:anywhere}
    .heading{margin-bottom:0}
    strong{font-size:1.1rem;color:var(--green);font-variant-numeric:tabular-nums}
    small{margin-top:5px}
    dialog{max-width:min(500px,94vw);width:100%;max-height:92dvh;padding:22px;border:0;border-radius:14px;color:var(--navy);box-shadow:0 12px 50px #102d4730}
    dialog::backdrop{background:#102d4770}
    label{margin-top:16px}
    .actions{margin-top:22px;justify-content:flex-end}
  `]
})
export class Salario implements OnChanges,OnDestroy {
  @Input({required:true}) app:any;
  @Input({required:true}) vigencia!:number;
  registro?:Referencia;
  valor:number|null=null;
  norma='';
  error='';
  guardando=false;
  private secuencia=0;
  private modal?:HTMLDialogElement;
  get ruta(){return '/'+this.vigencia+'/smmlv'}
  get valorValido(){return this.valor!==null&&Number.isSafeInteger(this.valor)&&this.valor>0&&this.valor<=6004799503160}
  get modificado(){return (this.valor||0)!==(this.registro?.smmlv||0)||this.norma.trim()!==(this.registro?.norma||'')}
  ngOnChanges(){if(this.app.admin)void this.consultar()}
  ngOnDestroy(){this.secuencia++;this.modal?.close()}
  @HostListener('window:beforeunload',['$event'])
  advertir(ev:BeforeUnloadEvent){
    if(this.modal?.open&&(this.modificado||this.guardando)){ev.preventDefault();ev.returnValue=true}
  }
  async consultar(){
    const n=++this.secuencia;
    this.registro=undefined;
    this.error='';
    try{
      const r=await this.app.api(this.ruta);
      if(n===this.secuencia)this.registro=r;
    }catch(e:any){if(n===this.secuencia)this.error=e.message||'No fue posible consultar el salario mínimo.'}
  }
  abrir(modal:HTMLDialogElement,r:Referencia){
    this.error='';
    this.valor=r.smmlv||null;
    this.norma=r.norma||'';
    this.modal=modal;
    modal.showModal();
  }
  cerrar(){
    if(this.guardando||this.modificado&&!confirm('¿Descartar los cambios del salario mínimo?'))return;
    this.error='';
    this.modal?.close();
  }
  async guardar(){
    if(!this.registro||this.guardando||!this.modificado||!this.valorValido||this.norma.trim().length<6)return;
    const n=this.secuencia;
    this.error='';
    this.guardando=true;
    try{
      const r=await this.app.api(this.ruta,{revision:this.registro.revision,smmlv:this.valor,norma:this.norma.trim()});
      if(n!==this.secuencia)return;
      this.registro=r;
      this.modal?.close();
      this.app.aviso('Salario mínimo registrado para '+this.vigencia+'.');
    }catch(e:any){if(n===this.secuencia)this.error=e.message||'No se pudo guardar la referencia.'}
    finally{this.guardando=false}
  }
}

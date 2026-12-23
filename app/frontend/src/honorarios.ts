import { Component, EventEmitter, Input, OnChanges, Output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { InputNumberModule } from 'primeng/inputnumber';

type Modo = 'TABLA' | 'PROYECCION';
interface Tarifa {
  codigo: string;
  perfil: string;
  mensual: number | null;
  formacion: string;
  experiencia: string;
  fuente?: string;
}

@Component({
  selector: 'app-honorarios',
  standalone: true,
  imports: [FormsModule, InputTextModule, InputNumberModule],
  template: `
    @if (ctx) {
      <section class="panel honorarios" aria-labelledby="titulo-honorarios">
        <div class="cabecera">
          <h2 id="titulo-honorarios">Honorarios de {{ ctx.vigencia }}</h2>
          <span class="estado" [class.pendiente]="!oficial">
            {{ oficial ? 'Tabla registrada' : proyectando ? 'Proyección temporal' : 'Falta la tabla' }}
          </span>
        </div>
        @if (oficial) {
          <p>{{ ctx.escenario?.referencia || base[0]?.fuente }}</p>
          <p class="muted">La columna I usa el valor bruto mensual de cada perfil. K redondea al millar superior antes de multiplicar por los meses.</p>
        } @else {
          <div class="warn" role="status">
            @if (proyectando) {
              <strong>Se usa la tabla de {{ ctx.base }} con un incremento de {{ porcentaje(ctx.escenario.incremento) }}.</strong>
              Solicite la tabla de {{ ctx.vigencia }} para actualizar las estimaciones.
              <p>{{ ctx.escenario.referencia }}</p>
            } @else {
              <strong>Falta la tabla de honorarios de {{ ctx.vigencia }}.</strong>
              @if (admin) {
                Registre los valores adoptados para habilitar el envío de necesidades de personal.
                @if (base.length) { Si aún no se han adoptado, puede proyectar con la tabla de {{ ctx.base }}. }
              } @else {
                Solicite al administrador la tabla de la vigencia o una proyección temporal. Puede guardar borradores de personal.
              }
            }
          </div>
          @if (admin && !modo) {
            <div class="actions">
              <button type="button" class="primary" (click)="iniciar('TABLA')">Registrar tabla de {{ ctx.vigencia }}</button>
              @if (base.length) {
                <button type="button" (click)="iniciar('PROYECCION')">
                  {{ proyectando ? 'Ajustar proyección' : 'Proyectar con la tabla de ' + ctx.base }}
                </button>
              }
            </div>
          }
        }

        @if (modo && admin && !oficial) {
          <div class="editor" (input)="editar()">
            <h3 class="modo-editor">{{ revision ? 'Revisar ' : '' }}{{ modo === 'TABLA' ? 'tabla de referencia' : 'proyección temporal' }} · {{ ctx.vigencia }}</h3>
            @if (!revision) {
              <div [class.grid]="modo === 'PROYECCION'">
                @if (modo === 'PROYECCION') {
                  <label>Incremento para E8 (%)
                    <input pInputText inputmode="decimal" [(ngModel)]="tasa" placeholder="Ej. 5,25" maxlength="9" />
                    <small class="muted">Hasta cuatro decimales. Para mantener la tarifa de {{ ctx.base }}, indique 0.</small>
                  </label>
                }
                <label>{{ modo === 'TABLA' ? 'Acto de adopción, fecha y artículo' : 'Soporte de la proyección' }}
                  <input pInputText [(ngModel)]="referencia" maxlength="500" />
                </label>
              </div>
              @if (modo === 'TABLA') {
                <p class="muted">
                  @if (base.length) { Se conservaron los perfiles de {{ ctx.base }} para su revisión. }
                  Verifique los requisitos y registre los valores brutos mensuales en pesos enteros.
                </p>
                <details>
                  <summary>Pegar valores desde una hoja de cálculo</summary>
                  <p>Copie dos columnas sin encabezado, una con el código existente y otra con el valor en pesos enteros. Use una fila por perfil.</p>
                  <textarea rows="3" aria-label="Códigos e importes separados por tabulaciones" [(ngModel)]="bloque"></textarea>
                  <button type="button" (click)="aplicarValores()">Aplicar valores al borrador</button>
                  <p role="status">{{ avisoPegado }}</p>
                </details>
                @for (fila of filas; track fila; let i = $index) {
                  <div class="fila" role="group" [attr.aria-label]="'Perfil ' + (i + 1)">
                    <label>Código<input pInputText maxlength="15" [(ngModel)]="fila.codigo" /></label>
                    <label>Perfil<input pInputText [(ngModel)]="fila.perfil" /></label>
                    <label [attr.for]="'hon-' + i">Mensual (COP)
                      <p-inputnumber [inputId]="'hon-' + i" locale="es-CO" [fluid]="true" [maxFractionDigits]="0"
                        [(ngModel)]="fila.mensual" />
                    </label>
                    <label class="amplio">Formación o alternativa<textarea rows="2" [(ngModel)]="fila.formacion"></textarea></label>
                    <label class="amplio">Experiencia mínima<textarea rows="2" [(ngModel)]="fila.experiencia"></textarea></label>
                    <button type="button" class="quitar" [attr.aria-label]="'Quitar perfil ' + (fila.codigo || (i + 1))"
                      (click)="filas.splice(i, 1); editar()">Quitar</button>
                  </div>
                }
                <button type="button" [disabled]="filas.length >= 200" (click)="agregar(); editar()">Añadir perfil</button>
              }
              @if (error) { <p class="warn" role="alert">{{ error }}</p> }
              <div class="actions">
                <button type="button" class="primary" (click)="revisar()">Revisar antes de guardar</button>
                <button type="button" (click)="cancelar()">Cancelar</button>
              </div>
            } @else {
              <p>{{ referencia }}</p>
              @if (modo === 'PROYECCION') {
                <p>Se usará la tabla de {{ ctx.base }} con un incremento del <strong>{{ porcentaje(incremento) }}</strong> en E8.</p>
              } @else {
                <p>Se registrarán <strong>{{ filas.length }} perfiles</strong>. Solo se admite una tabla oficial por año.</p>
              }
            }
          </div>
        }

        @if (!modo || revision) {
          @if (visibles.length) {
            <div class="cabecera lista">
              <h3>{{ modo === 'TABLA' ? 'Perfiles por registrar' : 'Perfiles de ' + ctx.base }} · {{ visibles.length }}</h3>
              @if (!revision) {
                <input type="search" pInputText [(ngModel)]="filtro" aria-label="Buscar código o perfil" placeholder="Buscar código o perfil" />
              }
            </div>
            @if (modo !== 'TABLA' && !oficial) {
              <p class="muted">Los importes de esta lista son los de {{ ctx.base }}. La proyección aplica el incremento al calcular el presupuesto.</p>
            }
            <table aria-label="Honorarios brutos mensuales por perfil">
              <thead><tr><th scope="col">Perfil</th><th scope="col" class="valor">Mensual (COP)</th>
                <th scope="col">Formación o alternativa</th><th scope="col">Experiencia mínima</th></tr></thead>
              <tbody>
                @for (fila of filtradas; track fila.codigo) {
                  <tr>
                    <td><strong>{{ fila.codigo }}</strong> {{ fila.perfil }}
                      @if (fila.fuente && fila.fuente !== ctx.escenario?.referencia) { <small class="muted">{{ fila.fuente }}</small> }
                    </td>
                    <td class="valor">{{ pesos.format(fila.mensual ?? 0) }}</td>
                    <td>{{ fila.formacion || 'Sin dato' }}</td><td>{{ fila.experiencia || 'Sin dato' }}</td>
                  </tr>
                } @empty {
                  <tr><td colspan="4">No hay perfiles que coincidan con la búsqueda.</td></tr>
                }
              </tbody>
            </table>
          }
          @if (revision && admin && !oficial) {
            <div class="warn" role="alert">
              Al confirmar se recalculan los borradores de personal de {{ ctx.vigencia }} y se devuelven las necesidades enviadas y priorizadas para su revisión.
            </div>
            <div class="actions">
              <button type="button" class="primary" (click)="confirmar()">
                {{ modo === 'TABLA' ? 'Confirmar tabla' : 'Confirmar proyección' }} de {{ ctx.vigencia }}
              </button>
              <button type="button" (click)="revision = false">Volver a editar</button>
            </div>
          }
        }
      </section>
    }
  `,
  styles: [`
    :host {display:block; min-width:0}
    .honorarios {overflow-wrap:anywhere; container-type:inline-size}
    .cabecera {display:flex; flex-wrap:wrap; align-items:center; justify-content:space-between; gap:.7rem}
    .cabecera :is(h2,h3) {margin:0}
    .estado {border-radius:2rem; padding:.35rem .8rem; background:#e1f5ee; color:#095847; font-size:.84rem; font-weight:700}
    .estado.pendiente {background:#fff1cf; color:#74450a}
    .actions, .warn, .lista, details {margin-block:1rem}
    .actions {flex-wrap:wrap}
    .warn p {margin-bottom:0}
    .editor {padding:1rem; border:1px solid #bed6db; border-radius:.75rem; margin-top:1rem; background:#f7fbfb}
    .editor h3 {margin-top:0}
    .modo-editor::first-letter {text-transform:uppercase}
    .editor label {display:grid; align-content:start; gap:.35rem; font-size:.85rem; min-width:0}
    .editor input, .editor textarea, p-inputnumber {width:100%; min-width:0; box-sizing:border-box}
    .editor textarea {resize:vertical; font:inherit; font-weight:400; padding:.52rem; background:white; color:#173955; border:1px solid #bdcfd8; border-radius:.4rem}
    .fila {display:grid; grid-template-columns:5.2rem 1fr 9rem 1.25fr 1.25fr auto; gap:.7rem; align-items:start;
           border-top:1px solid #d2e4e6; padding-block:.9rem}
    .fila button {align-self:center; color:#8b302b; background:#fff; border:1px solid #d4baba}
    summary {color:#00665e; cursor:pointer; font-weight:650}
    .lista input {width:min(18rem,100%)}
    table {width:100%; border-collapse:collapse; font-size:.9rem}
    th, td {padding:.8rem; vertical-align:top; text-align:left; white-space:normal; overflow-wrap:anywhere}
    td:first-child {color:#143552; font-weight:600}
    td strong {color:#00675b; margin-right:.3rem}
    td small {display:block; margin-top:.22rem; font-weight:400; line-height:1.4}
    .valor {font-variant-numeric:tabular-nums; text-align:right; font-weight:700; white-space:nowrap}
    @container (max-width: 58rem) {
      .fila {grid-template-columns:6rem 1fr 9rem}
      .fila label:nth-child(4) {grid-column:span 2}
      .fila button {justify-self:start}
    }
    @container (max-width: 40rem) {
      table,tbody {display:block; min-width:0}
      thead {position:absolute; width:1px; height:1px; overflow:hidden; clip-path:inset(50%)}
      tr {display:grid; grid-template-columns:1fr auto; gap:.35rem; padding:.8rem 0; border-top:1px solid #d2e4e6}
      td {padding:0; border:none; display:block}
      td:nth-child(n+3) {grid-column:1/-1}
      td:nth-child(3)::before {content:'Formación · '; font-weight:600}
      td:nth-child(4)::before {content:'Experiencia · '; font-weight:600}
      .editor .grid {grid-template-columns:1fr}
      .fila {grid-template-columns:1fr 1fr}
      .fila label:nth-child(n+2) {grid-column:1/-1}
      .fila button {grid-area:1/2; justify-self:end}
    }
  `]
})
export class Honorarios implements OnChanges {
  @Input() ctx: any;
  @Output() guardar = new EventEmitter<any>();
  @Output() cambios = new EventEmitter<boolean>();
  private modificado = false;
  readonly pesos = new Intl.NumberFormat('es-CO', {style: 'currency', currency: 'COP', maximumFractionDigits: 0});
  private readonly formatoTasa = new Intl.NumberFormat('es-CO', {style: 'percent', maximumFractionDigits: 4});
  modo: Modo | null = null;
  revision = false;
  filas: Tarifa[] = [];
  referencia = '';
  filtro = '';
  tasa = '';
  bloque = '';
  error = '';
  avisoPegado = '';

  get admin() { return this.ctx?.rol === 'ADMIN'; }
  get base(): Tarifa[] { return this.ctx?.tarifas ?? []; }
  get oficial() { return Number(this.ctx?.base) === Number(this.ctx?.vigencia) && this.base.length > 0; }
  get proyectando() { return !this.oficial && !!this.ctx?.escenario && this.ctx.escenario.definido !== false; }
  get incremento() { return Math.round(Number(this.tasa.replace(',', '.')) * 10000) / 1000000; }
  get visibles() { return this.modo === 'TABLA' ? this.filas : this.base; }
  get filtradas() {
    const normalizar = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
    const buscar = normalizar(this.filtro.trim());
    return this.visibles.filter(f => normalizar(f.codigo + ' ' + f.perfil).includes(buscar));
  }

  ngOnChanges() {
    this.modificado = false;
    this.modo = null;
    this.revision = false;
    this.filtro = '';
  }

  porcentaje(tasa: number) { return this.formatoTasa.format(Number(tasa)); }

  editar() {
    if (!this.modificado) this.cambios.emit(true);
    this.modificado = true;
    this.error = '';
  }

  cancelar() {
    if (this.modificado && !confirm('¿Descartar los cambios de honorarios sin guardar?')) return;
    this.modo = null;
    this.modificado = false;
    this.cambios.emit(false);
  }

  iniciar(modo: Modo) {
    if (!this.admin || this.oficial) return;
    this.modo = modo;
    this.revision = false;
    this.referencia = this.filtro = this.bloque = this.error = this.avisoPegado = '';
    this.tasa = this.proyectando ? String(Math.round(Number(this.ctx.escenario.incremento) * 1000000) / 10000).replace('.', ',') : '';
    this.filas = this.base.map(({codigo, perfil, formacion, experiencia}) =>
      ({codigo, perfil, formacion: formacion ?? '', experiencia: experiencia ?? '', mensual: null}));
    if (!this.filas.length) this.agregar();
  }

  agregar() {
    this.filas.push({codigo: '', perfil: '', mensual: null, formacion: '', experiencia: ''});
  }

  aplicarValores() {
    const cambios = new Map<Tarifa, number>();
    const lineas = this.bloque.trim().split(/\r?\n/);
    for (let i = 0; i < lineas.length; i++) {
      const columnas = lineas[i].split('\t').map(c => c.trim());
      const candidatas = this.filas.filter(f => f.codigo.trim().toUpperCase() === columnas[0].toUpperCase());
      const monto = (columnas[1] || '').replace(/^\$\s*/, '');
      const n = Number(monto.replaceAll('.', ''));
      if (!columnas[0] || columnas.length !== 2 || candidatas.length !== 1 || cambios.has(candidatas[0])
          || !/^(?:\d+|\d{1,3}(?:\.\d{3})+)$/.test(monto) || !this.valido(n)) {
        this.avisoPegado = 'Revise el código y el valor de la fila ' + (i + 1) + '. Use un código único por perfil y un importe entero. No se aplicaron cambios.';
        return;
      }
      cambios.set(candidatas[0], n);
    }
    cambios.forEach((n, f) => f.mensual = n);
    this.editar();
    this.bloque = '';
    this.avisoPegado = cambios.size === 1 ? 'Se actualizó un valor del borrador.' : 'Se actualizaron ' + cambios.size + ' valores del borrador.';
    this.error = '';
  }

  private valido(n: number | null) {
    return n !== null && Number.isSafeInteger(n) && n > 0 && n < 10000000000000;
  }

  revisar() {
    if (!this.admin || this.oficial || !this.modo) return;
    this.error = '';
    this.referencia = this.referencia.trim();
    if (this.referencia.length < 5 || this.referencia.length > 500) {
      this.error = 'Indique el acto de adopción o soporte de la proyección con entre 5 y 500 caracteres.';
    } else if (this.modo === 'PROYECCION') {
      if (!this.base.length || !/^\d{1,4}([.,]\d{1,4})?$/.test(this.tasa.trim())) {
        this.error = 'Indique un porcentaje desde 0 hasta 9999,9999 con máximo cuatro decimales.';
      }
    } else {
      const usados = new Set<string>();
      if (!this.filas.length || this.filas.length > 200) this.error = 'Registre de 1 a 200 perfiles.';
      for (const [i, fila] of this.filas.entries()) {
        const codigo = fila.codigo.trim().toUpperCase();
        if (!/^[A-Z0-9_.-]{1,15}$/.test(codigo) || usados.has(codigo) || !fila.perfil.trim() || !this.valido(fila.mensual)) {
          this.error = 'Revise la fila ' + (i + 1) + '. Use un código único, el nombre del perfil y un valor positivo de hasta 13 dígitos en pesos enteros.';
          break;
        }
        usados.add(codigo);
        fila.codigo = codigo;
      }
      if (this.bloque.trim()) this.error = 'Aplique o borre los valores pegados antes de continuar.';
    }
    this.revision = !this.error;
  }

  confirmar() {
    if (!this.revision || !this.admin || this.oficial || !this.modo) return;
    const datos = {modo: this.modo, referencia: this.referencia};
    this.revision = false;
    this.guardar.emit(this.modo === 'TABLA'
      ? {...datos, tarifas: this.filas.map(f => ({...f}))}
      : {...datos, incremento: this.incremento});
  }
}

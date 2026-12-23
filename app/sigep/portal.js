// Se ejecuta únicamente en la pestaña que Talento Humano habilitó con el botón de la extensión.
function portalSigep(op,documento,origen,apartado=''){
  const norm=s=>String(s||'').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/\s+/g,' ').trim();
  const visible=x=>!!x&&x.getClientRects().length>0&&!x.closest('[hidden],[aria-hidden="true"]');
  const todos=(selector,en=document)=>Array.from(en.querySelectorAll(selector)).filter(visible);
  const texto=x=>norm(x.innerText||x.getAttribute('aria-label')||x.getAttribute('title')||x.value);
  const label=x=>norm([x.getAttribute('aria-label'),x.getAttribute('placeholder'),...(Array.from(x.labels||[]).map(l=>l.innerText))].join(' '));
  const ver=(x,re)=>[texto(x),norm(x.title),norm(x.getAttribute('aria-label')),norm(x.querySelector('img')?.alt)].some(t=>re.test(t));
  const unico=lista=>lista.length===1?lista[0]:null;
  const habilitado=x=>!!x&&!x.disabled&&x.getAttribute('aria-disabled')!=='true'&&!x.classList.contains('ui-state-disabled');
  const mismaVentana=x=>habilitado(x)&&['','_self','_parent','_top'].includes(norm(x.target||x.formTarget||x.form?.target));
  const paginada=tabla=>todos('.ui-paginator-next,.ui-paginator-prev,[aria-label="Siguiente"],[aria-label="Anterior"]',tabla.parentElement)
    .some(habilitado);
  const rotuloNumero=/\b(?:numero|nro\.?|no\.|n\.?[º°]) (?:de )?(?:documento|identificacion)\b/;
  const rotuloTipo=/\btipo (?:de )?(?:documento|identificacion)\b/;
  const cedula=/^(?:cedula de ciudadania|c\.?\s*c\.?)$/;
  const celdasVisibles=(tr,cantidad)=>{
    const lista=Array.from(tr.cells);
    // Si se ocultó toda una columna, también se omitió su encabezado.
    const columnas=lista.length===cantidad?lista:lista.filter(visible);
    return columnas.length===cantidad?columnas:[];
  };
  const error={error:'VERIFICAR_PANTALLA'},esperar={esperar:true};
  if(location.origin!==origen||location.port||!/^https:$/.test(location.protocol)||!/(^|\.)(funcionpublica|sigep)\.gov\.co$/.test(location.hostname)||
      todos('input[type=password]').length)return error;
  const cuerpo=norm(document.body.innerText);
  const gestion=/gestionar hoja de vida/.test(cuerpo);
  const campos=todos('input:not([type]),input[type=text],input[type=number],input[type=search]');
  const numero=unico(campos.filter(x=>rotuloNumero.test(label(x))));
  if(op==='habilitar'||op==='buscar'){
    if(!gestion||!numero||numero.disabled||numero.readOnly)return error;
    const contenedor=numero.form||document;
    const buscar=unico(todos('button,a,input[type=submit],input[type=button]',contenedor).filter(x=>ver(x,/^buscar$/)));
    if(!mismaVentana(buscar))return error;
    if(op==='habilitar')return {habilitado:true};
    if(!/^\d{1,20}$/.test(documento))return error;
    const tipos=todos('select',contenedor).filter(x=>rotuloTipo.test(label(x)));
    if(tipos.length){
      const sel=unico(tipos);
      if(!sel)return error;
      const opcion=unico([...sel.options].filter(x=>cedula.test(norm(x.text))));
      if(!opcion)return error;
      if(sel.value!==opcion.value){
        if(!habilitado(sel)||opcion.disabled)return error;
        sel.value=opcion.value;sel.dispatchEvent(new Event('change',{bubbles:true}));
        if(sel.value!==opcion.value)return error;
      }
    }
    numero.value=documento;numero.dispatchEvent(new Event('input',{bubbles:true}));numero.dispatchEvent(new Event('change',{bubbles:true}));
    if(numero.value!==documento)return error;
    buscar.click();return {buscado:true};
  }
  if(op==='resultado'){
    const filas=[];
    for(const tabla of todos('table')){
      const encabezados=todos('thead th',tabla).map(texto);
      const pos=encabezados.findIndex(h=>rotuloNumero.test(h));
      const tipo=encabezados.findIndex(h=>rotuloTipo.test(h));
      if(pos<0||tipo<0)continue;
      if(paginada(tabla))return error;
      for(const tr of todos('tbody tr',tabla)){
        const celdas=celdasVisibles(tr,encabezados.length);
        if(!visible(celdas[pos])||celdas[pos].innerText.trim().replace(/[ .]/g,'')!==documento)continue;
        if(!visible(celdas[tipo])||!cedula.test(texto(celdas[tipo])))continue;
        const nombre=celdas.filter((x,i)=>visible(x)&&/nombre|apellido/.test(encabezados[i])).map(x=>x.innerText.trim()).join(' ').trim();
        const boton=unico(todos('a,button',tr).filter(x=>ver(x,/^ver detalle(s)?( de (la )?hoja de vida)?$/)));
        filas.push({boton,nombre});
      }
    }
    if(!filas.length)return esperar;
    const elegido=unico(filas);
    if(!elegido?.nombre||!mismaVentana(elegido.boton))return error;
    elegido.boton.click();return {nombre:elegido.nombre};
  }
  if(!/hoja de vida|informacion personal|datos personales/.test(cuerpo))return esperar;
  // Verificar la identidad nuevamente en la vista de detalle. Nunca usar la cédula del filtro de búsqueda.
  const documentoEnDetalle=todos('td,dd,span,p,strong,div').some(x=>x.children.length===0&&
    /^(?:(?:cc|c[.]c[.]|cedula de ciudadania|numero de (?:documento|identificacion))[: ]*)?[\d .]+$/.test(texto(x))&&
    texto(x).replace(/\D/g,'')===documento&&!x.closest('tr')?.querySelector('a[title*="detalle" i]'))
    ||campos.some(x=>(x.readOnly||x.disabled)&&/documento|identificacion/.test(label(x))&&x.value.replace(/\D/g,'')===documento);
  if(!documentoEnDetalle||numero&&!numero.readOnly&&!numero.disabled)return esperar;
  if(op.startsWith('ver-')){
    const patron=op==='ver-formacion'?/^(educacion formal|formacion academica|estudios|educacion)$/:
       /^(experiencia laboral|experiencia profesional|experiencia laboral y docente)$/;
    const pestanas=todos('a,button,[role=tab]').filter(x=>ver(x,patron));
    if(!pestanas.length)return {abierto:false};
    // Algunos componentes dan el mismo rótulo al contenedor role=tab y a su enlace.
    const pestana=unico(pestanas.filter(x=>!pestanas.some(y=>x!==y&&x.contains(y))));
    if(pestanas.some(x=>!habilitado(x)))return error;
    if(!mismaVentana(pestana))return error;
    pestana.click();return {abierto:true};
  }
  const datos={formacion:[],experiencia:[]};
  let sinRegistros=false;
  // Conservar el significado de cada sí/no para la revisión de períodos y títulos.
  const celda=(x,titulo,tipo)=>{
    if(!visible(x))return '';
    const contenido=x.innerText.trim().replace(/\s+/g,' ');
    if(/^(?:codigo )?snies$/.test(titulo)){
      return tipo==='formacion'&&/^\d{1,6}$/.test(contenido)?'SNIES: '+contenido:'';
    }
    const valor=contenido.slice(0,240);
    if(/^funciones\b/.test(titulo)){
      return tipo==='experiencia'&&valor?'Funciones: '+valor:'';
    }
    const respuesta=norm(valor);
    if(respuesta==='si'||respuesta==='no'){
      const indicador=titulo.match(/\b(actual|graduad[oa]|validad[oa]|verificad[oa])\b/)?.[1];
      if(indicador){
        const rotulo=indicador==='actual'?'Actual':indicador[0].toUpperCase()+indicador.slice(1,-1)+'o';
        return rotulo+': '+(respuesta==='si'?'Sí':'No');
      }
    }
    return /nivel|educativo|titulo|programa|grado|estado|terminacion|graduad[oa]|fecha|periodo|cargo|empleo|experiencia|modalidad|actual|validad[oa]|verificad[oa]/.test(titulo)?valor:'';
  };
  for(const tabla of todos('table')){
    const titulos=todos('thead th',tabla).map(texto);
    const cab=titulos.join(' ');
    const tipo=/titulo|nivel (de )?(educativo|formacion)|programa academico/.test(cab)?'formacion':
      /cargo|empleo|empresa|funciones|entidad/.test(cab)&&/fecha|periodo/.test(cab)?'experiencia':null;
    if(!tipo)continue;
    if(paginada(tabla))return error;
    if(apartado===tipo&&todos('.ui-datatable-empty-message',tabla).length)sinRegistros=true;
    for(const tr of todos('tbody tr',tabla)){
      const fila=celdasVisibles(tr,titulos.length).map((x,i)=>celda(x,titulos[i],tipo)).filter(Boolean).join(' | ');
      if(fila&&!/@|https?:|\b\d{7,}\b/i.test(fila))datos[tipo].push(fila);
    }
  }
  return apartado&&!datos[apartado]?.length&&!sinRegistros?esperar:datos;
}

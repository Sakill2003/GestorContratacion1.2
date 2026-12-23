'use strict';
// node --test pruebas/portal.test.cjs
const test=require('node:test');
const assert=require('node:assert/strict');
const {documento,campos,controles,detalle,nodo,pagina,busqueda,fila,tabla,resultados,ficha}=require('./portal-ficticio.cjs');
const error={error:'VERIFICAR_PANTALLA'};
const espera={esperar:true};

test('habilitar no consulta y buscar conserva todos los dígitos de la cédula',()=>{
  const {ejecutar,numero,tipo,buscar}=busqueda();
  assert.deepEqual(ejecutar('habilitar',''),{habilitado:true});
  assert.equal(buscar.clics,0);
  assert.equal(numero.value,'');
  assert.deepEqual(ejecutar('buscar'),{buscado:true});
  assert.equal(tipo.value,'C');
  assert.deepEqual(tipo.eventos,[['change',true]]);
  assert.equal(numero.value,documento);
  assert.deepEqual(numero.eventos,[['input',true],['change',true]]);
  assert.equal(buscar.clics,1);
});

test('rechaza orígenes ajenos, conexión HTTP y pantallas de autenticación',()=>{
  for(const url of ['http://sigep.gov.co','https://sigep.gov.co.example.org','https://otrofuncionpublica.gov.co']){
    const p=pagina('Hoja de vida',url);
    assert.deepEqual(p.ejecutar('detalle'),error);
  }
  const {dom,ejecutar,buscar}=busqueda();
  dom['input[type=password]']=[nodo()];
  assert.deepEqual(ejecutar('buscar'),error);
  assert.equal(buscar.clics,0);
});

test('rechaza búsquedas ambiguas y documentos inválidos antes de hacer clic',()=>{
  const {dom,ejecutar,numero,tipo,buscar}=busqueda();
  for(const id of ['','123 456','CC123','1'.repeat(21)])assert.deepEqual(ejecutar('buscar',id),error);
  numero.readOnly=true;
  assert.deepEqual(ejecutar('buscar'),error);
  numero.readOnly=false;
  dom[campos].push(nodo('',{placeholder:'Número de documento'}));
  assert.deepEqual(ejecutar('buscar'),error);
  dom[campos].pop();
  numero.form.selectores[controles].push(nodo('Buscar'));
  assert.deepEqual(ejecutar('buscar'),error);
  numero.form.selectores[controles].pop();
  tipo.options.push({text:'CC',value:'2'});
  assert.deepEqual(ejecutar('buscar'),error);
  assert.equal(buscar.clics,0);
  assert.equal(numero.value,'');
});

test('solo abre el detalle único de la misma cédula, sin tocar otras acciones',()=>{
  const ver=nodo('',{title:'Ver detalles de la hoja de vida'});
  const otro=nodo('Ver detalle');
  const editar=nodo('Editar');
  const p=resultados(
    fila(['00001235','CC','Otra','Fila',''],[otro]),
    fila([documento,'Pasaporte','Otro','Tipo',''],[otro]),
    fila(['0000.1234','Cédula de ciudadanía','Persona','De Prueba',''],[ver,editar])
  );
  assert.deepEqual(p.ejecutar('resultado'),{nombre:'Persona De Prueba'});
  assert.equal(ver.clics,1);
  assert.equal(otro.clics,0);
  assert.equal(editar.clics,0);
});

test('espera resultados incompletos y rechaza filas o enlaces de detalle ambiguos',()=>{
  const ver=nodo('Ver detalle');
  const valores=[documento,'CC','Persona','Ficticia',''];
  const r=fila(valores,[ver]);
  assert.deepEqual(resultados(fila([documento])).ejecutar('resultado'),espera);
  assert.deepEqual(resultados(r,r).ejecutar('resultado'),error);
  assert.deepEqual(resultados(fila(valores,[ver,ver])).ejecutar('resultado'),error);
  assert.deepEqual(resultados(fila(valores,[nodo('Editar')])).ejecutar('resultado'),error);
  ver.target='_blank';
  assert.deepEqual(resultados(r).ejecutar('resultado'),error);
  assert.equal(ver.clics,0);
});

test('exige el documento en el detalle y evita confundir el filtro con la identidad',()=>{
  const {dom,ejecutar}=ficha();
  dom[detalle]=[nodo('CC 00001235')];
  assert.deepEqual(ejecutar('detalle'),espera);
  const campo=nodo('',{'aria-label':'Número de documento'});
  campo.value=documento;
  dom[campos]=[campo];
  dom[detalle]=[nodo(documento)];
  assert.deepEqual(ejecutar('detalle'),espera);
  dom[detalle]=[];
  campo.readOnly=true;
  assert.deepEqual(ejecutar('detalle'),{formacion:[],experiencia:[]});
});

test('extrae filas de formación y experiencia con los indicadores rotulados',()=>{
  const {dom,ejecutar}=ficha();
  dom.table=[
    tabla(['Título','Graduado','Validada','Correo'],[
      fila(['Especialización   en gestión','NO','no','oculto@example.org']),
      fila(['Profesional','Sí','Sí',''])
    ]),
    tabla(['Cargo','Fecha de inicio','Fecha fin','¿Empleo actual?','Verificado','Empresa'],[
      fila(['Analista','01/01/2024','','SI','No','Entidad ficticia']),
      fila(['Asesor','01/02/2022','31/12/2023','No','Sí',''])
    ])
  ];
  assert.deepEqual(ejecutar('detalle'),{
    formacion:['Especialización en gestión | Graduado: No | Validado: No','Profesional | Graduado: Sí | Validado: Sí'],
    experiencia:['Analista | 01/01/2024 | Actual: Sí | Verificado: No','Asesor | 01/02/2022 | 31/12/2023 | Actual: No | Verificado: Sí']
  });
});

test('omite filas con datos de contacto, números largos y columnas incompletas',()=>{
  const {dom,ejecutar}=ficha();
  dom.table=[tabla(['Título','Estado'],[
    fila(['correo@example.org','']),fila(['https://example.org','']),fila(['00001234','']),
    fila(['Incompleta']),fila(['Profesional','Completo'])
  ])];
  assert.deepEqual(ejecutar('detalle'),{formacion:['Profesional | Completo'],experiencia:[]});
});

test('rechaza una lectura parcial cuando hay páginas pendientes',()=>{
  const {dom,ejecutar}=ficha();
  dom.table=[tabla(['Título'],[fila(['Profesional'])],true)];
  assert.deepEqual(ejecutar('detalle'),error);
});

test('conserva el código SNIES exacto solo si tiene de uno a seis dígitos en formación',()=>{
  const {dom,ejecutar}=ficha();
  dom.table=[
    tabla(['Título','Código SNIES','Funciones'],[
      fila(['Técnico','000023','No incluir']),
      fila(['Profesional','12345','']),
      fila(['Tecnólogo','1234567','']),
      fila(['Bachiller','12 345','']),
      fila(['Especialista','123A',''])
    ]),
    tabla(['Nivel educativo','SNIES'],[fila(['Profesional','7'])]),
    tabla(['Cargo','Fecha','SNIES'],[fila(['Asesor','01/02/2020','12345'])])
  ];
  assert.deepEqual(ejecutar('detalle'),{
    formacion:['Técnico | SNIES: 000023','Profesional | SNIES: 12345','Tecnólogo','Bachiller','Especialista','Profesional | SNIES: 7'],
    experiencia:['Asesor | 01/02/2020']
  });
});

test('incluye solo funciones visibles en experiencia y conserva el filtro de datos de contacto',()=>{
  const {dom,ejecutar}=ficha();
  const oculto=fila(['Analista','03/01/2023','Función oculta']);
  oculto.cells[2].oculto=true;
  dom.table=[tabla(['Cargo','Fecha de inicio','Funciones'],[
    fila(['Profesional','15/01/2024','Revisar  procesos\ny estudios previos.']),
    oculto,
    fila(['Analista','03/01/2023','Contactar a ejemplo@example.org'])
  ])];
  assert.deepEqual(ejecutar('detalle'),{formacion:[],experiencia:[
    'Profesional | 15/01/2024 | Funciones: Revisar procesos y estudios previos.',
    'Analista | 03/01/2023'
  ]});
});

test('asocia la cédula con rótulos abreviados de identificación y respeta un selector bloqueado',()=>{
  const {ejecutar,numero,tipo,buscar}=busqueda();
  numero.getAttribute=k=>k==='aria-label'?'N.º de identificación':null;
  tipo.getAttribute=k=>k==='aria-label'?'Tipo de identificación':null;
  tipo.options[1].text='C.C.';
  tipo.disabled=true;
  tipo.value='P';
  assert.deepEqual(ejecutar('buscar'),error);
  assert.equal(buscar.clics,0);
  tipo.disabled=false;
  assert.deepEqual(ejecutar('buscar'),{buscado:true});
  assert.equal(tipo.value,'C');
});

test('alinea encabezados y datos visibles aunque haya una columna oculta al comienzo',()=>{
  const {dom,ejecutar}=ficha();
  const tr=fila(['Campo oculto','Profesional','004321']);
  const t=tabla(['Interno','Título','SNIES'],[tr]);
  tr.cells[0].oculto=true;
  t.selectores['thead th'][0].oculto=true;
  dom.table=[t];
  assert.deepEqual(ejecutar('detalle'),{formacion:['Profesional | SNIES: 004321'],experiencia:[]});
});

test('la pestaña y su enlace representan una sola acción pero dos enlaces distintos son ambiguos',()=>{
  const {dom,ejecutar}=ficha();
  const contenedor=nodo('Formación académica'),enlace=nodo('Formación académica');
  contenedor.contains=x=>x===enlace;
  dom['a,button,[role=tab]']=[contenedor,enlace];
  assert.deepEqual(ejecutar('ver-formacion'),{abierto:true});
  assert.equal(contenedor.clics,0);
  assert.equal(enlace.clics,1);
  dom['a,button,[role=tab]'].push(nodo('Estudios'));
  assert.deepEqual(ejecutar('ver-formacion'),error);
  assert.equal(enlace.clics,1);
});

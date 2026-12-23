import {test} from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync, readFileSync, readdirSync, rmdirSync, unlinkSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {runInNewContext} from 'node:vm';
import {preparar} from './preparar-sigep.mjs';

const host='gestion.entidad.test';
for(const puerto of ['','443','9443']){
  test('Extensión limitada al portal de prueba y al puerto '+(puerto||'por defecto'),t=>{
    const raiz=mkdtempSync(join(tmpdir(),'gestor-sigep-'));
    const destino=join(raiz,'extension');
    const origen='https://'+host+(puerto?':'+puerto:'');
    const esperado=new URL(origen).origin;
    assert.equal(preparar(origen+'/',destino),esperado);
    t.after(()=>{
      for(const n of readdirSync(destino)) unlinkSync(join(destino,n));
      rmdirSync(destino);rmdirSync(raiz);
    });
    const leer=n=>readFileSync(join(destino,n),'utf8');
    const m=JSON.parse(leer('manifest.json'));
    assert.equal(m.content_scripts.length,1);
    assert.deepEqual(m.content_scripts[0].matches,['https://'+host+':'+(puerto||443)+'/*']);
    assert.deepEqual(m.permissions,['activeTab','scripting','storage']);
    assert.equal(m.host_permissions,undefined);
    assert.equal(m.externally_connectable,undefined);
    assert.equal(leer('origen.js'),"const ORIGEN_GESTOR='"+esperado+"';\n");
    assert.deepEqual(readdirSync(destino).sort(),['gestor.js','manifest.json','operador.js','origen.js','portal.js']);
    assert.throws(()=>preparar(origen,destino),{code:'EEXIST'});
    for(const origenPagina of [esperado,'https://sub.'+host,'https://'+host+':8443','http://'+host]){
      let escucha=0;
      const ventana={addEventListener:()=>escucha++};
      runInNewContext(leer('origen.js')+leer('gestor.js'),{window:ventana,top:ventana,location:{origin:origenPagina}});
      assert.equal(escucha,origenPagina===esperado?1:0);
    }
  });
}
test('Rechaza orígenes ambiguos o con privilegios excesivos antes de escribir',()=>{
  const raiz=mkdtempSync(join(tmpdir(),'gestor-sigep-'));
  try {
    for(const s of ['*','<all_urls>','http://'+host,'https://*.'+host,'https://usuario@'+host,
      'https://localhost','https://127.0.0.1','https://'+host+'/ruta','https://'+host+'?token=1',
      'https://'+host+'#x','https://'+host+':0','https://'+host+':65536','https://'+host+'\n',
      'https://'+host+'.','https://mal..test','https://-mal.test','https://'+host+"';alert(1)"]){
      assert.throws(()=>preparar(s,join(raiz,'invalida')));
      assert.deepEqual(readdirSync(raiz),[]);
    }
  }finally{rmdirSync(raiz)}
});

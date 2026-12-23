package co.gov.cnsc.gestor;

import java.util.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.monto;

/** Comparación por imputación, sin sumar de nuevo los subtotales impresos. */
final class Cuadre {
 static final List<String> TIPOS=List.of("LEY","DECRETO","ADOPCION","DESAGREGACION");
 @SuppressWarnings("unchecked")
 static List<Map<String,Object>> filas(Map<String,Object> m,String k){
  Object x=m.get(k);if(x==null)return List.of();
  validar(x instanceof List<?> l && l.stream().allMatch(t->t instanceof Map), "Formato incorrecto de "+k);
  return (List<Map<String,Object>>)x;
 }
 static String llave(Map<String,Object> p){return texto(p,"codigo")+"|"+texto(p,"recurso");}
 static BigDecimal pesos(Object n){
  var v=monto(n);validar(v.signum()>=0&&v.stripTrailingZeros().scale()<=0&&v.compareTo(new BigDecimal("9007199254740991"))<=0,
     "Registre pesos enteros no negativos, sin redondear diferencias.");return v.setScale(0);
 }
 static final BigDecimal cero=BigDecimal.ZERO;
 static String fuente(String recurso){
  return switch(recurso){case "NACION","10"->"NACION";case "PROPIOS","20","21"->"PROPIOS";default->recurso;};
 }
 static boolean compatible(String nivel,String detalle){
  return nivel.equals("TOTAL")||nivel.equals(detalle)||nivel.equals(fuente(detalle));
 }
 static BigDecimal futura(Map<String,Object> d,Map<String,Object> necesidad,int cantidad){
  if(!texto(d,"futura").isBlank())return pesos(d.get("futura"));
  // En un reparto sin divisiones la única línea recibe L. En un reparto múltiple se especifica el importe.
  return cantidad==1?pesos(necesidad.get("futura")):cero;
 }
 static Map<String,Object> comparar(int y,Map<String,Object> exp,List<Map<String,Object>> ns,List<Map<String,Object>> cierres){
  List<String> motivos=new ArrayList<>(), cuentas=new ArrayList<>(), faltan=new ArrayList<>();
  var resumen=new ArrayList<Map<String,Object>>();
  var techos=new LinkedHashMap<String,Map<String,Object>>();
  Map<String,Map<String,Object>> mayores=Map.of();
  var actos=filas(exp,"actos");validar(actos.size()==4,"Se necesitan los cuatro apartados presupuestales.");
  int apto=0;
  for(int i=0;i<4;i++){
   String tipo=TIPOS.get(i);var a=actos.get(i);
   validar(tipo.equals(texto(a,"tipo")),"Orden incorrecto de los actos.");
   var detalle=filas(a,"partidas");var nivel=new LinkedHashMap<String,Map<String,Object>>();
   var imputado=new HashMap<String,BigDecimal>();var eq=new HashMap<String,BigDecimal>();
   BigDecimal ingreso=cero,gasto=cero,func=cero,inv=cero;
   if(!Boolean.TRUE.equals(a.get("verificado")))faltan.add(tipo);
   if(detalle.isEmpty())cuentas.add(tipo+" · Faltan las partidas de la sección 3801.");
   for(var l:detalle){
    String clave=llave(l), clase=texto(l,"clase"), cod=texto(l,"codigo"), recurso=texto(l,"recurso");
    validar(Set.of("INGRESO","GASTO").contains(clase)&&!cod.isEmpty()&&!recurso.isEmpty()&&!texto(l,"nombre").isBlank()&&!cod.contains("|")&&!recurso.contains("|"),tipo+" · Complete código, recurso y nombre de cada partida.");
    String k=clase+":"+clave;
    if(nivel.putIfAbsent(k,l)!=null)cuentas.add(tipo+" · Partida duplicada "+k);
    BigDecimal valor=pesos(l.get("valor"));
    boolean g=clase.equals("GASTO");
    if(g){
     gasto=gasto.add(valor);
     if(cod.startsWith("A"))func=func.add(valor);
     else if(cod.startsWith("C"))inv=inv.add(valor);
     else cuentas.add(tipo+" · Revise la clasificación "+cod);
     if(i==3)techos.put(clave,l);
    }else ingreso=ingreso.add(valor);
    eq.merge(fuente(recurso),g?valor:valor.negate(),BigDecimal::add);
    if(i>0){
     String padre=clase+":"+texto(l,"padre");var mayor=mayores.get(padre);
     if(mayor==null)cuentas.add(tipo+" · "+clave+" sin correspondencia en "+TIPOS.get(i-1)+".");
     else{
      if(!compatible(texto(mayor,"recurso"),recurso))cuentas.add(tipo+" · Fuente incompatible para "+clave);
      String grupo=texto(mayor,"codigo");
      if(g&&!cod.equals(grupo)&&!cod.startsWith(grupo+"-"))cuentas.add(tipo+" · El rubro "+cod+" no pertenece a "+grupo+".");
      imputado.merge(padre,valor,BigDecimal::add);
     }
    }
   }
   if(i>0&&!detalle.isEmpty())for(var m:mayores.entrySet()){
    var dif=pesos(m.getValue().get("valor")).subtract(imputado.getOrDefault(m.getKey(),cero));
    if(dif.signum()!=0)cuentas.add(tipo+" · "+m.getKey()+" · diferencia frente al superior de "+dif+" COP.");
   }
   if(!detalle.isEmpty()&&(gasto.signum()==0||ingreso.compareTo(gasto)!=0))cuentas.add(tipo+" · Ingresos menos gastos = "+ingreso.subtract(gasto)+" COP. Revise los totales.");
   for(var aux:eq.entrySet())if(aux.getValue().signum()!=0)cuentas.add(tipo+" · Diferencia de financiación "+aux.getKey()+": "+aux.getValue()+" COP.");
   resumen.add(Map.of("tipo",tipo,"ingresos",ingreso,"gastos",gasto,"funcionamiento",func,"inversion",inv,"filas",detalle.size()));
   if(cuentas.isEmpty())apto=i+1;
   mayores=nivel;
  }
  motivos.addAll(cuentas);
  if(!faltan.isEmpty())motivos.add("Faltan documentos cotejados para "+String.join(", ",faltan)+".");
  if(cierres.size()!=12||cierres.stream().map(x->texto(x,"sigla")).distinct().count()!=12)motivos.add("Se requieren los doce reportes de dependencias diferentes.");
  var pendientes=cierres.stream().filter(x->!Boolean.TRUE.equals(x.get("lista"))).map(x->texto(x,"sigla")).toList();
  if(!pendientes.isEmpty())motivos.add("Falta cerrar el reporte de "+String.join(", ",pendientes)+".");
  Map<String,BigDecimal> uso=new LinkedHashMap<>(), porLinea=new TreeMap<>();
  var necesarias=new LinkedHashMap<String,Map<String,Object>>();
  var vinculos=new LinkedHashMap<String,BigDecimal>();
  var futuros=new HashMap<String,BigDecimal>();
  var cantidad=new HashMap<String,Integer>();
  for(var d:filas(exp,"distribucion"))cantidad.merge(texto(d,"id"),1,Integer::sum);
  var reservas=new LinkedHashMap<String,BigDecimal>();
  BigDecimal k=cero,l=cero;
  for(var n:ns){
   if("ARCHIVADA".equals(n.get("estado")))continue;
   String id=texto(n,"id");
   if(!"PRIORIZADA".equals(n.get("estado"))){motivos.add("Necesidad "+id+" pendiente de decisión.");continue;}
   necesarias.put(id,n);
   if(Boolean.TRUE.equals(n.get("proyectada")))motivos.add("Necesidad "+id+" con tarifa provisional.");
   k=k.add(monto(n.get("actual")));l=l.add(monto(n.get("futura")));

   if(monto(n.get("diferencia")).signum()!=0||monto(n.get("actual")).add(monto(n.get("futura"))).compareTo(monto(n.get("total")))!=0)
    motivos.add("Necesidad "+id+" · inconsistencia de J o de T.");
  }
  if(necesarias.isEmpty())motivos.add("Todavía no hay necesidades priorizadas.");
  for(var d:filas(exp,"distribucion")){
   String id=texto(d,"id"),r=texto(d,"rubro"),linea=texto(d,"linea");
   var n=necesarias.get(id);var b=techos.get(r);
   if(n==null){motivos.add("Retire la imputación sin necesidad priorizada "+id+".");continue;}
   if(b==null){motivos.add("Necesidad "+id+" · rubro o recurso sin apropiación "+r+".");continue;}
   var v=pesos(d.get("valor"));
   BigDecimal vf=futura(d,n,cantidad.get(id));
   if(vf.signum()>0&&texto(d,"soporteVF").isBlank())
     motivos.add("Necesidad "+id+" · registre el soporte de vigencia futura de la línea "+linea+".");
   futuros.merge(id,vf,BigDecimal::add);
   if(!texto(d,"revision").equals(texto(n,"revision")))motivos.add("Necesidad "+id+" modificada. Actualice su distribución.");
   boolean inversion="INVERSION".equals(n.get("gasto"));String codigo=texto(b,"codigo");
   if(inversion!=codigo.startsWith("C-"))motivos.add("Necesidad "+id+" · gasto incompatible con "+r+".");
   if(!inversion&&!codigo.startsWith("A-02-"))motivos.add("Necesidad "+id+" · revise la clasificación. Para compras de funcionamiento se exige A-02.");
   if(texto(n,"tipo").equals("PERSONAL")&&codigo.startsWith("A-02-01"))motivos.add("Necesidad "+id+" · la partida de bienes no corresponde a un servicio personal.");
   String propuesto=texto(n,"rubro");
   if(!(codigo.equals(propuesto)||codigo.startsWith(propuesto+"-"))&&texto(d,"justificacion").isBlank())
      motivos.add("Necesidad "+id+" · explique la reclasificación de "+propuesto+" a "+r+".");
   if(inversion&&(!codigo.startsWith(texto(d,"proyecto")+"-")||texto(d,"proyecto").split("-").length<4))
      motivos.add("Necesidad "+id+" · coteje el código del proyecto de inversión con la partida.");
   if(linea.isBlank())motivos.add("Necesidad "+id+" · indique la agrupación PAA o NO APLICA.");
   if(linea.equalsIgnoreCase("NO APLICA")&&texto(d,"justificacion").isBlank())motivos.add("Necesidad "+id+" · motive la exclusión del PAA.");
   uso.merge(r,v,BigDecimal::add);vinculos.merge(id,v,BigDecimal::add);porLinea.merge(linea,v,BigDecimal::add);
  }
  for(var kv:necesarias.entrySet()){
   String id=kv.getKey();
   var pendienteVF=monto(kv.getValue().get("futura")).subtract(futuros.getOrDefault(id,cero));
   if(pendienteVF.signum()!=0)motivos.add("Necesidad "+id+" · diferencia de "+pendienteVF+" COP frente a L. Distribuya las vigencias futuras por línea y partida.");
   var falta=monto(kv.getValue().get("actual")).subtract(vinculos.getOrDefault(id,cero));
   if(falta.signum()!=0||!vinculos.containsKey(id))motivos.add("Necesidad "+id+" · diferencia sin conciliar de "+falta+" COP frente a K.");
  }
  for(var r:filas(exp,"otros")){
   var clave=texto(r,"rubro");
   if(!techos.containsKey(clave)||texto(r,"soporte").isBlank())motivos.add("Revise la afectación externa y el soporte de "+clave+".");
   reservas.merge(clave,pesos(r.get("valor")),BigDecimal::add);
  }
  var lineas=new ArrayList<Map<String,Object>>();
  for(var kv:techos.entrySet()){
   var clave=kv.getKey();var importe=pesos(kv.getValue().get("valor"));var usado=uso.getOrDefault(clave,cero);
   var reservado=reservas.getOrDefault(clave,cero);var saldo=importe.subtract(usado).subtract(reservado);
   if(saldo.signum()<0)motivos.add(clave+" · se supera el techo en "+saldo.negate()+" COP.");
   lineas.add(Map.of("rubro",clave,"nombre",texto(kv.getValue(),"nombre"),"techo",importe,"comprometidoPlan",usado,"otros",reservado,"saldo",saldo));
  }
  var out=new LinkedHashMap<String,Object>();out.put("cuadros",resumen);out.put("cuentas",cuentas);out.put("nivel",apto);
  out.put("alertas",motivos);out.put("techos",lineas);out.put("porLinea",porLinea);out.put("actual",k);out.put("futura",l);
  out.put("faltan",faltan);out.put("cierres",cierres);out.put("conciliable",motivos.isEmpty());return out;
 }
}

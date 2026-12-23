package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

class CdpTest {
    private static final String R20="C-0599-1000-1-01|20";
    private static final String R21="C-0599-1000-1-01|21";
    private static final String FUNC="A-02-02-02-008|20";
    private static BigDecimal cop(long n){return BigDecimal.valueOf(n);}
    private static Map<String,Object> plan(String rubro,String linea,int valor){
        return Map.of("id",77,"rubro",rubro,"linea",linea,"valor",valor,"soporteVF","Autorización prueba 1");
    }
    private static Map<String,Object> fila(String rubro,String linea,Object valor,String uso){
        return Map.of("rubro",rubro,"linea",linea,"valor",valor,"uso",uso);
    }
    private static Cdp.Cupo compartida(){
        var plan=List.of(plan(R20,"4",150),plan(R20,"4",50),plan(R21,"4",100),plan(R20,"5",20),
                plan(R20,"NO APLICA",10),
                Map.<String,Object>of("id",78,"rubro",R20,"linea","4","valor",800));
        var contratada=Map.<String,Object>of("rubro",R20,"linea","4","valor",70,"futura",10);
        return Cdp.calcularCupo("77",plan,List.of(Map.of("distribucion",List.of(contratada))),cop(330),cop(20));
    }
    @Test void variosContratosSeDescuentanDeSuNecesidadLineaYRubroConRecurso(){
        var c=compartida();
        assertEquals(cop(260),c.actual());
        assertEquals(cop(10),c.futura());
        assertEquals(Map.of(new Cdp.Linea(R20,"4"),cop(130),new Cdp.Linea(R21,"4"),cop(100),
                new Cdp.Linea(R20,"5"),cop(20)),c.porLinea());
        var d=Map.<String,Object>of("distribucion",List.of(fila(R20,"4",130,"1.3.8"),
                fila(R20,"5",0,""),fila(R21,"4",100,"1.3.10")));
        var validas=Cdp.validarDistribucion(d,c,cop(230),true);
        assertEquals(2,validas.size());
        assertEquals(R21,validas.getLast().get("rubro"));
        assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(231),true));
    }
    @Test void noCompensaExcesosDeUnPesoConOtraPartidaNiAdmiteRepetidas(){
        var c=compartida();
        var correcta=fila(R20,"4",30,"1.3.5");
        for(var filas:List.of(List.of(fila(R20,"4",131,"1.3.5")),List.of(fila(R21,"4",101,"1.3.5")),
                List.of(fila(R20,"5",21,"1.3.5")),List.of(correcta,correcta),List.of(fila(R20,"6",30,"1.3.5")),
                List.of(fila(R20,"NO APLICA",10,"1.3.5")),List.of(fila(FUNC,"4",100,"2.3.4")))){
            long total=filas.stream().mapToLong(f->(int)f.get("valor")).sum();
            assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(Map.of("distribucion",filas),c,cop(total),true));
        }
    }
    @Test void vigenciaFuturaTieneTopeIndependienteYExigeSoporte(){
        var c=compartida();
        var f=new HashMap<>(fila(R21,"4",30,"1.3.9"));
        f.put("futura",10);
        var d=Map.<String,Object>of("distribucion",List.of(f));
        assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(40),true));
        f.put("soporteVF",c.soportes().get(new Cdp.Linea(R21,"4")));f.put("recursoFuturo","21");
        assertEquals(cop(10),Cdp.validarDistribucion(d,c,cop(40),true).getFirst().get("futura"));
        f.put("futura",11);
        assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(41),true));
    }
    @Test void unContratoAnteriorQueYaExcedeElSaldoImpideReservarNuevamente(){
        var plan=List.of(plan(FUNC,"1",90),plan(FUNC,"2",90));
        for(String linea:List.of("1","3")){
            var otra=Map.<String,Object>of("distribucion",List.of(fila(FUNC,linea,91,"2.3.1")));
            var c=Cdp.calcularCupo("77",plan,List.of(otra),cop(180),cop(0));
            var d=Map.<String,Object>of("distribucion",List.of(fila(FUNC,"2",89,"2.3.2")));
            assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(89),false));
        }
    }
    @Test void funcionamientoConUsoExplicitoEnPesosEnteros(){
        var c=Cdp.calcularCupo("77",List.of(plan(FUNC,"1",90)),List.of(),cop(90),cop(0));
        for(String uso:List.of("","2.3.7","1.3.8","2.3.4")){
            var d=Map.<String,Object>of("distribucion",List.of(fila(FUNC,"1",90,uso)));
            if("2.3.4".equals(uso))assertEquals(1,Cdp.validarDistribucion(d,c,cop(90),false).size());
            else assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(90),false));
        }
        for(Object v:List.of("90.2",-90,0)){
            var d=Map.<String,Object>of("distribucion",List.of(fila(FUNC,"1",v,"2.3.4")));
            assertThrows(IllegalArgumentException.class,()->Cdp.validarDistribucion(d,c,cop(90),false));
        }
    }
    @Test void laFechaCorrespondeALaVigencia(){
        assertEquals(LocalDate.of(2028,2,29),Cdp.fecha("2028-02-29",2028));
        for(String s:List.of("2028-01-01","2026-12-31","2027-02-29",""))
            assertThrows(IllegalArgumentException.class,()->Cdp.fecha(s,2027));
    }
}

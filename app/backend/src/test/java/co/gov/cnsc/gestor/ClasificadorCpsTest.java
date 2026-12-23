package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

class ClasificadorCpsTest {
    private static final LocalDate CORTE=LocalDate.of(2027,1,10);
    private static final LocalDate HITO=LocalDate.of(2022,1,1);
    private static final List<Map<String,Object>> TECNICO=List.of(min("general",1),min("relacionada",1));
    private static final List<Map<String,Object>> PROFESIONAL=List.of(min("profesional",2),min("profesional relacionada",1));

    private static Map<String,Object> min(String tipo,int anios) {
        return Map.of("tipo",tipo,"anios",anios);
    }
    private static Map<String,Object> tramo(String tipo,int inicio,int dias) {
        LocalDate desde=HITO.plusDays(inicio);
        return new LinkedHashMap<>(Map.of("tipo",tipo,"desde",desde.toString(),"hasta",desde.plusDays(dias-1).toString(),
            "cotejado",true,"soporte","Certificado ficticio cotejado con las obligaciones A y B"));
    }
    private static Map<String,Object> calcular(List<Map<String,Object>> requisitos,List<Map<String,Object>> filas) {
        return ClasificadorCps.evaluar(requisitos,filas,CORTE,HITO);
    }
    @SuppressWarnings("unchecked")
    private static List<Map<String,Object>> partes(Map<String,Object> r){
        return (List<Map<String,Object>>)r.get("componentes");
    }

    @Test void dosBReservaLosDiasRelacionadosInclusoSiSeRecibePrimeroElComponenteGeneral(){
        var relacion=tramo("RELACIONADA",0,360);
        var general=tramo("GENERAL",360,360);
        var r=calcular(TECNICO,List.of(relacion,general));
        assertEquals("TIEMPO_CUBIERTO",r.get("estado"));
        assertEquals(720,r.get("dias"));
        assertEquals(720,r.get("diasAsignados"));
        assertEquals(360,r.get("diasCompartidos"));
        assertEquals(0,r.get("diasSimultaneos"));
        assertEquals(360,partes(r).getLast().get("diasAsignados"));
        assertEquals(r,calcular(TECNICO,List.of(general,relacion)));
        var sinLaboral=calcular(List.of(min("laboral",1),min("relacionada",1)),List.of(general,relacion));
        assertEquals("TIEMPO_INSUFICIENTE",sinLaboral.get("estado"));
        assertEquals(360,sinLaboral.get("diasFaltantes"));
        assertEquals(0,partes(sinLaboral).getFirst().get("diasAsignados"));
        assertEquals(360,partes(sinLaboral).getLast().get("diasAsignados"));
    }

    @Test void dosBNoDuplicaSimultaneosNiCuentaDosVecesUnDiaCompartido(){
        var r=calcular(TECNICO,List.of(tramo("RELACIONADA",0,360),tramo("GENERAL",0,360),
            tramo("RELACIONADA",0,360),tramo("LABORAL",359,360)));
        assertEquals("TIEMPO_INSUFICIENTE",r.get("estado"));
        assertEquals(719,r.get("dias"));
        assertEquals(360,r.get("diasSimultaneos"));
        assertEquals(719,r.get("diasAsignados"));
        assertEquals(1,r.get("diasFaltantes"));
        assertEquals(1,partes(r).getFirst().get("diasFaltantes"));
        assertEquals(0,partes(r).getLast().get("diasFaltantes"));
        var inverso=calcular(TECNICO.reversed(),List.of(tramo("RELACIONADA",0,360),tramo("GENERAL",359,360)));
        assertEquals(0,partes(inverso).getFirst().get("diasFaltantes"));
        assertEquals(1,partes(inverso).getLast().get("diasFaltantes"));
    }

    @Test void tresDRequiereComponenteRelacionadoInclusoCuandoElTotalEsSuficiente(){
        var r=calcular(PROFESIONAL,List.of(tramo("PROFESIONAL",0,1500),tramo("PROFESIONAL_RELACIONADA",0,359)));
        assertEquals(1500,r.get("dias"));
        assertEquals(1080,r.get("diasRequeridos"));
        assertEquals(1079,r.get("diasAsignados"));
        assertEquals(1,r.get("diasFaltantes"));
        assertEquals("TIEMPO_INSUFICIENTE",r.get("estado"));
        assertEquals("profesional relacionada",partes(r).getLast().get("tipo"));
        assertEquals(1,partes(r).getLast().get("diasFaltantes"));
        var total=calcular(PROFESIONAL,List.of(tramo("PROFESIONAL_RELACIONADA",0,1080)));
        assertEquals("TIEMPO_CUBIERTO",total.get("estado"));
        assertEquals(720,partes(total).getFirst().get("diasAsignados"));
        assertEquals(360,partes(total).getLast().get("diasAsignados"));
        var general=calcular(PROFESIONAL,List.of(tramo("RELACIONADA",0,1080)));
        assertEquals(0,general.get("dias"));
        assertEquals(1080,general.get("diasFaltantes"));
    }

    @Test void recortaHitoYCorteInclusivosSinReclasificarLosDiasDeAntes(){
        var r=ClasificadorCps.evaluar(PROFESIONAL,List.of(tramo("PROFESIONAL_RELACIONADA",-700,2200),
            tramo("LABORAL",0,5),tramo("PROFESIONAL",1080,3)),HITO.plusDays(1079),HITO);
        assertEquals(1080,r.get("dias"));
        assertEquals("TIEMPO_CUBIERTO",r.get("estado"));
        assertTrue(r.get("alertas").toString().contains("corte"));
        assertTrue(r.get("alertas").toString().contains("hito"));
        var uno=ClasificadorCps.evaluar(PROFESIONAL,List.of(tramo("PROFESIONAL",-50,300)),HITO,HITO);
        assertEquals(1,uno.get("dias"));
        var sinHito=ClasificadorCps.evaluar(PROFESIONAL,List.of(tramo("PROFESIONAL_RELACIONADA",0,1095)),CORTE,null);
        assertEquals("PENDIENTE",sinHito.get("estado"));
        assertEquals(0,sinHito.get("diasAsignados"));
        assertEquals(1,sinHito.get("pendientes"));
        var noProfesional=ClasificadorCps.evaluar(TECNICO,List.of(tramo("RELACIONADA",-720,720)),CORTE,null);
        assertEquals("TIEMPO_CUBIERTO",noProfesional.get("estado"));
    }

    @Test void clasificacionYExclusionRequierenCotejoYUnaJustificacion(){
        var noCotejado=tramo("LABORAL",0,400); noCotejado.put("cotejado","true");
        var faltaMotivo=tramo("RELACIONADA",0,500); faltaMotivo.put("soporte","  ");
        var excluida=tramo("EXCLUIDA",0,300);
        var sinCotejo=tramo("EXCLUIDA",0,300); sinCotejo.remove("cotejado");
        var r=calcular(TECNICO,List.of(noCotejado,faltaMotivo,excluida,sinCotejo,tramo("PENDIENTE",0,400)));
        assertEquals("PENDIENTE",r.get("estado"));
        assertEquals(4,r.get("pendientes"));
        assertEquals(0,r.get("dias"));
        assertFalse(r.toString().contains("Certificado ficticio"));
        assertFalse(r.toString().contains("2022-01-01"));
        assertFalse(r.containsKey("dictamen"));
        var conSuficiencia=calcular(TECNICO,List.of(tramo("RELACIONADA",0,720),noCotejado));
        assertEquals(0,conSuficiencia.get("diasFaltantes"));
        assertEquals("PENDIENTE",conSuficiencia.get("estado"));
        assertEquals("TIEMPO_INSUFICIENTE",calcular(TECNICO,List.of(excluida)).get("estado"));
        assertEquals("PENDIENTE",calcular(TECNICO,List.of()).get("estado"));
    }

    @Test void validaTiposFechasYAnios(){
        for(String valor:List.of("01/01/2023","2023-02-29","2099-01-01","0000-01-01")){
            var fila=tramo("LABORAL",0,1); fila.put("desde",valor);
            assertThrows(IllegalArgumentException.class,()->calcular(TECNICO,List.of(fila)));
        }
        assertThrows(IllegalArgumentException.class,()->calcular(TECNICO,List.of(tramo("CUALQUIERA",0,1))));
        assertThrows(IllegalArgumentException.class,()->calcular(List.of(min("pendiente",1)),List.of()));
        assertThrows(IllegalArgumentException.class,()->calcular(List.of(min("general",0)),List.of()));
        assertThrows(IllegalArgumentException.class,()->calcular(List.of(Map.of("tipo","general","anios",1.5)),List.of()));
        assertThrows(IllegalArgumentException.class,()->ClasificadorCps.evaluar(TECNICO,List.of(),null,null));
        assertThrows(IllegalArgumentException.class,()->ClasificadorCps.evaluar(TECNICO,List.of(),HITO,CORTE));
    }

    @Test void reconoceLosMinimosDelCatalogoCompletoYDistingueExencionDeLecturaPendiente() throws Exception {
        try(var in=getClass().getResourceAsStream("/tarifas.json")){
            var tarifas=new ObjectMapper().readValue(in,new TypeReference<List<Map<String,Object>>>(){});
            int verificadas=0;
            for(var perfil:tarifas){
                if(!Set.of(2026,2027).contains(perfil.get("vigencia")))continue;
                var lectura=VrmSigep.evaluar(perfil,Map.of(),CORTE);
                assertEquals(true,lectura.get("minimoConocido"));
                @SuppressWarnings("unchecked")
                var requisitos=(List<Map<String,Object>>)lectura.get("requisitos");
                var r=ClasificadorCps.evaluar(requisitos,List.of(tramo("PROFESIONAL_RELACIONADA",0,4000)),HITO.plusDays(3999),HITO);
                int anios=switch(perfil.get("codigo").toString()){
                    case "1A","2A","3A" -> 0;
                    case "3B" -> 1;
                    case "2B","3C" -> 2;
                    case "3D","3E" -> 3;
                    case "3F" -> 4;
                    case "3G","3H" -> 5;
                    case "3I" -> 6;
                    case "4A" -> 7;
                    case "4B" -> 8;
                    case "4C" -> 9;
                    default -> throw new AssertionError("Nivel inesperado");
                };
                assertEquals(anios*360,r.get("diasRequeridos"));
                assertEquals(anios*360,r.get("diasAsignados"));
                assertEquals(anios==0?"SIN_MINIMO":"TIEMPO_CUBIERTO",r.get("estado"));
                verificadas++;
            }
            assertEquals(30,verificadas);
        }
        for(String texto:List.of("","1 año de experiencia general y una duración por definir")){
            var lectura=VrmSigep.evaluar(Map.of("experiencia",texto),Map.of(),CORTE);
            assertEquals(false,lectura.get("minimoConocido"));
            assertEquals(List.of(),lectura.get("requisitos"));
        }
    }
}

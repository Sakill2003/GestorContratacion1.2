package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;

class VrmSigepTest {
    private static final LocalDate CORTE=LocalDate.of(2027,1,10);
    private static final Map<String,Object> PROFESIONAL=Map.of(
        "codigo","3E","perfil","3 Profesional E","formacion","Título profesional",
        "experiencia","1 año de experiencia profesional y 2 años de experiencia profesional relacionada");

    private static Map<String,Object> evaluar(String... experiencia) {
        return VrmSigep.evaluar(PROFESIONAL,Map.of("experiencia",List.of(experiencia)),CORTE);
    }

    @Test void uneTramosOrdenaDescuentaDuplicadosYCuentaFronteras() {
        var r=evaluar("2026-01-10 | 2026-01-20", "01/01/2026 | 10/01/2026",
            "01/01/2026 | 10/01/2026", "02/01/2026 | 05/01/2026",
            "21/01/2026 | 2026-01-21", "24/01/2026 | 24/01/2026");
        assertEquals(22,r.get("dias"));
        assertEquals(2,r.get("periodos"));
        assertEquals(6,r.get("filasConFechas"));
        assertTrue(r.get("alertas").toString().contains("superposiciones"));
        assertTrue(r.get("alertas").toString().contains("inferior"));
    }

    @Test void recortaEnCorteYExigeIndicadorExpresoDeVinculoActual() {
        var r=evaluar("Inicio 01/01/2027 | Actual: Sí", "2026-12-30 | 12/01/2027",
            "2027-01-11 | 2027-01-24","01/02/2026 |", "01/02/2026 | No actual",
            "01/01/2026 | Actualmente no", "01/02/2026 | actual: no", "01/02/2026 | Actual | No");
        assertEquals(12,r.get("dias"));
        assertEquals(2,r.get("filasConFechas"));
        assertEquals("2027-01-10",r.get("corte"));
        var mensajes=r.get("alertas").toString();
        assertTrue(mensajes.contains("actuales"));
        assertTrue(mensajes.contains("posterior al corte"));
        assertTrue(mensajes.contains("ambiguas"));
        assertThrows(IllegalArgumentException.class,()->VrmSigep.evaluar(PROFESIONAL,Map.of(),null));
    }

    @Test void validaBisiestosInversionesYFechasAmbiguas() {
        var r=evaluar("2024-02-28 | 01/03/2024","29/02/2025 | 01/03/2025",
            "31/01/2025 | 01/01/2025","01/01/2026 | 02/02/2026 | 03/03/2026",
            "01/01/2026 | 02/02/2026 | En curso", "00/00/2026 | 02/02/2026");
        assertEquals(3,r.get("dias"));
        assertEquals(1,r.get("filasConFechas"));
        assertTrue(r.get("alertas").toString().contains("inválidas o invertidas"));
    }

    @Test void noExponeTextosIdentificadoresFechasDeVinculosNiDeclaraAcreditacion() {
        var r=VrmSigep.evaluar(PROFESIONAL,Map.of(
            "formacion", List.of("NOMBRE FICTICIO | Título profesional | CI 0198765432"),
            "experiencia",List.of("EMPRESA FICTICIA | 2021-01-01 | ACTUALMENTE"),
            "documento","0198765432"),CORTE);
        for(var token:List.of("FICTICI","0198765432","2021-01-01","cumple","aprobado"))
            assertFalse(r.toString().contains(token));
        assertTrue(r.get("formacion").toString().contains("profesional"));
        assertTrue(r.get("experienciaAcreditada").toString().contains("Pendiente"));
        assertEquals(List.of(Map.of("anios",1,"tipo","profesional"),
            Map.of("anios",2,"tipo","profesional relacionada")),r.get("requisitos"));
        assertTrue(r.get("alertas").toString().contains("funciones"));
        assertFalse(r.get("alertas").toString().contains("inferior"));
    }

    @Test void noSustituyeTituloProfesionalPorTecnicoNiEspecializacionPorMaestria() {
        var perfil=new HashMap<>(PROFESIONAL);
        perfil.put("formacion","Título profesional y especialización");
        perfil.put("codigo","3F");
        var r=VrmSigep.evaluar(perfil,Map.of("formacion",List.of("Técnico profesional",
            "Maestría | Validado: No", "Especialización | en curso", "Universitario | Graduado: No")),CORTE);
        var mencion=r.get("formacion").toString();
        assertTrue(mencion.contains("técnico profesional"));
        assertTrue(mencion.contains("maestría"));
        assertFalse(mencion.contains("especialización"));
        assertTrue(r.get("alertas").toString().contains("sin validar"));
        assertTrue(r.get("alertas").toString().contains("requerido de profesional"));
        assertTrue(r.get("alertas").toString().contains("requerido de especialización"));
        assertEquals(0,r.get("dias"));
    }

    @Test void declaraLecturaInsuficienteSinInventarUnPerfil() {
        var r=VrmSigep.evaluar(null,null,CORTE);
        assertTrue(r.get("alertas").toString().contains("soportes"));
        assertTrue(r.get("resumen").toString().contains("por confirmar"));
        assertEquals(List.of(),r.get("requisitos"));
        assertEquals(0,r.get("dias"));
        var cambiado=new HashMap<>(PROFESIONAL);
        cambiado.put("experiencia","1 año de experiencia profesional y otra condición");
        var r2=VrmSigep.evaluar(cambiado,Map.of("experiencia",List.of("Fechas")),CORTE);
        assertEquals(List.of(),r2.get("requisitos"));
        assertTrue(r2.get("alertas").toString().contains("lectura manual"));
    }

    @Test void cotejaLasTreintaFilasDelCatalogoSinMezclarLasVigencias() throws Exception {
        try(var in=getClass().getResourceAsStream("/tarifas.json")) {
            var tarifas=new ObjectMapper().readValue(in,new TypeReference<List<Map<String,Object>>>(){});
            int verificadas=0;
            for(var tarifa:tarifas) {
                if(!Set.of(2026,2027).contains(tarifa.get("vigencia"))) continue;
                var r=VrmSigep.evaluar(tarifa,Map.of("formacion",
                    List.of("Bachiller","Tecnólogo","Profesional","Especialización")),CORTE);
                String alertas=r.get("alertas").toString();
                assertFalse(alertas.contains("lectura manual"),tarifa.toString());
                assertFalse(alertas.contains("No se reconoció"),tarifa.toString());
                if(tarifa.get("experiencia").equals("Sin experiencia"))
                    assertEquals(List.of(),r.get("requisitos"));
                else assertTrue(r.get("resumen").toString().contains(tarifa.get("experiencia").toString()));
                if(tarifa.get("codigo").equals("2B")) {
                    String tipo=tarifa.get("vigencia").equals(2026) ? "laboral" : "general";
                    assertTrue(r.get("resumen").toString().contains(tipo));
                    assertTrue(alertas.contains("alternativa técnica"));
                }
                verificadas++;
            }
            assertEquals(30,verificadas);
        }
    }
}

package co.gov.cnsc.gestor;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Pattern;

/** Lectura preliminar. Las filas de SIGEP no sustituyen los soportes ni la evaluación de TH. */
final class VrmSigep {
    private static final DateTimeFormatter FECHA_ES = DateTimeFormatter.ofPattern("dd/MM/uuuu")
        .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern FECHA = Pattern.compile(
        "(?<![\\p{L}\\d/\\-])(?:\\d{2}/\\d{2}/\\d{4}|\\d{4}-\\d{2}-\\d{2})(?![\\p{L}\\d/\\-])");
    private static final Pattern ACTUAL = Pattern.compile(
        "(?:^|\\|)\\s*(?:(?:fecha (?:de )?fin|hasta)\\s*:?\\s*)?(?:actual(?:mente)?|en curso|vigente|a la fecha|presente|(?:empleo )?actual\\s*:\\s*si)\\s*(?:\\|(?!\\s*no\\b)|$)");
    private static final Pattern REQUISITO = Pattern.compile(
        "([1-9]) anos? de experiencia (profesional relacionada|profesional|relacionada|general|laboral)");
    private static final Pattern PENDIENTE = Pattern.compile(
        "\\b(?:en curso|cursando|sin (?:grado|graduar|titulo)|no graduad[oa]|graduad[oa]\\s*[:|]\\s*no|incomplet[oa]|pendiente|no finalizad[oa]|suspendid[oa])\\b");
    private static final Pattern SIN_VALIDAR = Pattern.compile(
        "\\b(?:(?:validad[oa]|verificad[oa])\\s*[:|]\\s*no|no (?:validad[oa]|verificad[oa]))\\b");
    private record Periodo(LocalDate inicio, LocalDate fin) {
        int dias() { return Math.toIntExact(ChronoUnit.DAYS.between(inicio,fin)+1); }
    }
    private record Tiempo(int dias, int filas, int periodos) {}

    private VrmSigep() {}

    static Map<String,Object> evaluar(Map<String,Object> perfil, Map<String,Object> lectura, LocalDate corte) {
        if(corte==null) throw new IllegalArgumentException("Falta la fecha de corte de la lectura de SIGEP II.");
        if(perfil==null) perfil=Map.of();
        if(lectura==null) lectura=Map.of();
        var alertas=new ArrayList<String>();
        String codigo=Objects.toString(perfil.get("codigo"),"").strip().toUpperCase(Locale.ROOT);
        String nivel=codigo.matches("1A|2[AB]|3[A-I]|4[A-C]") ? "Perfil "+codigo : "Perfil por confirmar";
        if(nivel.equals("Perfil por confirmar")) alertas.add("Confirme el código del perfil del estudio y la tabla de su vigencia.");
        var experienciaVisible=filas(lectura,"experiencia");
        var formacionVisible=filas(lectura,"formacion");
        if(sinValidar(experienciaVisible) || sinValidar(formacionVisible))
            alertas.add("Hay registros marcados sin validar o verificar. Las fechas y menciones solo describen lo declarado.");
        var tiempo=contar(experienciaVisible,corte,alertas,new ArrayList<>());
        var estudios=formacion(normalizar(perfil.get("formacion")),formacionVisible,alertas);
        var requisitos=new ArrayList<Map<String,Object>>();
        String exigida=normalizar(perfil.get("experiencia"));
        String referencia=experiencia(exigida,tiempo.dias(),requisitos,alertas);
        boolean minimoConocido=exigida.equals("sin experiencia") || !requisitos.isEmpty();
        String duracion=tiempo.dias()+" días calendario sin duplicar hasta el "+FECHA_ES.format(corte);
        String propuesta=tiempo.dias()>0
            ? duracion+" según las fechas visibles. Pendiente de cotejo y clasificación por Talento Humano."
            : "Sin períodos computables en la lectura. Pendiente de cotejo por Talento Humano.";
        alertas.add("Talento Humano debe cotejar los soportes en SIGEP II y la evaluación del área con el estudio previo. Esta lectura no acredita idoneidad.");
        return Map.of("resumen",nivel+" · Revisión preliminar. "+referencia+" "+duracion+".",
            "dias",tiempo.dias(),"corte",corte.toString(),"filasConFechas",tiempo.filas(),"periodos",tiempo.periodos(),
            "alertas",List.copyOf(alertas),"formacion",estudios,"experienciaAcreditada",propuesta,
            "requisitos",List.copyOf(requisitos),"minimoConocido",minimoConocido);
    }

    private static List<?> filas(Map<String,Object> lectura, String clave) {
        return lectura.get(clave) instanceof List<?> lista ? lista : List.of();
    }

    private static boolean sinValidar(List<?> filas) {
        return filas.stream().anyMatch(fila->SIN_VALIDAR.matcher(normalizar(fila)).find());
    }

    private static String normalizar(Object valor) {
        if(!(valor instanceof String texto)) return "";
        return Normalizer.normalize(texto,Normalizer.Form.NFD).replaceAll("\\p{M}","")
            .toLowerCase(Locale.ROOT).replaceAll("[\\p{Z}\\s]+"," ").strip();
    }

    static List<List<String>> tramos(Map<String,Object> lectura,LocalDate corte){
        var intervalos=new ArrayList<List<String>>();
        contar(filas(lectura,"experiencia"),corte,new ArrayList<>(),intervalos);
        return intervalos;
    }
    private static Tiempo contar(List<?> filas, LocalDate corte, List<String> alertas, List<List<String>> intervalos) {
        var periodos=new ArrayList<Periodo>();
        int ambiguas=0, invalidas=0, posteriores=0, abiertos=0, recortados=0;
        for(var fila:filas) {
            String texto=normalizar(fila);
            var fechas=FECHA.matcher(texto).results().limit(3).map(m->m.group()).toList();
            boolean actual=ACTUAL.matcher(texto).find();
            if(fechas.size()!=(actual?1:2)) { ambiguas++; continue; }
            LocalDate inicio,fin;
            try {
                inicio=fecha(fechas.getFirst());
                fin=actual ? corte : fecha(fechas.getLast());
            } catch(DateTimeParseException e) { invalidas++; continue; }
            if(inicio.isAfter(corte)) { posteriores++; continue; }
            if(inicio.getYear()<1 || fin.isBefore(inicio)) { invalidas++; continue; }
            if(actual) abiertos++;
            if(fin.isAfter(corte)) { fin=corte; recortados++; }
            periodos.add(new Periodo(inicio,fin));
            intervalos.add(List.of(inicio.toString(),fin.toString()));
        }
        if(ambiguas>0) alertas.add("Filas de experiencia con fechas incompletas o ambiguas excluidas del cálculo: "+ambiguas+".");
        if(invalidas>0) alertas.add("Filas excluidas por fechas inválidas o invertidas: "+invalidas+".");
        if(posteriores>0) alertas.add("Períodos con inicio posterior al corte excluidos: "+posteriores+".");
        if(abiertos>0) alertas.add("Períodos marcados como actuales calculados hasta el corte: "+abiertos+". Confirme su continuidad.");
        if(recortados>0) alertas.add("Períodos con fin posterior al corte limitados a esa fecha: "+recortados+".");
        if(periodos.isEmpty()) {
            alertas.add("No se identificaron períodos con fechas utilizables. Verifique la lectura y los soportes.");
            return new Tiempo(0,0,0);
        }
        periodos.sort(Comparator.comparing(Periodo::inicio));
        Periodo tramo=periodos.getFirst();
        int dias=0, tramos=1, cruces=0;
        for(int i=1;i<periodos.size();i++) {
            Periodo siguiente=periodos.get(i);
            long diferencia=ChronoUnit.DAYS.between(tramo.fin(),siguiente.inicio());
            if(diferencia>1) {
                dias+=tramo.dias(); tramos++; tramo=siguiente;
            } else {
                if(diferencia<=0) cruces++;
                if(siguiente.fin().isAfter(tramo.fin())) tramo=new Periodo(tramo.inicio(),siguiente.fin());
            }
        }
        if(cruces>0) alertas.add("Se detectaron superposiciones o duplicados en "+cruces+" filas. Cada día se contó una sola vez.");
        return new Tiempo(dias+tramo.dias(),periodos.size(),tramos);
    }

    private static LocalDate fecha(String texto) {
        return LocalDate.parse(texto,texto.contains("/")?FECHA_ES:DateTimeFormatter.ISO_LOCAL_DATE);
    }

    private static String formacion(String exigida, List<?> filas, List<String> alertas) {
        var indicios=new LinkedHashSet<String>();
        boolean pendiente=false;
        for(Object fila:filas) {
            String texto=normalizar(fila);
            if(PENDIENTE.matcher(texto).find()) { pendiente=true; continue; }
            if(texto.matches(".*\\bbachiller(?:ato)?\\b.*")) indicios.add("bachillerato");
            if(texto.matches(".*\\btecnic[oa] profesional\\b.*")) indicios.add("técnico profesional");
            if(texto.matches(".*\\btecnolog(?:o|a|ia|ico|ica)\\b.*")) indicios.add("tecnológico");
            String sinTecnico=texto.replace("tecnico profesional","").replace("tecnica profesional","");
            if(sinTecnico.matches(".*\\b(?:profesional|universitari[oa])\\b.*")) indicios.add("profesional");
            if(texto.matches(".*\\b(?:especializacion|especialista)\\b.*")) indicios.add("especialización");
            if(texto.matches(".*\\b(?:maestria|magister)\\b.*")) indicios.add("maestría");
            if(texto.matches(".*\\bdoctorado\\b.*")) indicios.add("doctorado");
        }
        if(pendiente) alertas.add("Se omitieron menciones de formación pendiente, incompleta o en curso.");
        if(exigida.equals("bachiller")) {
            revisar(indicios,"bachillerato",alertas);
        } else if(exigida.equals("titulo profesional") || exigida.equals("titulo profesional y especializacion")) {
            revisar(indicios,"profesional",alertas);
            if(exigida.contains("especializacion")) revisar(indicios,"especialización",alertas);
        } else if(exigida.contains("tecnico profesional") && exigida.contains("educacion superior") && exigida.contains("experiencia relacionada")) {
            if(!indicios.contains("técnico profesional") && !indicios.contains("tecnológico"))
                alertas.add("No se reconoció mención de título técnico profesional o tecnológico.");
            alertas.add("Verifique la alternativa técnica elegida, incluidos los tres años de educación superior o de experiencia relacionada si aplica. Compruebe aparte la experiencia mínima.");
        } else {
            alertas.add("La formación exigida falta o requiere lectura manual del perfil.");
        }
        alertas.add("Confirme los títulos, fechas de grado, disciplina y demás requisitos del estudio. No se aplicaron equivalencias.");
        return (indicios.isEmpty() ? "Sin niveles de formación identificables en la lectura." :
            "Menciones de formación en SIGEP II ("+String.join(", ",indicios)+").")+" Pendiente de cotejo por Talento Humano.";
    }

    private static void revisar(Set<String> indicios, String nivel, List<String> alertas) {
        if(!indicios.contains(nivel)) alertas.add("No se reconoció una mención del nivel requerido de "+nivel+". Verifique los soportes.");
    }

    private static String experiencia(String exigida, int dias, List<Map<String,Object>> requisitos, List<String> alertas) {
        if(exigida.equals("sin experiencia")) return "La tabla no fija experiencia mínima para este nivel.";
        var partes=exigida.split(" y ",-1);
        var textos=new ArrayList<String>();
        int anios=0;
        for(String parte:partes) {
            var m=REQUISITO.matcher(parte);
            if(partes.length>2 || !m.matches()) {
                requisitos.clear();
                alertas.add("La experiencia exigida falta o requiere lectura manual del perfil. No se infirió un mínimo.");
                return "Requisito de experiencia por confirmar.";
            }
            int cantidad=Integer.parseInt(m.group(1));
            String tipo=m.group(2);
            anios+=cantidad;
            textos.add(cantidad+(cantidad==1?" año":" años")+" de experiencia "+tipo);
            requisitos.add(Map.of("tipo",tipo,"anios",cantidad));
        }
        int umbral=anios*ClasificadorCps.DIAS_POR_ANIO;
        if(dias<umbral) alertas.add("El tiempo visible es inferior a la referencia orientativa de "+umbral+
            " días para la suma de los componentes. Verifique fechas, soportes y método de cómputo.");
        if(exigida.contains("profesional")) alertas.add("Determine el inicio válido del ejercicio profesional y los requisitos propios de la profesión.");
        if(exigida.contains("relacionada")) alertas.add("La relación con el objeto y las obligaciones se verifica en las funciones y certificaciones.");
        if(partes.length>1) alertas.add("Distinga los dos tipos de experiencia sin asignar dos veces un mismo período.");
        return "La tabla pide "+String.join(" y ",textos)+".";
    }
}

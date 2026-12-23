package co.gov.cnsc.gestor;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Control de duración por componente del estudio. El concepto corresponde a Talento Humano. */
final class ClasificadorCps {
    // Umbral de referencia del motor VRM. Los intervalos se miden en días reales, ambos extremos incluidos.
    static final int DIAS_POR_ANIO = 12 * 30;
    private ClasificadorCps() {}

    enum Tipo {
        GENERAL, LABORAL, PROFESIONAL, RELACIONADA, PROFESIONAL_RELACIONADA, EXCLUIDA, PENDIENTE;

        boolean profesional() { return this==PROFESIONAL || this==PROFESIONAL_RELACIONADA; }
        String nombre() { return name().toLowerCase(Locale.ROOT).replace('_',' '); }

        // Clases de un soporte que pueden atender este componente, según la matriz de VRM.
        Set<Tipo> admite() {
            return switch(this) {
                case GENERAL -> EnumSet.of(GENERAL, LABORAL, PROFESIONAL, RELACIONADA, PROFESIONAL_RELACIONADA);
                case LABORAL -> EnumSet.of(LABORAL, PROFESIONAL, RELACIONADA, PROFESIONAL_RELACIONADA);
                case PROFESIONAL -> EnumSet.of(PROFESIONAL, PROFESIONAL_RELACIONADA);
                case RELACIONADA -> EnumSet.of(RELACIONADA, PROFESIONAL_RELACIONADA);
                case PROFESIONAL_RELACIONADA -> EnumSet.of(PROFESIONAL_RELACIONADA);
                default -> throw new IllegalArgumentException("Revise el tipo de experiencia exigido.");
            };
        }

        static Tipo leer(Object valor) {
            if(valor instanceof String tipo) {
                try { return valueOf(tipo.strip().toUpperCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+","_")); }
                catch(IllegalArgumentException ex) { /* mensaje sin reproducir datos de la fila */ }
            }
            throw new IllegalArgumentException("Indique una categoría de experiencia reconocida.");
        }
    }

    private record Minimo(Tipo tipo, int anios, Set<Tipo> admite) {
        int exigidos() { return anios * DIAS_POR_ANIO; }

        static Minimo leer(Map<String,Object> requisito) {
            if(requisito==null || !(requisito.get("anios") instanceof Number n) ||
                n.doubleValue()!=n.intValue() || n.intValue()<1 || n.intValue()>9999)
                throw new IllegalArgumentException("Revise los años del requisito de experiencia.");
            Tipo tipo=Tipo.leer(requisito.get("tipo"));
            return new Minimo(tipo,n.intValue(),tipo.admite());
        }

        Map<String,Object> detalle(int asignados) {
            return Map.of("tipo",tipo.nombre(), "anios",anios, "diasRequeridos",exigidos(),
                "diasAsignados",asignados, "diasFaltantes",exigidos()-asignados);
        }
    }

    /** En cada fecha cambia el número de tramos activos y cuántos sirven a cada requisito. */
    private static final class Calendario {
        private final TreeMap<Long,int[]> eventos=new TreeMap<>();
        private final List<Minimo> minimos;
        private Calendario(List<Minimo> minimos) { this.minimos=minimos; }

        void cambiar(long dia, Tipo tipo, int delta) {
            int[] cambios=eventos.computeIfAbsent(dia,k->new int[3]);
            cambios[0]+=delta;
            for(int i=0;i<minimos.size();i++)
                if(minimos.get(i).admite.contains(tipo)) cambios[i+1]+=delta;
        }

        Conteo contar() {
            int[] activos=new int[3];
            // 0 sin compatibilidad, 1 solo primero, 2 solo segundo, 3 válido para cualquiera.
            int[] grupos=new int[4];
            long anterior=0;
            int simultaneos=0;
            for(var evento:eventos.entrySet()) {
                if(activos[0]>0) {
                    int dias=Math.toIntExact(evento.getKey()-anterior);
                    int grupo=(activos[1]>0?1:0)+(activos[2]>0?2:0);
                    grupos[grupo]+=dias;
                    if(activos[0]>1) simultaneos+=dias;
                }
                for(int i=0;i<3;i++) activos[i]+=evento.getValue()[i];
                anterior=evento.getKey();
            }
            return new Conteo(grupos[0],grupos[1],grupos[2],grupos[3],simultaneos);
        }
    }

    private record Conteo(int ninguno, int primero, int segundo, int compartidos, int simultaneos) {
        int compatibles(){ return primero+segundo+compartidos; }

        int[] asignar(List<Minimo> minimos) {
            // Usar primero los días exclusivos. Reservar los compartidos para el mínimo más específico.
            int[] usados={primero,segundo};
            int disponibles=compartidos;
            boolean segundoPrimero=minimos.size()==2 && minimos.get(1).admite.size()<minimos.get(0).admite.size();
            for(int paso=0;paso<minimos.size();paso++) {
                int i=segundoPrimero ? 1-paso : paso;
                int meta=minimos.get(i).exigidos();
                usados[i]=Math.min(meta,usados[i]);
                int tomar=Math.min(disponibles,meta-usados[i]);
                usados[i]+=tomar;
                disponibles-=tomar;
            }
            return usados;
        }
    }

    private static LocalDate fecha(Object valor) {
        if(valor instanceof String texto && texto.matches("\\d{4}-\\d{2}-\\d{2}")) {
            try {
                LocalDate fecha=LocalDate.parse(texto);
                if(fecha.getYear()>0) return fecha;
            } catch(DateTimeParseException ex) { /* mensaje de campo */ }
        }
        throw new IllegalArgumentException("Revise las fechas de inicio y fin de los períodos.");
    }

    static Map<String,Object> evaluar(List<Map<String,Object>> requisitos, List<Map<String,Object>> tramos,
                                       LocalDate corte, LocalDate hito) {
        if(corte==null || hito!=null && hito.isAfter(corte))
            throw new IllegalArgumentException("Revise la fecha de corte y el inicio del ejercicio profesional.");
        if(requisitos==null || requisitos.size()>2)
            throw new IllegalArgumentException("Revise los componentes de experiencia del estudio.");
        if(tramos==null) throw new IllegalArgumentException("Faltan los períodos para revisar.");
        var minimos=requisitos.stream().map(Minimo::leer).toList();
        var calendario=new Calendario(minimos);
        var alertas=new ArrayList<String>();
        boolean faltaHito=hito==null && minimos.stream().anyMatch(m->m.tipo.profesional());
        int pendientes=0, sinSoporte=0, excluidos=0, limitados=0, ajustados=0;
        for(var tramo:tramos) {
            if(tramo==null) throw new IllegalArgumentException("Revise los períodos de experiencia.");
            var desde=fecha(tramo.get("desde"));
            var hasta=fecha(tramo.get("hasta"));
            if(hasta.isBefore(desde)) throw new IllegalArgumentException("El fin del período debe ser igual o posterior al inicio.");
            Tipo tipo=Tipo.leer(tramo.get("tipo"));
            if(tipo==Tipo.PENDIENTE) { pendientes++; continue; }
            if(!Boolean.TRUE.equals(tramo.get("cotejado")) || !(tramo.get("soporte") instanceof String soporte)
                || soporte.codePoints().noneMatch(Character::isLetterOrDigit)) {
                pendientes++; sinSoporte++; continue;
            }
            if(tipo==Tipo.EXCLUIDA) { excluidos++; continue; }
            if(hasta.isAfter(corte)) { hasta=corte; limitados++; }
            if(desde.isAfter(corte)) continue;
            if(tipo.profesional()) {
                if(hito==null) { pendientes++; faltaHito=true; continue; }
                if(desde.isBefore(hito)) { desde=hito; ajustados++; }
                if(hasta.isBefore(desde)) continue;
            }
            calendario.cambiar(desde.toEpochDay(),tipo,1);
            calendario.cambiar(hasta.toEpochDay()+1,tipo,-1);
        }

        var dias=calendario.contar();
        var usados=dias.asignar(minimos);
        var componentes=new ArrayList<Map<String,Object>>();
        for(int i=0;i<minimos.size();i++) componentes.add(minimos.get(i).detalle(usados[i]));
        int exigidos=minimos.stream().mapToInt(Minimo::exigidos).sum();
        int asignados=usados[0]+usados[1], faltantes=exigidos-asignados;
        boolean sinMinimo=minimos.isEmpty();
        if(!sinMinimo && tramos.isEmpty()) alertas.add("Faltan períodos para cotejar con el estudio.");
        if(pendientes>0) alertas.add("Períodos pendientes de clasificación o verificación que no se contabilizaron: "+pendientes+".");
        if(sinSoporte>0) alertas.add("Confirme el cotejo e identifique el soporte y la motivación de cada clasificación o exclusión.");
        if(faltaHito) alertas.add("Falta el hito profesional respaldado. Se omiten los tramos profesionales hasta su verificación.");
        if(excluidos>0) alertas.add("Períodos excluidos con motivación: "+excluidos+".");
        if(limitados>0) alertas.add("Períodos limitados por la fecha de corte: "+limitados+".");
        if(ajustados>0) alertas.add("Períodos con días anteriores al hito profesional que no se computaron: "+ajustados+".");
        if(dias.simultaneos>0) alertas.add("Días con tramos simultáneos contados una sola vez: "+dias.simultaneos+".");
        if(!sinMinimo && dias.ninguno>0) alertas.add("Días sin categoría compatible con el perfil: "+dias.ninguno+".");
        if(minimos.size()==2) alertas.add("Se suman los componentes sin repetir días. Verifique esa interpretación en la tabla y el estudio previo.");
        alertas.add("Referencia de 30 días por mes. Talento Humano debe verificar los soportes, la jornada y las funciones. Este cálculo no acredita idoneidad.");
        boolean incompleto=pendientes>0 || faltaHito || tramos.isEmpty();
        String estado=sinMinimo ? "SIN_MINIMO" : incompleto ? "PENDIENTE" :
            faltantes>0 ? "TIEMPO_INSUFICIENTE" : "TIEMPO_CUBIERTO";
        String resumen=sinMinimo ? "La tabla no exige experiencia mínima. Revise por separado la formación y sus alternativas."
            : (incompleto ? "Cotejo pendiente. " : "Cálculo orientativo. ")+asignados+" de "+exigidos+
                " días asignados a los requisitos de experiencia.";
        return Map.ofEntries(Map.entry("estado",estado),Map.entry("resumen",resumen),Map.entry("alertas",List.copyOf(alertas)),
            Map.entry("dias",sinMinimo?dias.ninguno:dias.compatibles()),Map.entry("diasRequeridos",exigidos),
            Map.entry("diasAsignados",asignados),Map.entry("diasFaltantes",faltantes),
            Map.entry("componentes",List.copyOf(componentes)),Map.entry("pendientes",pendientes),
            Map.entry("diasSimultaneos",dias.simultaneos),Map.entry("diasCompartidos",dias.compartidos));
    }
}

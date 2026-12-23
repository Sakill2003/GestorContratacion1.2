package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;
import static co.gov.cnsc.gestor.Planeacion.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import java.io.IOException;
import java.security.Principal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Copia del plan de necesidades por dependencia, con el mismo alcance que su bandeja. */
@RestController
class ExportacionNecesidades {
    private static final String XLSX="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private final Gestor auth;
    private final Planeacion s;

    ExportacionNecesidades(Gestor auth,Planeacion s){ this.auth=auth;this.s=s; }

    @GetMapping("/api/{y}/necesidades/exportar")
    @Transactional(isolation=Isolation.REPEATABLE_READ)
    ResponseEntity<byte[]> exportar(Principal p,@PathVariable int y,
            @RequestParam(defaultValue="") String area) throws IOException {
        Actor u=auth.actor(p);
        String codigo=area.strip();
        if(u.enlace()){
            if(codigo.isEmpty())codigo=u.area();
            u.areaPropia(codigo);
        }else u.coordina();
        anio(y);
        validar(codigo.matches("[0-9]{4}"),"Seleccione una dependencia para descargar el F-GF-004.");
        var nombres=s.db.queryForList("select nombre from area where codigo=?",String.class,codigo);
        validar(nombres.size()==1,"Revise la dependencia seleccionada.");
        var escenario=s.escenario(y);
        var lector=s.json.readerFor(new TypeReference<LinkedHashMap<String,Object>>(){})
            .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        var filas=new ArrayList<Map<String,Object>>();
        var registros=s.db.queryForList("""
            select id,estado,revision,datos::text as ficha
            from necesidad where vigencia=? and area=? and estado<>'ARCHIVADA'
            order by case when datos->>'prioridad' ~ '^[1-9][0-9]{0,5}$'
                then (datos->>'prioridad')::integer end nulls last, id
            limit ?
            """,y,codigo,FormatoNecesidades.LIMITE+1);
        FormatoNecesidades.validarCantidad(registros.size());
        for(var registro:registros){
            Map<String,Object> ficha=lector.readValue((String)registro.get("ficha"));
            for(String clave:List.of("id","estado","revision"))ficha.put(clave,registro.get(clave));
            filas.add(ficha);
        }
        byte[] bytes=FormatoNecesidades.generar(nombres.getFirst(),escenario,filas,LocalDate.now(ZoneId.of("America/Bogota")));
        auth.registrar(u,"EXPORTAR_FGF004",y+"/"+codigo+"/"+filas.size()+"/"+sha(bytes));
        return Presupuesto.descarga("F-GF-004-"+y+"-"+codigo+".xlsx",XLSX,bytes);
    }
}

package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.*;

import java.security.Principal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Notificaciones y alarmas transversales del proceso precontractual:
 * - Devolución al área solicitante y aviso a las áreas por las que ya pasó el documento.
 * - Aviso a Secretaría General cuando un proceso queda listo para revisión en SECOP.
 * - Aviso al abogado OAJ si Secretaría General devuelve la revisión SECOP.
 * - Alarma de finalización: «<Nombre del candidato> ha finalizado su proceso.».
 * También expone el reporte de tiempos por módulo exclusivamente para el perfil ADMIN.
 */
@RestController
class NotificacionesService {
    private final JdbcTemplate db;
    private final Gestor auth;

    NotificacionesService(JdbcTemplate db, Gestor auth) {
        this.db = db;
        this.auth = auth;
    }

    void notificar(long linea, int vigencia, String tipo, String mensaje,
            String rol, String area, String usuario, String autor) {
        db.update("""
            insert into notificacion_proceso
              (linea, vigencia, tipo, mensaje, destinatario_rol, destinatario_area, destinatario_usuario, autor)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, linea, vigencia, tipo, mensaje,
                rol == null ? "" : rol,
                area == null ? "" : area,
                usuario == null ? "" : usuario,
                autor == null ? "" : autor);
    }

    /** Notifica al área solicitante y a las demás áreas/roles que ya intervinieron en la línea. */
    void notificarDevolucion(long linea, int vigencia, String areaSolicitante,
            String documento, String motivo, String autor) {
        String idNec = db.queryForObject("select id_necesidad from linea_plan where id = ?", String.class, linea);
        String msg = documento + " · necesidad " + idNec + " fue devuelto al área solicitante. Motivo: " + motivo;
        var roles = new LinkedHashSet<String>();
        roles.add("ENLACE");
        roles.add("OAJ");
        if (db.queryForObject("""
                select count(*) from solicitud_cdp s join solicitud_cdp_version v on v.solicitud = s.id
                where s.linea = ? and v.estado in ('FIRMA_CONTROL','FIRMA_ORDENADOR','PARA_CDP','EXPEDIDO')
                """, Integer.class, linea) > 0) {
            roles.add("OAP");
            roles.add("DAC");
        }
        if (db.queryForObject("""
                select count(*) from solicitud_cdp s join solicitud_cdp_version v on v.solicitud = s.id
                where s.linea = ? and v.estado in ('FIRMA_ORDENADOR','PARA_CDP','EXPEDIDO')
                """, Integer.class, linea) > 0
            || db.queryForObject("""
                select count(*) from evaluacion_plan e join evaluacion_plan_version v on v.evaluacion = e.id
                where e.linea = ? and v.estado in ('FIRMADA','CERTIFICADA')
                """, Integer.class, linea) > 0) {
            roles.add("SG");
        }
        for (String r : roles) {
            notificar(linea, vigencia, "DEVOLUCION", msg, r, r.equals("ENLACE") ? areaSolicitante : "", "", autor);
        }
    }

    @GetMapping("/api/{y}/notificaciones")
    List<Map<String, Object>> listar(Principal p, @PathVariable int y) {
        var u = auth.actor(p);
        return db.queryForList("""
            select id, linea, vigencia, tipo, mensaje, autor, instante, leida
            from notificacion_proceso
            where vigencia = ? and not leida and (
              (destinatario_usuario <> '' and destinatario_usuario = ?)
              or (destinatario_usuario = '' and destinatario_rol = ? and (destinatario_area = '' or destinatario_area = ?))
            )
            order by id desc limit 40
            """, y, u.usuario(), u.rol(), u.area() == null ? "" : u.area());
    }

    @PostMapping("/api/{y}/notificaciones/{id}/leer")
    @Transactional
    void marcarLeida(Principal p, @PathVariable int y, @PathVariable long id) {
        auth.actor(p);
        db.update("update notificacion_proceso set leida = true where id = ? and vigencia = ?", id, y);
    }

    /** Reporte de duración por módulo y necesidad (exclusivo del perfil ADMIN). */
    @GetMapping("/api/{y}/admin/tiempos")
    List<Map<String, Object>> tiempos(Principal p, @PathVariable int y) {
        auth.actor(p).admin();
        return db.queryForList("""
            select l.id, l.id_necesidad, a.nombre dependencia,
              coalesce(nullif(e_nom.nombre, ''), l.datos->>'contratista', '') candidato,
              round(extract(epoch from (est.fin - est.ini)) / 3600.0, 2) estudio_horas,
              est.estado estudio_estado,
              round(extract(epoch from (cdp.fin - cdp.ini)) / 3600.0, 2) cdp_horas,
              cdp.estado cdp_estado,
              round(extract(epoch from (eva.fin - eva.ini)) / 3600.0, 2) evaluacion_horas,
              eva.estado evaluacion_estado,
              round(extract(epoch from (mem.fin - mem.ini)) / 3600.0, 2) memorando_horas,
              mem.estado memorando_estado,
              sec.estado secop_estado,
              sec.numero_secop,
              sec.numero_contrato
            from linea_plan l
            join area a on a.codigo = l.area
            left join lateral (
              select min(v.instante) ini, max(v.instante) fin,
                (array_agg(v.estado order by v.revision desc))[1] estado
              from estudio_plan d join estudio_plan_version v on v.estudio = d.id where d.linea = l.id
            ) est on true
            left join lateral (
              select z.datos->>'contratista' nombre
              from estudio_plan d join estudio_plan_version z on z.estudio = d.id
              where d.linea = l.id order by z.revision desc limit 1
            ) e_nom on true
            left join lateral (
              select min(v.instante) ini, max(v.instante) fin,
                (array_agg(v.estado order by v.revision desc))[1] estado
              from solicitud_cdp d join solicitud_cdp_version v on v.solicitud = d.id where d.linea = l.id
            ) cdp on true
            left join lateral (
              select min(v.instante) ini, max(v.instante) fin,
                (array_agg(v.estado order by v.revision desc))[1] estado
              from evaluacion_plan d join evaluacion_plan_version v on v.evaluacion = d.id where d.linea = l.id
            ) eva on true
            left join lateral (
              select min(v.instante) ini, max(v.instante) fin,
                (array_agg(v.estado order by v.revision desc))[1] estado
              from memorando d join memorando_version v on v.memorando = d.id where d.linea = l.id
            ) mem on true
            left join lateral (
              select estado, numero_secop, numero_contrato from revision_secop
              where linea = l.id order by revision desc limit 1
            ) sec on true
            where l.vigencia = ? and l.activa and (
              est.estado is not null or cdp.estado is not null or eva.estado is not null
              or mem.estado is not null or sec.estado is not null
            )
            order by a.nombre, l.id_necesidad
            """, y);
    }
}

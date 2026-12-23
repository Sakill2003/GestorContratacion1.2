package co.gov.cnsc.gestor;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MotorCpsTest {
    @Test void coincideConElMotorAutonomoDeReferencia()throws Exception {
        try(var in=getClass().getResourceAsStream("/vrm-autonomo.json")){
            var referencia=new com.fasterxml.jackson.databind.ObjectMapper().readTree(in);
            assertEquals("VRM-VA/1.1",referencia.path("motor").asText());
            assertEquals(40,referencia.path("casos").size());
            int entradas=0;
            for(var caso:referencia.path("casos")){
                var fechas=new ArrayList<List<String>>();
                for(var fila:caso.path("tramos"))fechas.add(List.of(fila.get(0).asText(),fila.get(1).asText()));
                assertEquals(caso.path("dias").asLong(),MotorCps.dias(fechas));
                var lectura=fechas.stream().map(par->String.join(" | ",par)).toList();
                var control=VrmSigep.evaluar(Map.of("codigo","3A","experiencia","Sin experiencia"),
                    Map.of("experiencia",lectura),java.time.LocalDate.parse(referencia.path("corte").asText()));
                assertEquals(caso.path("dias").asInt(),control.get("dias"));
                entradas+=fechas.size();
            }
            assertEquals(169,entradas);
        }
    }
    @Test void programaPorCodigoYDesconocido() throws Exception {
        var avisos=new ArrayList<String>();
        var programas=MotorCps.programas(Set.of("17","000000"),avisos);
        assertEquals(List.of("SNIES 17 · DERECHO · UNIVERSIDAD NACIONAL DE COLOMBIA · Universitario · Derecho y afines · corte 2026-08-02"),programas);
        assertEquals(1,avisos.size());
        assertTrue(avisos.getFirst().contains("000000"));
    }
    @Test void simultaneidadYContrasteSinGuardarTexto(){
        assertEquals(31,MotorCps.dias(List.of(List.of("2026-01-01","2026-01-30"),List.of("2026-01-15","2026-01-31"))));
        assertEquals(3,MotorCps.dias(List.of(List.of("2024-02-28","2024-03-01"))));
        assertEquals(0,MotorCps.dias(List.of()));
        assertEquals(List.of("Fila 1 de experiencia y línea 2 de obligaciones"),
          MotorCps.cruces(List.of(Map.of("fila",1,"texto","Diseñar conceptos jurídicos")),
             List.of("Producir ilustraciones técnicas","Diseñar conceptos juridicos")));
    }
    @Test void qrLocalEnPdfConHuellaYContenidoPrivado() throws Exception {
        var texto="https://ejemplo.invalid/prueba-cps";
        var matriz=new QRCodeWriter().encode(texto,BarcodeFormat.QR_CODE,400,400);
        var imagen=new BufferedImage(400,400,BufferedImage.TYPE_INT_RGB);
        for(int x=0;x<400;x++)for(int y=0;y<400;y++)imagen.setRGB(x,y,matriz.get(x,y)?0:0xffffff);
        var out=new ByteArrayOutputStream();
        try(var doc=new PDDocument()){
            var hoja=new PDPage();doc.addPage(hoja);
            try(var writer=new PDPageContentStream(doc,hoja)){
                writer.drawImage(LosslessFactory.createFromImage(doc,imagen),100,350,220,220);
            }
            doc.save(out);
        }
        var avisos=new ArrayList<String>();
        var pdf=out.toByteArray();
        assertEquals("QR_DECODIFICADO",MotorCps.revisarPdf(pdf,Planeacion.sha(pdf),avisos));
        assertFalse(avisos.toString().contains("ejemplo.invalid"));
        assertThrows(IllegalArgumentException.class,()->MotorCps.revisarPdf(pdf,"otra",avisos));
    }
}

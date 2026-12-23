package co.gov.cnsc.gestor;

import static org.junit.jupiter.api.Assertions.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ListaSoportesTest {
    private static Set<String> codigos(String campo, Object valor) {
        return ListaSoportes.catalogo().stream().filter(r -> valor.equals(r.get(campo)))
                .map(r -> r.get("codigo").toString()).collect(Collectors.toSet());
    }

    @Test void catorceSoportesEnOrdenMasOchoControlesYCuatroComplementos() {
        var lista = ListaSoportes.catalogo();
        assertEquals(26, lista.size());
        assertEquals(26, lista.stream().map(r -> r.get("codigo")).distinct().count());
        assertEquals(IntStream.rangeClosed(1,14).mapToObj(i -> String.format(Locale.ROOT,"%02d",i)).toList(),
                lista.subList(0,14).stream().map(r -> r.get("codigo")).toList());
        for (var r : lista) {
            assertTrue(r.get("codigo").toString().matches("[A-Z0-9_]+"));
            assertFalse(r.get("titulo").toString().isBlank());
            assertFalse(r.get("fuente").toString().isBlank());
            for (var k : List.of("opcional","certificacion","condicional","firmaCandidato"))
                assertInstanceOf(Boolean.class,r.get(k));
        }
        assertThrows(UnsupportedOperationException.class, () -> lista.getFirst().put("rol","CANDIDATO"));
        assertThrows(UnsupportedOperationException.class, lista::clear);
    }

    @Test void elCandidatoNoAsumeTareasDelAreaNiConsultasDeOficio() {
        assertEquals(Set.of("01","03","04","05","06","08"),codigos("rol","ENLACE"));
        assertEquals(Set.of("02","09"),codigos("rol","SG"));
        assertEquals(Set.of("TH_SIGEP","TH_PLANTA"),codigos("rol","TH"));
        assertEquals(Set.of("07","12","OAJ_FISCAL","OAJ_DISCIPLINARIO","OAJ_JUDICIAL","OAJ_PROFESIONAL",
                "OAJ_REDAM","OAJ_RNMC"),codigos("rol","OAJ"));
        var otros = Set.of("COMP_IDENTIDAD","COMP_FORMACION","COMP_EXPERIENCIA","COMP_TARJETA");
        assertEquals(otros,codigos("opcional",true));
        var soportes = codigos("rol","CANDIDATO");
        assertTrue(soportes.containsAll(otros));
        soportes.removeAll(otros);
        assertEquals(Set.of("10","11","13","14"),soportes);
    }

    @Test void requisitosDeCertificacionYDeFirmaDiferenciados() {
        assertEquals(Set.of("01","02","03","OAJ_PROFESIONAL"), codigos("condicional",true));
        assertEquals(Set.of("08","10","TH_SIGEP","TH_PLANTA"), codigos("certificacion",true));
        assertEquals(Set.of("13","14"), codigos("firmaCandidato",true));
    }

    private byte[] crear(Consumer<PDDocument> configurar) throws IOException {
        try (var pdf = new PDDocument()) {
            var out = new ByteArrayOutputStream();
            pdf.addPage(new PDPage());
            configurar.accept(pdf);
            pdf.save(out);
            return out.toByteArray();
        }
    }

    @Test void aceptaDocumentoConPaginaReal() throws Exception {
        byte[] pdf = crear(d -> {});
        assertDoesNotThrow(() -> ListaSoportes.validarPdf(pdf));
    }

    @Test void rechazaArchivosIncompletosDeOtroTipoYExcesivos() throws Exception {
        var original = crear(d -> {});
        var adulterado = Arrays.copyOf(original,original.length+1);
        adulterado[original.length] = 'Z';
        for (byte[] invalido : List.of(new byte[0],new byte[15*1024*1024+1],
                "%PDF-1.7\nimpostor\n%%EOF".getBytes(StandardCharsets.US_ASCII),
                Arrays.copyOf(original,original.length-12),adulterado)) {
            assertThrows(IllegalArgumentException.class, () -> ListaSoportes.validarPdf(invalido));
        }
        assertThrows(IllegalArgumentException.class, () -> ListaSoportes.validarPdf(null));
    }

    @ParameterizedTest @ValueSource(strings={"JavaScript","Launch","URI","SubmitForm","GoToR","ImportData"})
    void descartaAccionesEnObjetosAnidados(String accion) throws IOException {
        var pdf = crear(d -> {
            var a = new COSDictionary();
            a.setName(COSName.S,accion);
            d.getPage(0).getCOSObject().setItem(COSName.A,a);
        });
        assertThrows(IllegalArgumentException.class, () -> ListaSoportes.validarPdf(pdf));
    }

    @ParameterizedTest @ValueSource(strings={"JS","AA","EmbeddedFiles","EF","XFA","RichMediaContent"})
    void descartaAdjuntosYContenidoActivo(String clave) throws IOException {
        var pdf = crear(d -> d.getDocumentCatalog().getCOSObject().setItem(COSName.getPDFName(clave),new COSDictionary()));
        assertThrows(IllegalArgumentException.class, () -> ListaSoportes.validarPdf(pdf));
    }

    @ParameterizedTest @ValueSource(strings={"","lectura-prueba"})
    void rechazaCifradoInclusoSinContrasenaDeApertura(String apertura) throws IOException {
        try (var doc = new PDDocument()) {
            doc.addPage(new PDPage());
            var politica = new StandardProtectionPolicy("prueba-interna",apertura,new AccessPermission());
            politica.setEncryptionKeyLength(128);
            doc.protect(politica);
            var out = new ByteArrayOutputStream();
            doc.save(out);
            assertThrows(IllegalArgumentException.class, () -> ListaSoportes.validarPdf(out.toByteArray()));
        }
    }
}

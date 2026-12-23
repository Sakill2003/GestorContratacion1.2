package co.gov.cnsc.gestor;

import static co.gov.cnsc.gestor.Gestor.validar;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import org.springframework.web.multipart.MultipartFile;

/** Documento firmado que se vuelve a cargar: PDF o Word. No valida la firma. */
record Firmado(byte[] bytes, String extension) {
    static Firmado leer(MultipartFile archivo) throws IOException {
        validar(archivo != null && !archivo.isEmpty() && archivo.getSize() <= 15 * 1024 * 1024,
                "Cargue el documento firmado (PDF o Word, hasta 15 MB).");
        byte[] bytes = archivo.getBytes();
        boolean pdf = bytes.length > 4 && new String(bytes, 0, 5).equals("%PDF-");
        boolean docx = bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K'
                && Objects.toString(archivo.getOriginalFilename(), "").toLowerCase(Locale.ROOT).endsWith(".docx");
        validar(pdf || docx, "El archivo firmado debe ser PDF o Word (.docx).");
        return new Firmado(bytes, pdf ? ".pdf" : ".docx");
    }
}

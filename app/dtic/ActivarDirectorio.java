import java.nio.file.*;

/** Solo completa el instalador. No inicia servicios ni modifica versiones anteriores. */
public class ActivarDirectorio {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) throw new IllegalArgumentException("Se requieren origen y destino.");
        Path tmp=Path.of(args[0]).toAbsolutePath().normalize(), fin=Path.of(args[1]).toAbsolutePath().normalize();
        if (!tmp.getParent().equals(fin.getParent()) ||
                !tmp.getFileName().toString().startsWith(".gestor-0.16.0.") ||
                !fin.getFileName().toString().equals("0.16.0") ||
                !Files.isDirectory(tmp,LinkOption.NOFOLLOW_LINKS) ||
                !Files.isRegularFile(tmp.resolve("SHA256SUMS"),LinkOption.NOFOLLOW_LINKS) ||
                Files.exists(fin,LinkOption.NOFOLLOW_LINKS)) throw new IllegalStateException("Revise la versión y el destino de instalación.");
        Files.move(tmp,fin);
    }
}

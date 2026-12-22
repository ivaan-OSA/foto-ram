package rs.foto.ram;

import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.FileAttributes;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.security.bc.BCSecurityProvider;
import com.hierynomus.smbj.SMBClient;
import com.hierynomus.smbj.SmbConfig;
import com.hierynomus.smbj.auth.AuthenticationContext;
import com.hierynomus.smbj.connection.Connection;
import com.hierynomus.smbj.session.Session;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import com.hierynomus.smbj.share.Share;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Čitanje slika iz deljenog foldera na mreži (SMB2/SMB3). Samo čita, ništa ne menja. */
final class Smb implements Closeable {
    static final class Folder {
        long id;
        String host = "", share = "", path = "", user = "", password = "";

        String title() {
            return "\\\\" + host + "\\" + share + (path.isEmpty() ? "" : "\\" + path);
        }
    }

    static final class Entry {
        final String path;
        final long modified;

        Entry(String path, long modified) {
            this.path = path;
            this.modified = modified;
        }
    }

    private static final int MAX_FILES = 50000;

    private final SMBClient client;
    private final DiskShare share;

    Smb(Folder f) throws IOException {
        client = new SMBClient(SmbConfig.builder()
                .withSecurityProvider(new BCSecurityProvider())
                .withTimeout(20, TimeUnit.SECONDS)
                .withSoTimeout(30, TimeUnit.SECONDS)
                .build());
        try {
            String host = f.host;
            int port = 445;
            int colon = host.lastIndexOf(':');
            if (colon > 0 && host.indexOf(':') == colon) {
                port = Integer.parseInt(host.substring(colon + 1));
                host = host.substring(0, colon);
            }
            Connection c = client.connect(host, port);
            Session s = c.authenticate(auth(f));
            Share sh = s.connectShare(f.share);
            if (!(sh instanceof DiskShare)) throw new IOException("Nije folder: " + f.share);
            share = (DiskShare) sh;
        } catch (IOException | RuntimeException e) {
            client.close();
            throw e;
        }
    }

    private static AuthenticationContext auth(Folder f) {
        if (f.user.isEmpty()) return AuthenticationContext.guest();
        String user = f.user, domain = "";
        int slash = user.indexOf('\\');
        if (slash > 0) {
            domain = user.substring(0, slash);
            user = user.substring(slash + 1);
        }
        return new AuthenticationContext(user, f.password.toCharArray(), domain);
    }

    static boolean isImage(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                || n.endsWith(".heic") || n.endsWith(".heif") || n.endsWith(".bmp") || n.endsWith(".gif");
    }

    /** Sve slike iz foldera i podfoldera. Podfolder bez dozvole se preskače. */
    List<Entry> list(String root) throws IOException {
        List<Entry> out = new ArrayList<>();
        ArrayDeque<String> dirs = new ArrayDeque<>();
        dirs.add(root);
        boolean first = true;
        while (!dirs.isEmpty() && out.size() < MAX_FILES) {
            String dir = dirs.poll();
            List<FileIdBothDirectoryInformation> files;
            try {
                files = share.list(dir);
            } catch (RuntimeException e) {
                if (first || !share.isConnected()) throw e;
                continue;
            }
            first = false;
            for (FileIdBothDirectoryInformation f : files) {
                String name = f.getFileName();
                // tačka: skriveno; @ i #: sistemski folderi na NAS uređajima
                if (name.startsWith(".") || name.startsWith("@") || name.startsWith("#") || name.startsWith("$")) continue;
                String path = dir.isEmpty() ? name : dir + "\\" + name;
                boolean isDir = (f.getFileAttributes() & FileAttributes.FILE_ATTRIBUTE_DIRECTORY.getValue()) != 0;
                if (isDir) dirs.add(path);
                else if (isImage(name) && f.getEndOfFile() > 0) out.add(new Entry(path, f.getLastWriteTime().toEpochMillis()));
            }
        }
        return out;
    }

    private File open(String path) {
        return share.openFile(path, EnumSet.of(AccessMask.GENERIC_READ), null,
                SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null);
    }

    void copy(String path, OutputStream out) throws IOException {
        try (File f = open(path); InputStream in = f.getInputStream()) {
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    /** Početak fajla, dovoljan za podatke o vremenu slikanja. */
    byte[] head(String path, int max) throws IOException {
        try (File f = open(path)) {
            byte[] buf = new byte[max];
            int off = 0;
            while (off < max) {
                int n = f.read(buf, off, off, max - off);
                if (n <= 0) break;
                off += n;
            }
            return java.util.Arrays.copyOf(buf, off);
        }
    }

    @Override
    public void close() {
        client.close();
    }
}

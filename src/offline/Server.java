package offline;

import java.io.*;
import java.net.*;

/** Server game kecil di dalam APK: port 9000, hanya untuk HP ini. */
public class Server implements Runnable {
    public static final int PORT = 9000;

    public static final int HTTP_PORT = 8080;

    public void run() {
        new Thread(Server::web).start();
        try (ServerSocket s = new ServerSocket(PORT, 4, InetAddress.getByName("127.0.0.1"))) {
            while (true) {
                final Socket c = s.accept();
                new Thread(() -> serve(c)).start();
            }
        } catch (IOException e) {
            log("server gagal: " + e);
        }
    }

    /** Pengganti server update lama: menjawab nomor versi 40. */
    static void web() {
        try (ServerSocket s = new ServerSocket(HTTP_PORT, 8, InetAddress.getByName("127.0.0.1"))) {
            while (true) {
                try (Socket c = s.accept()) {
                    c.setSoTimeout(5000);
                    BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "ISO-8859-1"));
                    String first = in.readLine(), line;
                    while ((line = in.readLine()) != null && line.length() > 0) { }
                    log("http " + first);
                    boolean ver = first != null && first.contains("/upgrade/package/version.ver");
                    boolean white = first != null && first.contains("/checkwhite.php");
                    byte[] body = ver ? new byte[] {0, 0, 0, 40} : white ? new byte[] {'1'} : new byte[0];
                    OutputStream out = c.getOutputStream();
                    out.write(("HTTP/1.1 " + (ver || white ? "200 OK" : "404 Not Found") + "\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n").getBytes("ISO-8859-1"));
                    out.write(body);
                    out.flush();
                } catch (IOException e) {
                    log("http gagal: " + e);
                }
            }
        } catch (IOException e) {
            log("web gagal: " + e);
        }
    }

    static void log(String t) { System.out.println("OFFLINE " + t); }

    static int u16(DataInputStream in) throws IOException {
        int lo = in.readUnsignedByte();
        return lo | in.readUnsignedByte() << 8;
    }

    static void serve(Socket c) {
        try (Socket s = c) {
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            while (true) {
                int total = u16(in), id = u16(in), size = u16(in);
                if (total < 6 || size > total - 6) return;
                in.readFully(new byte[total - 6]);
                log("terima id=" + id + " ukuran=" + size);
                byte[] answer = reply(id);
                if (answer != null) { out.write(answer); out.flush(); }
            }
        } catch (IOException e) {
            log("koneksi selesai: " + e);
        }
    }

    static void varint(ByteArrayOutputStream o, long v) {
        while ((v & ~0x7FL) != 0) { o.write((int) (v & 0x7F) | 0x80); v >>>= 7; }
        o.write((int) v);
    }

    static void num(ByteArrayOutputStream o, int field, long v) { varint(o, field << 3); varint(o, v); }

    static void text(ByteArrayOutputStream o, int field, String v) {
        byte[] b = v.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        varint(o, field << 3 | 2); varint(o, b.length); o.write(b, 0, b.length);
    }

    static byte[] packet(int id, ByteArrayOutputStream body) {
        int n = body.size();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int v : new int[] {n + 6, id, n}) { o.write(v & 255); o.write(v >> 8 & 255); }
        o.write(body.toByteArray(), 0, n);
        return o.toByteArray();
    }

    static byte[] reply(int id) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (id == 1112) {            // LoginServer
            num(b, 1, 0); text(b, 2, "pemain"); num(b, 3, 1);
            return packet(1113, b);
        }
        if (id == 1037) {            // LoginScene (peta dan posisi masih tebakan)
            num(b, 2, 1); num(b, 3, System.currentTimeMillis() / 1000); num(b, 4, 1);
            num(b, 5, 500); num(b, 6, 500); num(b, 7, 1); num(b, 8, 1001); num(b, 10, 0);
            num(b, 11, 1); text(b, 12, "Pemain"); text(b, 13, "pemain"); num(b, 16, 0);
            return packet(1038, b);
        }
        return null;
    }
}

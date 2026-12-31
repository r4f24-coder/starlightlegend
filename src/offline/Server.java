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
                byte[] data = new byte[total - 6];
                in.readFully(data);
                log("terima id=" + id + " ukuran=" + size);
                byte[] answer = reply(id, data);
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

    static byte[] reply(int id, byte[] data) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        if (id == 1112) {            // LoginServer
            num(b, 1, 0); text(b, 2, "pemain"); num(b, 3, 1);
            return packet(1113, b);
        }
        if (id == 1037) {            // LoginScene (peta dan posisi masih tebakan)
            num(b, 2, 1); num(b, 3, System.currentTimeMillis() / 1000); num(b, 4, 1);
            num(b, 5, 500); num(b, 6, 500); num(b, 7, 1); num(b, 8, 1001); num(b, 10, 0);
            num(b, 11, created ? 1 : 0); text(b, 12, charName); text(b, 13, "pemain"); num(b, 16, 0);
            return packet(1038, b);
        }
        if (id == 1051) {            // Ping -> waktu server
            num(b, 1, System.currentTimeMillis() / 1000);
            return packet(1052, b);
        }
        if (id == 1035) {            // Masuk game -> data peta lalu data karakter
            return enterGame();
        }
        if (id == 1041) {            // Buat karakter
            byte[] profile = field(data, 1);
            byte[] name = field(profile, 14);
            charName = new String(name, java.nio.charset.StandardCharsets.UTF_8);
            sex = number(profile, 3, 0); // 0 tidak selalu dikirim, jadi bawaannya 0
            metier = number(profile, 10, 1);
            hair = 14; // rambut 0 tidak ada filenya, pakai model yang tersedia
            face = Math.max(1, number(profile, 12, 1));
            save();
            num(b, 1, 1); text(b, 2, new String(name, java.nio.charset.StandardCharsets.UTF_8));
            num(b, 3, 1); num(b, 4, 1); num(b, 5, System.currentTimeMillis() / 1000);
            return packet(1042, b);
        }
        return null;
    }

    static java.io.File saveFile;
    static boolean created = false;
    static String charName = "Pemain";
    static long sex = 1, metier = 1, hair = 14, face = 1;

    /** Titik muncul di peta 1 (desa pemula), dalam petak 40 piksel. */
    static final int MAP_ID = 1, POS_X = 10, POS_Y = 18;

    /** Sub-bagian data karakter yang wajib ada walau kosong. */
    static final String EMPTY_PARTS = "427a0a02082812001a061a003a007a00221f1a1bca0200f20200fa0200820300aa0300ba0500c20500ca05009a06002a002a003224520062006a00da0100f201009a0200c20200ea0200f202008a03009203009a0300a203003a0042060a00120062004a020828520208285a0062006a0732003a00e2010072007a00a201022200e20100e20200ea0200f202008203008a0300";

    /** Simpan karakter: nama, kelamin, kelas. */
    static void save() {
        created = true;
        if (saveFile == null) return;
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(saveFile))) {
            o.writeUTF(charName); o.writeLong(sex); o.writeLong(metier);
        } catch (IOException e) {
            log("gagal simpan: " + e);
        }
    }

    static void load() {
        if (saveFile == null || !saveFile.isFile()) return;
        try (DataInputStream i = new DataInputStream(new FileInputStream(saveFile))) {
            charName = i.readUTF(); sex = i.readLong(); metier = i.readLong();
            created = true;
        } catch (IOException e) {
            log("gagal baca simpanan: " + e);
        }
    }

    static byte[] enterGame() {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        num(m, 2, MAP_ID); num(m, 3, 1); num(m, 4, POS_X); num(m, 5, 1); num(m, 8, POS_Y); num(m, 9, 1);
        byte[] map = packet(3076, m);
        all.write(map, 0, map.length);
        for (int part = 0; part < 2; part++) {
            ByteArrayOutputStream p = new ByteArrayOutputStream();
            num(p, 1, part); num(p, 2, 1); num(p, 3, 1001); num(p, 4, metier); num(p, 5, sex);
            num(p, 6, 1); num(p, 9, POS_Y); num(p, 10, POS_X); num(p, 11, 1);
            num(p, 21, 1000); num(p, 22, 1000); num(p, 24, 100);
            num(p, 25, face); num(p, 26, hair); num(p, 55, System.currentTimeMillis() / 1000);
            for (int i = 0; i < EMPTY_PARTS.length(); i += 2) {
                p.write(Integer.parseInt(EMPTY_PARTS.substring(i, i + 2), 16));
            }
            byte[] pro = packet(2048, p);
            all.write(pro, 0, pro.length);
        }
        return all.toByteArray();
    }

    static long number(byte[] d, int wanted, long fallback) {
        int[] p = {0};
        while (p[0] < d.length) {
            long key = readVarint(d, p);
            if ((key & 7) == 0) {
                long v = readVarint(d, p);
                if (key >>> 3 == wanted) return v;
            } else if ((key & 7) == 2) {
                int n = (int) readVarint(d, p);
                if (n < 0 || n > d.length - p[0]) break;
                p[0] += n;
            } else break;
        }
        return fallback;
    }

    /** Ambil isi field bertipe teks/pesan dari data protobuf; kosong kalau tidak ada. */
    static byte[] field(byte[] d, int wanted) {
        int[] p = {0};
        while (p[0] < d.length) {
            long key = readVarint(d, p);
            if ((key & 7) == 0) { readVarint(d, p); continue; }
            if ((key & 7) != 2) break;
            int n = (int) readVarint(d, p);
            if (n < 0 || n > d.length - p[0]) break;
            if (key >>> 3 == wanted) return java.util.Arrays.copyOfRange(d, p[0], p[0] + n);
            p[0] += n;
        }
        return new byte[0];
    }

    static long readVarint(byte[] d, int[] p) {
        long v = 0;
        for (int shift = 0; p[0] < d.length && shift < 64; shift += 7) {
            int x = d[p[0]++];
            v |= (long) (x & 0x7F) << shift;
            if ((x & 0x80) == 0) break;
        }
        return v;
    }
}

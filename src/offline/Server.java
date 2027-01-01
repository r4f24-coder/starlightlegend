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
            return join(packet(1052, b), respawn());
        }
        if (id == 2479) {            // Hadiah offline -> belum ada: waktu, exp, uang, barang = 0
            for (int f = 1; f <= 4; f++) num(b, f, 0);
            return packet(2480, b);
        }
        if (id == 3094) {            // Menu tujuan: jumlah pemain per peta (tidak ada pemain lain)
            num(b, 3, 0);
            return packet(3095, b);
        }
        if (id == 2086) {            // Pindah peta
            int target = (int) number(data, 2, mapId);
            log("pindah ke peta " + target);
            return moveTo(target);
        }
        if (id == 2368) {            // Serangan: game sendiri yang menentukan monster mana yang kena
            return attack(data);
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
            log("karakter baru: kelamin=" + sex + " kelas=" + metier);
            save();
            num(b, 1, 1); text(b, 2, new String(name, java.nio.charset.StandardCharsets.UTF_8));
            num(b, 3, 1); num(b, 4, 1); num(b, 5, System.currentTimeMillis() / 1000);
            return packet(1042, b);
        }
        return null;
    }

    /** Nilai dari menu GM; dipakai saat game masuk berikutnya. */
    static volatile int gmLevel = 1, gmVip = 0, gmMoney = 0, gmDiamond = 0;

    static java.io.File saveFile;
    static boolean created = false;
    static String charName = "Pemain";
    static long sex = 1, metier = 1, hair = 14, face = 1;

    /** Titik muncul di peta 1 (desa pemula), dalam petak 40 piksel. */
    static final int MAP_ID = 1, POS_X = 10, POS_Y = 18;

    /**
     * Sub-bagian data karakter yang wajib ada walau kosong. Bagian pertama berisi 4 slot formasi pet
     * bertanda kosong (index -1); tanpa itu tampilan peta Field error dan loading tidak pernah selesai.
     */
    static final String EMPTY_PARTS = "a201220a0608ffffffff0f0a0608ffffffff0f0a0608ffffffff0f0a0608ffffffff0f2200e20100e20200ea0200f202008203008a0300";
    static final String PROPERTY_PARTS = "0a02082812001a061a003a007a00221f1a1bca0200f20200fa0200820300aa0300ba0500c20500ca05009a06002a002a003224520062006a00da0100f201009a0200c20200ea0200f202008a03009203009a0300a203003a0042060a00120062004a0208285202082862006a0732003a00e2010072007a00";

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

    static int mapId = MAP_ID, posX = POS_X, posY = POS_Y;

    /** Titik muncul tiap tujuan, "peta:x:y" dalam petak, diambil dari berkas peta game. */
    static final String SPAWNS = "2:12:33;3:6:44;4:39:23;5:13:43;1000:8:31;1001:9:67;1002:8:25;1003:7:23;1004:8:11;1020:6:11;1021:8:7;1022:8:23;1023:29:16;1024:18:13;1025:34:10;1026:19:12;1027:21:12;1028:26:22;1029:9:6;1030:7:8;1031:7:7;1032:9:8;1033:9:11;1034:40:15;1035:10:18;1036:15:9;1037:24:11;1038:12:9;1039:11:7;1040:9:13;1041:89:19;1042:9:12;1043:37:9;1044:47:15;1045:68:64;1046:60:13;1047:53:13;1048:64:8;1049:37:6;1050:8:9;1051:10:9;1052:8:23;1060:10:19;1061:60:22;1062:10:20;1063:11:20;1064:9:21;1065:9:23;1066:11:6;1067:11:6;1068:8:28;1069:11:36;1070:35:8;1071:40:8;1072:7:33;1073:15:36;1074:19:9;1075:15:9;1076:15:37;1077:17:6;1080:27:6;1081:8:11;1082:9:13;1083:62:17;1084:9:6;1085:37:7;1086:10:21;1087:9:14;1088:9:34;1089:9:37;1090:36:9;1091:36:12;1092:37:9;1093:35:17;1094:62:8;1100:10:10;1101:10:37;1102:15:67;1103:10:35;1104:13:35;1105:11:8;1106:12:37;1107:7:23;1108:24:10;1109:40:21;1110:7:8;1111:10:7;1112:9:11;1113:12:10;1120:7:23;1121:6:23;1122:7:23;1123:6:23;1124:6:23;1125:6:9;1126:5:23;1127:8:37;1128:6:10;1129:8:31;1130:10:37;1131:8:31;1132:8:31;1133:7:31;1134:7:31;1135:8:23;1136:6:23;1137:32:23;1138:32:23;1139:32:23;1140:8:31;1200:8:31;1201:8:22;1202:16:61;1203:7:37;1204:7:11;1205:8:11;1206:64:30;1207:6:12;1208:8:12;1209:4:35;1:10:18";

    static byte[] moveTo(int target) {
        for (String entry : SPAWNS.split(";")) {
            String[] v = entry.split(":");
            if (Integer.parseInt(v[0]) == target) {
                mapId = target; posX = Integer.parseInt(v[1]); posY = Integer.parseInt(v[2]);
                return join(changeScene(), spawnMonsters());
            }
        }
        log("peta belum dikenal: " + target);
        return null;
    }

    static byte[] mapNotice() {
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        num(m, 2, mapId); num(m, 3, 1); num(m, 4, posX); num(m, 5, 1); num(m, 8, posY); num(m, 9, 1);
        return packet(3076, m);
    }

    /** Pindah peta saat bermain: game hanya memuat ulang peta lewat pesan "reconnect scene". */
    static byte[] changeScene() {
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        num(m, 1, mapId); num(m, 2, 1); num(m, 4, posY); num(m, 5, posX); num(m, 8, 1001);
        return packet(1045, m);
    }

    // ---- Monster ----

    /** Monster yang hidup atau baru mati: id entitas -> {templat, level, HP, HP penuh, x}. */
    static final java.util.Map<Integer, int[]> monsters = new java.util.LinkedHashMap<>();
    static int nextMonster = 5000;
    static final int DAMAGE = 100;
    /** HP penuh templat monster 27000..27013 (level 1 sampai 10) dari data game. */
    static final int[] MONSTER_HP = {250, 300, 350, 400, 450, 1000, 500, 550, 1200, 600, 650, 2000, 1600, 2000};
    static final int[] MONSTER_LEVEL = {1, 2, 3, 4, 5, 5, 6, 7, 7, 8, 9, 9, 10, 10};

    static byte[] join(byte[] a, byte[] b) {
        byte[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    /** Peta Field (1000 ke atas) diisi enam monster di sekitar titik muncul. */
    static byte[] spawnMonsters() {
        monsters.clear();
        if (mapId < 1000) return new byte[0];
        int[] offset = {4, 7, 10, 13, 16, 19};
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        for (int i = 0; i < offset.length; i++) {
            addMonster(list, (mapId + i % 3) % MONSTER_HP.length, posX + offset[i]);
        }
        log("monster dimunculkan di peta " + mapId);
        return packet(CREATE_NPC, list);
    }

    static final int CREATE_NPC = 2050;

    static void addMonster(ByteArrayOutputStream list, int kind, int x) {
        int id = nextMonster++, hp = MONSTER_HP[kind];
        monsters.put(id, new int[] {kind, MONSTER_LEVEL[kind], hp, hp, x});
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        num(m, 1, id); num(m, 2, 2); num(m, 3, 100); num(m, 4, MONSTER_LEVEL[kind]);
        num(m, 5, hp); num(m, 7, hp); num(m, 9, x); num(m, 10, posY); num(m, 11, 0);
        num(m, 12, 27000 + kind); num(m, 25, 1);
        sub(list, 1, m);
    }

    /** Dipanggil tiap ping: singkirkan monster mati dan munculkan penggantinya. */
    static byte[] respawn() {
        ByteArrayOutputStream gone = new ByteArrayOutputStream(), list = new ByteArrayOutputStream();
        java.util.List<int[]> dead = new java.util.ArrayList<>();
        java.util.Iterator<java.util.Map.Entry<Integer, int[]>> it = monsters.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<Integer, int[]> e = it.next();
            if (e.getValue()[2] <= 0) {
                num(gone, 1, e.getKey());
                dead.add(e.getValue());
                it.remove();
            }
        }
        if (dead.isEmpty()) return new byte[0];
        for (int[] d : dead) addMonster(list, d[0], d[4]);
        return join(packet(3075, gone), packet(CREATE_NPC, list));
    }

    static byte[] attack(byte[] data) {
        byte[] out = new byte[0];
        int[] p = {0};
        while (p[0] < data.length) {
            long key = readVarint(data, p);
            if ((key & 7) == 2) {
                p[0] += (int) Math.max(0, readVarint(data, p));
                continue;
            }
            long v = readVarint(data, p);
            if (key >>> 3 != 2) continue;
            int[] m = monsters.get((int) v);
            if (m == null || m[2] <= 0) continue;
            m[2] = Math.max(0, m[2] - DAMAGE);
            log("kena monster " + v + " sisa HP " + m[2]);
            ByteArrayOutputStream hp = new ByteArrayOutputStream();
            num(hp, 1, v); num(hp, 2, m[2]); num(hp, 3, m[3]);
            out = join(out, packet(2175, hp));
            if (m[2] == 0) {
                ByteArrayOutputStream die = new ByteArrayOutputStream();
                num(die, 1, v);
                out = join(out, packet(2081, die));
            }
        }
        return out;
    }

    static byte[] enterGame() {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        mapId = MAP_ID; posX = POS_X; posY = POS_Y;
        monsters.clear();
        byte[] map = mapNotice();
        all.write(map, 0, map.length);
        for (int part = 0; part < 2; part++) {
            ByteArrayOutputStream p = new ByteArrayOutputStream();
            num(p, 1, part); num(p, 2, 1); num(p, 3, 1001); num(p, 4, metier); num(p, 5, sex);
            num(p, 6, gmLevel); num(p, 13, gmMoney); num(p, 14, gmDiamond); num(p, 17, gmVip);
            num(p, 9, posY); num(p, 10, posX); num(p, 11, 1);
            num(p, 21, 1000); num(p, 22, 1000); num(p, 24, 100);
            // tampilan bawaan tiap kelas, diambil dari templat game (sex 0 = laki-laki, 1 = perempuan)
            int k = (int) Math.max(1, Math.min(4, metier)) - 1, s = sex == 1 ? 1 : 0;
            num(p, 25, FACE[s][k]); num(p, 26, HAIR[s][k]); num(p, 27, k + 1 + 100 * s);
            num(p, 55, System.currentTimeMillis() / 1000);
            hex(p, EMPTY_PARTS);

            ByteArrayOutputStream equip = new ByteArrayOutputStream();
            num(equip, 1, 16);
            item(equip, 2500 + 20 * k, 4, 2001); // baju
            item(equip, 1000 + 20 * k, 7, 2002); // senjata
            ByteArrayOutputStream property = new ByteArrayOutputStream();
            hex(property, PROPERTY_PARTS);
            sub(property, 11, equip);
            sub(p, 8, property);
            byte[] pro = packet(2048, p);
            all.write(pro, 0, pro.length);
        }
        byte[] stats = refreshProperty();
        all.write(stats, 0, stats.length);
        return all.toByteArray();
    }

    /** Kekuatan karakter. Tanpa kecepatan (15) dan lompat (14), karakter tidak bisa bergerak. */
    static byte[] refreshProperty() {
        ByteArrayOutputStream m = new ByteArrayOutputStream();
        num(m, 1, 1001); num(m, 2, 1000); num(m, 3, 1000);
        num(m, 14, 700); num(m, 15, 300); // nilai bawaan semua kelas di templat game
        return packet(2111, m);
    }

    static final int[][] HAIR = {{1, 2, 3, 23}, {50, 51, 52, 75}};
    static final int[][] FACE = {{1, 2, 3, 7}, {4, 5, 6, 8}};

    static void hex(ByteArrayOutputStream o, String h) {
        for (int i = 0; i < h.length(); i += 2) o.write(Integer.parseInt(h.substring(i, i + 2), 16));
    }

    static void sub(ByteArrayOutputStream o, int field, ByteArrayOutputStream body) {
        varint(o, field << 3 | 2); varint(o, body.size());
        o.write(body.toByteArray(), 0, body.size());
    }

    /** Satu perlengkapan di dalam kotak barang. */
    static void item(ByteArrayOutputStream box, int id, int slot, int guid) {
        ByteArrayOutputStream detail = new ByteArrayOutputStream(), content = new ByteArrayOutputStream();
        num(detail, 1, 1); num(detail, 2, 2);
        sub(content, 1, detail);
        ByteArrayOutputStream it = new ByteArrayOutputStream();
        num(it, 1, id); num(it, 2, 1); num(it, 3, slot); num(it, 7, guid);
        sub(it, 9, content);
        sub(box, 2, it);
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

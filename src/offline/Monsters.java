package offline;

import java.io.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.InflaterInputStream;

/** Monster peta Field: posisi dan kekuatannya dibaca dari berkas game di penyimpanan HP. */
class Monsters {
    static File gameDir = new File("/sdcard/mxw2_gb_56en");
    private static final int PATROL = 3; // petak ke kiri/kanan dari tempat asal

    private static class M {
        int id, template, level, hp, maxHp, attack, skill, homeX, x, y;
    }

    private static final Map<Integer, M> alive = new LinkedHashMap<>();
    private static final Random random = new Random();
    private static int nextId = 5000;
    private static Archive config, templates;

    static synchronized void clear() { alive.clear(); }

    static synchronized int count() { return alive.size(); }

    /** Semua monster peta ini menurut config/scene/PETA_monster.xml. */
    static synchronized byte[] spawn(int mapId) {
        alive.clear();
        if (mapId < 1000) return new byte[0]; // kota tetap aman
        try {
            if (config == null) config = new Archive(new File(gameDir, "data/config.xml"));
            if (templates == null) templates = new Archive(new File(gameDir, "data/template.xml"));
            byte[] xml = config.get("config/scene/" + mapId + "_monster.xml");
            if (xml == null) return new byte[0];
            ByteArrayOutputStream list = new ByteArrayOutputStream();
            Matcher block = Pattern.compile("<m>(.*?)</m>", Pattern.DOTALL).matcher(new String(xml, "UTF-8"));
            while (block.find() && alive.size() < 80) {
                M m = new M();
                m.template = tag(block.group(1), "id");
                m.homeX = m.x = tag(block.group(1), "x") / 40;
                m.y = tag(block.group(1), "y") / 40;
                Map<?, ?> t = (Map<?, ?>) templates.object(String.valueOf(m.template));
                if (t == null) continue;
                m.level = ((Number) t.get("initLevel")).intValue();
                m.maxHp = ((Number) t.get("hPMax")).intValue();
                m.attack = ((Number) t.get("physicAttack")).intValue();
                Object skills = t.get("skills");
                if (skills instanceof Map && !((Map<?, ?>) skills).isEmpty()) {
                    m.skill = ((Number) ((Map<?, ?>) skills).values().iterator().next()).intValue();
                }
                add(list, m);
            }
            Server.log("monster di peta " + mapId + ": " + alive.size());
            return alive.isEmpty() ? new byte[0] : Server.packet(2050, list);
        } catch (Exception e) {
            Server.log("gagal baca data monster: " + e);
            return new byte[0];
        }
    }

    private static int tag(String s, String name) {
        Matcher m = Pattern.compile("<" + name + ">\\s*(\\d+)").matcher(s);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    private static void add(ByteArrayOutputStream list, M m) {
        m.id = nextId++;
        m.hp = m.maxHp;
        m.x = m.homeX;
        alive.put(m.id, m);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        Server.num(o, 1, m.id); Server.num(o, 2, 2); Server.num(o, 3, 100); Server.num(o, 4, m.level);
        Server.num(o, 5, m.hp); Server.num(o, 7, m.maxHp); Server.num(o, 9, m.x); Server.num(o, 10, m.y);
        Server.num(o, 11, 0); Server.num(o, 12, m.template); Server.num(o, 25, 1);
        Server.sub(list, 1, o);
    }

    /** Dipanggil tiap ping: ganti monster yang mati, lalu sebagian yang hidup berjalan. */
    static synchronized byte[] tick() {
        ByteArrayOutputStream gone = new ByteArrayOutputStream(), list = new ByteArrayOutputStream();
        List<M> dead = new ArrayList<>();
        for (Iterator<M> it = alive.values().iterator(); it.hasNext(); ) {
            M m = it.next();
            if (m.hp <= 0) {
                Server.num(gone, 1, m.id);
                dead.add(m);
                it.remove();
            }
        }
        byte[] out = new byte[0];
        if (!dead.isEmpty()) {
            for (M m : dead) add(list, m);
            out = Server.join(Server.packet(3075, gone), Server.packet(2050, list));
        }
        for (M m : alive.values()) {
            if (m.hp < m.maxHp || near(m) || random.nextBoolean()) continue; // yang sedang bertarung tetap diam
            int to = Math.max(1, m.homeX + random.nextInt(2 * PATROL + 1) - PATROL);
            if (to == m.x) continue;
            ByteArrayOutputStream path = new ByteArrayOutputStream();
            Server.num(path, 1, m.id); Server.num(path, 2, m.y); Server.num(path, 3, to);
            Server.num(path, 4, m.y); Server.num(path, 5, m.x);
            m.x = to;
            out = Server.join(out, Server.packet(3073, path));
        }
        return out;
    }

    // ---- Serangan monster ----

    static final int MAX_HP = 1000;
    private static int playerHp = MAX_HP, playerX, playerY, quiet;

    /** Posisi pemain dalam piksel, dari pesan gerak game. */
    static synchronized void playerAt(long x, long y) {
        playerX = (int) x / 40;
        playerY = (int) y / 40;
    }

    static synchronized void resetPlayer() { playerHp = MAX_HP; }

    private static boolean near(M m) {
        return Math.abs(m.x - playerX) <= 3 && Math.abs(m.y - playerY) <= 1;
    }

    /** Dipanggil tiap 2 detik: monster di dekat pemain memukul; kalau aman, HP pulih pelan-pelan. */
    static synchronized byte[] strike(int defense) {
        byte[] out = new byte[0];
        int attackers = 0;
        for (M m : alive.values()) {
            if (m.hp <= 0 || !near(m) || attackers >= 3) continue;
            attackers++;
            int damage = Math.max(1, m.attack / Math.max(1, defense));
            playerHp = Math.max(1, playerHp - damage); // tidak sampai mati: layar mati belum ditangani
            // "prepare skill": memutar animasi serangan dan menghadapkan monster ke pemain
            ByteArrayOutputStream swing = new ByteArrayOutputStream();
            Server.num(swing, 1, m.id); Server.num(swing, 2, m.skill); Server.num(swing, 3, m.x);
            Server.num(swing, 4, m.y); Server.num(swing, 5, playerX < m.x ? 4 : 0); Server.num(swing, 6, 1001);
            out = Server.join(out, Server.packet(2414, swing));
            ByteArrayOutputStream r = new ByteArrayOutputStream();
            Server.num(r, 1, 3); Server.num(r, 2, damage); Server.num(r, 3, playerHp);
            Server.num(r, 4, 0); Server.num(r, 5, 0);
            ByteArrayOutputStream target = new ByteArrayOutputStream();
            Server.num(target, 1, 1001);
            Server.sub(target, 2, r);
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            Server.num(f, 1, m.id); Server.num(f, 2, m.skill);
            Server.sub(f, 3, target);
            out = Server.join(out, Server.packet(2404, f));
        }
        if (attackers > 0) {
            quiet = 0;
            Server.log("diserang " + attackers + " monster, HP " + playerHp);
        } else if (playerHp < MAX_HP && ++quiet >= 2) {
            playerHp = Math.min(MAX_HP, playerHp + 100);
        } else {
            return out;
        }
        ByteArrayOutputStream hp = new ByteArrayOutputStream();
        Server.num(hp, 1, 1001); Server.num(hp, 2, playerHp); Server.num(hp, 3, MAX_HP);
        return Server.join(out, Server.packet(2175, hp));
    }

    /** Daftar sasaran dikirim game (field 2); server mengurangi HP dan menyatakan mati. */
    static synchronized byte[] attack(byte[] data, int damage) {
        byte[] out = new byte[0];
        int[] p = {0};
        while (p[0] < data.length) {
            long key = Server.readVarint(data, p);
            if ((key & 7) == 2) {
                int n = (int) Server.readVarint(data, p);
                p[0] += Math.max(0, n);
                continue;
            }
            long v = Server.readVarint(data, p);
            if (key >>> 3 != 2) continue;
            M m = alive.get((int) v);
            if (m == null || m.hp <= 0) continue;
            m.hp = Math.max(0, m.hp - damage);
            Server.log("kena monster " + v + " sisa HP " + m.hp);
            ByteArrayOutputStream hp = new ByteArrayOutputStream();
            Server.num(hp, 1, v); Server.num(hp, 2, m.hp); Server.num(hp, 3, m.maxHp);
            out = Server.join(out, Server.packet(2175, hp));
            if (m.hp == 0) {
                ByteArrayOutputStream die = new ByteArrayOutputStream();
                Server.num(die, 1, v);
                out = Server.join(out, Server.packet(2081, die));
            }
        }
        return out;
    }

    /** Arsip data game: banyak entri zlib, indeks AMF3 di akhir, 4 byte terakhir = letak indeks. */
    static class Archive {
        private final byte[] d;
        private final Map<?, ?> index;

        Archive(File f) throws IOException {
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                d = new byte[(int) r.length()];
                r.readFully(d);
            }
            int n = d.length;
            int at = (d[n - 4] & 255) | (d[n - 3] & 255) << 8 | (d[n - 2] & 255) << 16 | (d[n - 1] & 255) << 24;
            index = (Map<?, ?>) new Amf(inflate(at, n - 4 - at)).read();
        }

        private byte[] inflate(int off, int len) throws IOException {
            if (len < 2 || d[off] != 0x78) return Arrays.copyOfRange(d, off, off + len);
            InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(d, off, len));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
            return o.toByteArray();
        }

        byte[] get(String key) throws IOException {
            Map<?, ?> e = (Map<?, ?>) index.get(key);
            if (e == null) return null;
            return inflate(((Number) e.get("offset")).intValue(), ((Number) e.get("length")).intValue());
        }

        Object object(String key) throws IOException {
            byte[] raw = get(key);
            return raw == null ? null : new Amf(raw).read();
        }
    }

    /** Pembaca AMF3 seperlunya untuk data game. */
    private static class Amf {
        private final DataInputStream in;
        private final List<String> strings = new ArrayList<>();
        private final List<Object[]> traits = new ArrayList<>();

        Amf(byte[] d) { in = new DataInputStream(new ByteArrayInputStream(d)); }

        private int u29() throws IOException {
            int v = 0;
            for (int i = 0; i < 3; i++) {
                int x = in.readUnsignedByte();
                v = v << 7 | (x & 127);
                if (x < 128) return v;
            }
            return v << 8 | in.readUnsignedByte();
        }

        private String string() throws IOException {
            int h = u29();
            if ((h & 1) == 0) return strings.get(h >> 1);
            byte[] b = new byte[h >> 1];
            in.readFully(b);
            String s = new String(b, "UTF-8");
            if (!s.isEmpty()) strings.add(s);
            return s;
        }

        Object read() throws IOException {
            int type = in.readUnsignedByte();
            if (type <= 1) return null;
            if (type <= 3) return type == 3;
            if (type == 4) {
                int v = u29();
                return v >= 1 << 28 ? v - (1 << 29) : v;
            }
            if (type == 5) return in.readDouble();
            if (type == 6) return string();
            if (type == 9) {
                int h = u29();
                if ((h & 1) == 0) return null;
                Map<String, Object> map = new LinkedHashMap<>();
                for (String k; !(k = string()).isEmpty(); ) map.put(k, read());
                for (int i = 0; i < h >> 1; i++) map.put(String.valueOf(i), read());
                return map;
            }
            if (type == 10) {
                int h = u29();
                if ((h & 1) == 0) return null;
                Object[] t;
                if ((h & 2) == 0) {
                    t = traits.get(h >> 2);
                } else {
                    string(); // nama kelas
                    String[] names = new String[h >> 4];
                    for (int i = 0; i < names.length; i++) names[i] = string();
                    t = new Object[] {(h & 8) != 0, names};
                    traits.add(t);
                }
                Map<String, Object> map = new LinkedHashMap<>();
                for (String name : (String[]) t[1]) map.put(name, read());
                if ((Boolean) t[0]) {
                    for (String k; !(k = string()).isEmpty(); ) map.put(k, read());
                }
                return map;
            }
            throw new IOException("tipe AMF3 tidak dikenal: " + type);
        }
    }
}

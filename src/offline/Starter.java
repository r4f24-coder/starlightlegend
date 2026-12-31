package offline;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;

/** Dijalankan Android otomatis saat aplikasi dibuka, jadi kode game tidak perlu diubah. */
public class Starter extends ContentProvider {
    @Override public boolean onCreate() {
        try {
            File dir = getContext().getObbDir();
            dir.mkdirs();
            File log = new File(dir, "log.txt");
            log.delete();
            Runtime.getRuntime().exec(new String[] {"logcat", "-v", "time", "-f", log.getAbsolutePath()});
        } catch (Exception e) {
            System.out.println("OFFLINE log gagal: " + e);
        }
        File game = new File(Environment.getExternalStorageDirectory(), "mxw2_gb_56en");
        write(new File(game, "isTest.xml"),
                "<root debug=\"1\" QaTest=\"0\"><server id=\"1\" name=\"Offline\" ip=\"127.0.0.1\" "
                + "port=\"9000\" status=\"1\" world=\"1\" mark=\"0\" channel=\"0\" placard=\"\"/></root>");
        write(new File(game, "updateConfig.xml"),
                "<root><android><url>127.0.0.1:8080</url><ver>40</ver><loginPackage>off</loginPackage></android></root>");
        // Tandai "paket peta sudah lengkap" agar game tidak mengunduh dari server lama.
        writeBytes(new File(game, ".partpackage"), new byte[16]);
        redirectAdminServer(new File(game, "GameConfig.xml"));
        Server.saveFile = new File(getContext().getFilesDir(), "karakter.dat");
        Server.load();
        Gm.start((android.app.Application) getContext().getApplicationContext());
        Thread t = new Thread(new Server());
        t.setDaemon(true);
        t.start();
        return true;
    }
    /** Arahkan server admin lama ke server di dalam APK. */
    private static void redirectAdminServer(File f) {
        if (!f.isFile()) return;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            byte[] data = new byte[(int) r.length()];
            r.readFully(data);
            String text = new String(data, "UTF-8");
            write(f, text.replaceAll("<gmServer>[^<]*</gmServer>", "<gmServer>127.0.0.1:8080</gmServer>"));
        } catch (Exception e) {
            System.out.println("OFFLINE gagal ubah " + f + ": " + e);
        }
    }

    private static void writeBytes(File f, byte[] data) {
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(data);
            System.out.println("OFFLINE tulis " + f);
        } catch (Exception e) {
            System.out.println("OFFLINE gagal tulis " + f + ": " + e);
        }
    }

    private static void write(File f, String text) {
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(text.getBytes("UTF-8"));
            System.out.println("OFFLINE tulis " + f);
        } catch (Exception e) {
            System.out.println("OFFLINE gagal tulis " + f + ": " + e);
        }
    }

    @Override public Cursor query(Uri u, String[] a, String b, String[] c, String d) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String a, String[] b) { return 0; }
    @Override public int update(Uri u, ContentValues v, String a, String[] b) { return 0; }
}

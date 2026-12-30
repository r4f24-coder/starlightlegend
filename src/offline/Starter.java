package offline;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;

/** Dijalankan Android otomatis saat aplikasi dibuka, jadi kode game tidak perlu diubah. */
public class Starter extends ContentProvider {
    @Override public boolean onCreate() {
                try {
            java.io.File dir = getContext().getObbDir();
            dir.mkdirs();
            java.io.File f = new java.io.File(dir, "log.txt");
            f.delete();
            Runtime.getRuntime().exec(new String[] {"logcat", "-v", "time", "-f", f.getAbsolutePath()});
        } catch (Exception e) {
            System.out.println("OFFLINE log gagal: " + e);
        }
        Thread t = new Thread(new Server());
        t.setDaemon(true);
        t.start();
        return true;
    }
    @Override public Cursor query(Uri u, String[] a, String b, String[] c, String d) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String a, String[] b) { return 0; }
    @Override public int update(Uri u, ContentValues v, String a, String[] b) { return 0; }
}

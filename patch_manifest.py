import sys, pathlib
p = pathlib.Path(sys.argv[1]); s = p.read_text(encoding="utf-8")
tambah = '<provider android:name="offline.Starter" android:authorities="com.gamebegin.starlightlegend.en.offline" android:exported="false"/>'
assert "</application>" in s
p.write_text(s.replace("</application>", tambah + "</application>"), encoding="utf-8")

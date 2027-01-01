package app.ntucool.companion;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.HttpsURLConnection;

/**
 * Cache only public map data. Search terms, viewed rooms and user positions never leave the device.
 */
final class MapLayers {
    enum Campus {
        MAIN("121.529,25.007,121.553,25.025", 1800, 1490),
        MEDICAL("121.517,25.034,121.530,25.046", 980, 996);

        final String bbox;
        final RectF world;
        final int width, height;

        Campus(String coordinates, int w, int h) {
            bbox = coordinates;
            width = w;
            height = h;
            String[] v = coordinates.split(",");
            world =
                    new RectF(
                            CampusBuildings.x(Double.parseDouble(v[0])),
                            CampusBuildings.y(Double.parseDouble(v[3])),
                            CampusBuildings.x(Double.parseDouble(v[2])),
                            CampusBuildings.y(Double.parseDouble(v[1])));
        }

        String image(boolean zh) {
            return "https://map.ntu.edu.tw/geoserver/wms?service=WMS&version=1.1.1&request=GetMap&layers="
                    + (zh ? "new_ntu_base" : "ntu_base_en")
                    + "&styles=&format=image/png&transparent=true&srs=EPSG:4326&bbox="
                    + bbox
                    + "&width="
                    + width
                    + "&height="
                    + height;
        }
    }

    private static final int LIMIT = 3_000_000;
    private static final long WEEK = 7L * 86400000L;
    private final Context app;

    MapLayers(Context c) {
        app = c.getApplicationContext();
    }

    private static byte[] get(String address) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(address).openConnection();
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setConnectTimeout(7500);
        connection.setReadTimeout(12000);
        try {
            if (connection.getResponseCode() != 200 || connection.getContentLengthLong() > LIMIT)
                throw new IOException();
            try (InputStream in = connection.getInputStream()) {
                return TermDates.bytes(in, LIMIT);
            }
        } finally {
            connection.disconnect();
        }
    }

    private AtomicFile file(String name) {
        return new AtomicFile(new File(app.getCacheDir(), "ntu-map-" + name));
    }

    boolean stale(String name) {
        long last = file(name).getBaseFile().lastModified();
        return last <= 0 || System.currentTimeMillis() - last > WEEK;
    }

    private byte[] cached(String name) throws IOException {
        try (FileInputStream in = file(name).openRead()) {
            return TermDates.bytes(in, LIMIT);
        }
    }

    private void store(String name, byte[] bytes) {
        AtomicFile target = file(name);
        FileOutputStream out = null;
        try {
            out = target.startWrite();
            out.write(bytes);
            target.finishWrite(out);
        } catch (IOException e) {
            if (out != null) target.failWrite(out);
        }
    }

    CampusBuildings buildings(boolean local) throws IOException {
        byte[] data = local ? cached("buildings") : get(CampusBuildings.LAYER);
        String json = new String(data, StandardCharsets.UTF_8);
        CampusBuildings result = CampusBuildings.parse(json);
        if (!local) {
            try {
                JSONArray features = new JSONObject(json).getJSONArray("features");
                for (int i = 0; i < features.length(); i++) {
                    JSONObject f = features.getJSONObject(i), src = f.optJSONObject("properties");
                    JSONObject props = new JSONObject();
                    for (String field :
                            new String[] {
                                "name", "name_ch", "name_en", "name_e", "num", "code", "nickname"
                            }) props.put(field, Board.str(src, field));
                    f.put("properties", props);
                }
                String minimal =
                        new JSONObject()
                                .put("type", "FeatureCollection")
                                .put("features", features)
                                .toString();
                store("buildings", minimal.getBytes(StandardCharsets.UTF_8));
            } catch (org.json.JSONException ignored) {
                /* The validated live result is still usable. */
            }
        }
        return result;
    }

    String key(Campus layer, boolean zh) {
        return layer.name() + (zh ? "-zh" : "-en") + ".png";
    }

    Bitmap image(Campus layer, boolean zh, boolean local) throws IOException {
        String name = key(layer, zh);
        byte[] bytes = local ? cached(name) : get(layer.image(zh));
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
        if (opt.outWidth != layer.width
                || opt.outHeight != layer.height
                || !"image/png".equals(opt.outMimeType)) throw new IOException();
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bitmap == null) throw new IOException();
        if (!local) store(name, bytes);
        return bitmap;
    }
}

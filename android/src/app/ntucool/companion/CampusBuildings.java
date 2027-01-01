package app.ntucool.companion;

import static app.ntucool.companion.Board.str;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Project NTU's public WFS building polygons into a local, metre-scale coordinate system. */
final class CampusBuildings {
    private static final Pattern SEPARATORS = Pattern.compile("[\\p{Punct}\\p{Z}\\s]+");
    private static final Pattern SPACES = Pattern.compile("[\\p{Cc}\\p{Cf}\\s]+");
    static final String LAYER =
            "https://map.ntu.edu.tw/geoserver/wfs?service=WFS&version=1.0.0"
                + "&request=GetFeature&typename=ntu_building_bound&outputFormat=application/json&srsName=EPSG:4326";

    static float x(double lon) {
        return (float) ((lon - 121.538) * 100900);
    }

    static float y(double lat) {
        return (float) ((25.017 - lat) * 111200);
    }

    static final class Building {
        final String zh, en, aliases;
        private final String zhKey, enKey;
        final List<float[]> rings = new ArrayList<>();
        float west = Float.MAX_VALUE,
                east = -Float.MAX_VALUE,
                north = Float.MAX_VALUE,
                south = -Float.MAX_VALUE;

        Building(JSONObject data) {
            String chinese = field(data, "name_ch", "name");
            String english = field(data, "name_en", "name_e");
            zhKey = fold(chinese);
            enKey = fold(english);
            zh = zhKey.isEmpty() ? "" : chinese;
            en = enKey.isEmpty() ? "" : english;
            // Normalize names once, so sorting results never does this on the UI thread.
            aliases =
                    zhKey
                            + enKey
                            + fold(
                                    str(data, "nickname")
                                            + " "
                                            + str(data, "num")
                                            + " "
                                            + str(data, "code"));
        }

        float cx() {
            return (west + east) / 2;
        }

        float cy() {
            return (north + south) / 2;
        }

        String name(boolean chinese) {
            return (chinese && !zh.isEmpty() || en.isEmpty()) ? zh : en;
        }

        boolean contains(float x, float y) {
            if (x < west || x > east || y < north || y > south) return false;
            boolean within = false;
            for (float[] ring : rings)
                for (int i = 0, j = ring.length - 2; i < ring.length; j = i, i += 2)
                    if ((ring[i + 1] > y) != (ring[j + 1] > y)
                            && x
                                    < (ring[j] - ring[i])
                                                    * (y - ring[i + 1])
                                                    / (ring[j + 1] - ring[i + 1])
                                            + ring[i]) within = !within;
            return within;
        }

        int rank(String query) {
            String z = zhKey, e = enKey;
            if (z.equals(query) || e.equals(query)) return 0;
            if (("library".equals(query) && "mainlibrary".equals(e))
                    || ("圖書館".equals(query) && "總圖書館".equals(z))) return 0;
            if (z.startsWith(query) || e.startsWith(query)) return 1;
            if (z.contains(query) || e.contains(query)) return 2;
            return aliases.contains(query) ? 3 : 4;
        }

        private static String field(JSONObject obj, String field, String fallback) {
            String value = str(obj, field).trim();
            if (value.isEmpty()) value = str(obj, fallback);
            value = SPACES.matcher(value).replaceAll(" ").trim();
            return value.substring(0, Math.min(value.length(), 180));
        }
    }

    static String fold(String input) {
        return SEPARATORS
                .matcher(
                        Normalizer.normalize(input, Normalizer.Form.NFKC)
                                .toLowerCase(Locale.ROOT)
                                .replace("臺", "台"))
                .replaceAll("");
    }

    static String room(String name) {
        String key =
                Normalizer.normalize(name, Normalizer.Form.NFKC)
                        .trim()
                        .replaceAll("\\s*[AB]?\\d{2,4}[A-Z]?\\s*(?:教室|室)?$", "");
        switch (key) {
            case "共":
                return "共同教學館";
            case "新":
                return "新生教學館";
            case "普":
                return "普通教學館";
            case "博雅":
                return "博雅教學館";
            case "綜":
                return "綜合教學館";
            case "資":
            case "資訊工程館":
                return "德田館";
            case "天數":
                return "天文數學館";
            case "農化二":
                return "農化新館";
            default:
                return key.isEmpty() ? name : key;
        }
    }

    final List<Building> all = new ArrayList<>();

    List<Building> search(String query, boolean zh) {
        String part = fold(query);
        List<Building> found = new ArrayList<>();
        for (Building b : all) if (part.isEmpty() || b.aliases.contains(part)) found.add(b);
        if (found.isEmpty() && !room(query).equals(query)) {
            String hint = fold(room(query));
            if (!hint.isEmpty()) for (Building b : all) if (b.aliases.contains(hint)) found.add(b);
        }
        found.sort(
                Comparator.comparingInt((Building b) -> part.isEmpty() ? 0 : b.rank(part))
                        .thenComparingInt(b -> part.isEmpty() ? 0 : b.name(zh).length())
                        .thenComparing(b -> b.name(zh), String.CASE_INSENSITIVE_ORDER));
        return found;
    }

    static CampusBuildings parse(String json) throws IOException {
        CampusBuildings map = new CampusBuildings();
        try {
            JSONObject featureCollection = new JSONObject(json);
            JSONArray list = featureCollection.getJSONArray("features");
            if (list.length() > 1200 || !"FeatureCollection".equals(str(featureCollection, "type")))
                throw new IOException();
            int points = 0;
            for (int k = 0; k < list.length(); k++) {
                JSONObject feature = list.optJSONObject(k);
                if (feature == null) continue;
                JSONObject geo = feature.optJSONObject("geometry");
                if (geo == null || !"MultiPolygon".equals(str(geo, "type"))) continue;
                Building b = new Building(feature.optJSONObject("properties"));
                if (b.zh.isEmpty() && b.en.isEmpty()) continue;
                JSONArray polygons = geo.getJSONArray("coordinates");
                for (int n = 0; n < polygons.length(); n++) {
                    JSONArray poly = polygons.getJSONArray(n);
                    for (int r = 0; r < poly.length(); r++) {
                        JSONArray ring = poly.getJSONArray(r);
                        if (ring.length() < 3) continue;
                        if ((points += ring.length()) > 100000) throw new IOException();
                        float[] xy = new float[ring.length() * 2];
                        boolean valid = true;
                        for (int p = 0; p < ring.length(); p++) {
                            JSONArray pos = ring.getJSONArray(p);
                            double lon = pos.getDouble(0), lat = pos.getDouble(1);
                            if (!(lon > 119 && lon < 123 && lat > 21 && lat < 26)) {
                                valid = false;
                                break;
                            }
                            xy[p * 2] = x(lon);
                            xy[p * 2 + 1] = y(lat);
                        }
                        if (!valid) continue;
                        for (int i = 0; i < xy.length; i += 2) {
                            b.west = Math.min(b.west, xy[i]);
                            b.east = Math.max(b.east, xy[i]);
                            b.north = Math.min(b.north, xy[i + 1]);
                            b.south = Math.max(b.south, xy[i + 1]);
                        }
                        b.rings.add(xy);
                    }
                }
                if (!b.rings.isEmpty()) map.all.add(b);
            }
        } catch (JSONException | IllegalArgumentException invalid) {
            throw new IOException("Invalid campus map", invalid);
        }
        if (map.all.isEmpty()) throw new IOException("No building information");
        return map;
    }
}

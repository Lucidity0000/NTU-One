package app.ntucool.companion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class BuildingsTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1) {
            CampusBuildings publicMap = CampusBuildings.parse(Files.readString(Path.of(args[0])));
            check(publicMap.all.size() > 250);
            check(publicMap.search("library", false).get(0).name(false).equals("Main Library"));
            for (String search :
                    new String[] {"新505", "共104", "圖書館", "library", "Xinsheng", "CSIE", "博雅"}) {
                check(!publicMap.search(search, false).isEmpty());
                System.out.println(
                        search + "  " + publicMap.search(search, false).get(0).name(false));
            }
            System.out.println("Read " + publicMap.all.size() + " named campus buildings.");
        }
        String json =
                "{type:'FeatureCollection',features:[{properties:{name_ch:'新生教學館',name_en:'Xinsheng"
                    + " Lecture Building',nickname:'小禮堂'},"
                    + "geometry:{type:'MultiPolygon',coordinates:[[[[121.53,25.02],[121.54,25.02],[121.54,25.01],[121.53,25.01]]]]}}]}";
        CampusBuildings map = CampusBuildings.parse(json);
        check(map.all.size() == 1);
        CampusBuildings.Building b = map.all.get(0);
        check(map.search("ＸｉｎＳＨＥＮＧ", false).get(0) == b);
        check(map.search("新505", true).get(0) == b);
        check(map.search("小禮堂", true).get(0) == b);
        check(map.search("Unknown", false).isEmpty());
        check(b.contains(b.cx(), b.cy()) && !b.contains(b.east + 1, b.cy()));
        check(
                MyNtuSites.find("map") != null
                        && MyNtuSites.automaticEntry("https://map.ntu.edu.tw/", true).isEmpty());
        check(CampusUrls.allowed("https://map.ntu.edu.tw/"));
        check(!CampusUrls.allowed("https://map.ntu.edu.tw.invalid/"));
        try {
            CampusBuildings.parse(json.replace("121.53", "125.53"));
            throw new AssertionError();
        } catch (IOException ok) {
        }
        System.out.println(
                "PASS  Campus building boundaries, bilingual aliases, room shorthand, public entry"
                    + " and offline data");
    }
}

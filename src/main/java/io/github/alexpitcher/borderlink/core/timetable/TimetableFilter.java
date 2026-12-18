package io.github.alexpitcher.borderlink.core.timetable;

import java.util.Locale;

/** Search and filters of the dashboard's timetable: free text over everything shown, plus station, route and platform. Empty means "any". Case-insensitive substring match. */
public record TimetableFilter(String text, String station, String route, String platform) {

    public static final int MAX = 40;
    public static final TimetableFilter ANY = new TimetableFilter("", "", "", "");

    public TimetableFilter {
        text = norm(text);
        station = norm(station);
        route = norm(route);
        platform = norm(platform);
    }

    private static String norm(String s) {
        if (s == null) return "";
        String t = s.strip().toLowerCase(Locale.ROOT);
        return t.length() > MAX ? t.substring(0, MAX) : t;
    }

    public boolean matches(ServiceRow r) {
        if (!station.isEmpty() && !r.station().toLowerCase(Locale.ROOT).contains(station)) return false;
        if (!platform.isEmpty() && !r.platformName().toLowerCase(Locale.ROOT).equals(platform) && !r.platformName().toLowerCase(Locale.ROOT).contains(platform)) return false;
        if (!route.isEmpty() && !(r.routeName() + " " + r.routeNumber()).toLowerCase(Locale.ROOT).contains(route)) return false;
        if (text.isEmpty()) return true;
        String all = (r.destination() + " " + r.routeName() + " " + r.routeNumber() + " " + r.station() + " " + r.platformName()).toLowerCase(Locale.ROOT);
        return all.contains(text);
    }
}

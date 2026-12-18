package io.github.alexpitcher.borderlink.core.timetable;

/**
 * One service as MTR's timetable reports it, plus where it is. {@code scheduledMs} is the time with no delay ({@code arrival - deviation}); {@code expectedMs} is what MTR
 * predicts. Read-only information: nothing here can change a train.
 */
public record ServiceRow(ServiceKey key, long expectedMs, long departureMs, long deviationMs, boolean realtime, boolean terminating,
                         String destination, String routeName, String routeNumber, int routeColour, String platformName, String station, String country) {

    public ServiceRow {
        destination = destination == null ? "" : destination;
        routeName = routeName == null ? "" : routeName;
        routeNumber = routeNumber == null ? "" : routeNumber;
        platformName = platformName == null ? "" : platformName;
        station = station == null ? "" : station;
        country = country == null ? "" : country;
    }

    public long scheduledMs() { return key.scheduledMs(); }
}

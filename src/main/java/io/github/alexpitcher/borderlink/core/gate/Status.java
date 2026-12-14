package io.github.alexpitcher.borderlink.core.gate;

/** Lang keys for what a gate displays. Text and symbols convey state, never colour alone. */
public final class Status {
    public static final String READY = "borderlink.status.ready";
    public static final String PLEASE_ENTER = "borderlink.status.please_enter";
    public static final String ONE_AT_A_TIME = "borderlink.status.one_at_a_time";
    public static final String CLOSING = "borderlink.status.closing";
    public static final String CHECKING = "borderlink.status.checking";
    public static final String APPROVED = "borderlink.status.approved";
    public static final String CROSSED = "borderlink.status.crossed";
    public static final String RETURN_TO_ENTRANCE = "borderlink.status.return_to_entrance";
    public static final String PLEASE_EXIT_ENTRANCE = "borderlink.status.please_exit_entrance";
    public static final String TIMED_OUT = "borderlink.status.timed_out";
    public static final String INTERRUPTED = "borderlink.status.interrupted";
    public static final String OUT_OF_SERVICE = "borderlink.status.out_of_service";
    public static final String CLOSED_BY_ADMIN = "borderlink.status.closed_by_admin";
    public static final String MAINTENANCE = "borderlink.status.maintenance";
    public static final String EMERGENCY = "borderlink.status.emergency";
    public static final String PRESENT_PASSPORT = "borderlink.status.present_passport";
    public static final String BUSY = "borderlink.status.busy";
    /** A staffed booth with no officer at its desk: out of service until one is back. */
    public static final String UNSTAFFED = "borderlink.status.unstaffed";

    private Status() {}
}

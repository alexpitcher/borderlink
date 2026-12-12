package io.github.alexpitcher.borderlink.core.dashboard;

/**
 * An order-sensitive 128-bit digest of a stream of numbers and strings, used to decide whether something outside our
 * control (a railway network read from another mod) has changed. It is a change detector, not a security feature: two lanes
 * with different mixing make an accidental collision (a change that leaves the digest equal) astronomically unlikely, unlike
 * an arithmetic sum, where unrelated changes can cancel out.
 */
public final class Fingerprint {

    /** The finished digest; compare with {@link #equals}. */
    public record Digest(long high, long low) {}

    private long a = 0x9E3779B97F4A7C15L, b = 0xC2B2AE3D27D4EB4FL;
    private long count;

    public Fingerprint add(long v) {
        a = mix(a ^ v) + count;
        b = mix(b + v * 0xFF51AFD7ED558CCDL + 0x2545F4914F6CDD1DL) ^ Long.rotateLeft(a, 29);
        count++;
        return this;
    }

    public Fingerprint add(double v) { return add(Double.doubleToLongBits(v)); }

    public Fingerprint add(boolean v) { return add(v ? 1L : 0L); }

    /** Strings are hashed in full (FNV-1a over UTF-16 units) together with their length, so "ab","c" differs from "a","bc". */
    public Fingerprint add(String s) {
        long h = 0xCBF29CE484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001B3L; }
        return add(h).add((long) s.length());
    }

    /** Marks the boundary between two groups so that moving an item from one group to the next changes the digest. */
    public Fingerprint group(int size) { return add(0x7FFFFFFFFFFFFFFL ^ size); }

    public Digest digest() { return new Digest(mix(a ^ count), mix(b ^ Long.rotateRight(count, 17))); }

    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}

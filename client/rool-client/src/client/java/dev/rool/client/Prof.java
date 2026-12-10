package dev.rool.client;

import java.util.Map;
import java.util.TreeMap;

/** A tiny profiler for the developer test: only active with -Droolclient.profile=true, free otherwise. */
public final class Prof {
	public static final boolean ON = Boolean.getBoolean("roolclient.profile");
	private static final Map<String, long[]> TIMES = new TreeMap<>();

	private Prof() {}

	public static long start() {
		return ON ? System.nanoTime() : 0L;
	}

	public static void stop(String key, long started) {
		if (!ON) {
			return;
		}
		long[] t = TIMES.computeIfAbsent(key, k -> new long[2]);
		t[0] += System.nanoTime() - started;
		t[1]++;
	}

	/** One line per measured thing: average microseconds per call, and how many calls. */
	public static String report() {
		StringBuilder sb = new StringBuilder("\n");
		for (var e : TIMES.entrySet()) {
			sb.append(String.format("  %-22s %8.1f us/call  x%d%n", e.getKey(), e.getValue()[0] / 1000.0 / e.getValue()[1], e.getValue()[1]));
		}
		return sb.toString();
	}
}

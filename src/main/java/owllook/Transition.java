package owllook;

/**
 * A value that eases between 0 and 1. The caller passes in the time (in nanoseconds), so every
 * reading within one frame agrees and the class can be tested without a real clock.
 */
public final class Transition {
	private static final long NANOS_PER_MILLI = 1_000_000L;

	private float from;
	private float to;
	private long start;
	private long duration;

	public void jumpTo(float value) {
		from = value;
		to = value;
		duration = 0;
	}

	/**
	 * Starts moving towards {@code target} from wherever the value is right now.
	 *
	 * @param fullMillis how long the whole way from 0 to 1 takes; a shorter way takes
	 *                   proportionally less, and 0 jumps straight to the target
	 */
	public void animateTo(float target, int fullMillis, long now) {
		float current = valueAt(now);
		from = current;
		to = target;
		start = now;
		duration = (long) (fullMillis * NANOS_PER_MILLI * (double) Math.abs(target - current));
	}

	public float valueAt(long now) {
		if (isDoneAt(now)) {
			return to;
		}

		float remaining = 1.0f - Math.max(0L, now - start) / (float) duration;
		float eased = 1.0f - remaining * remaining * remaining;
		return from + (to - from) * eased;
	}

	public boolean isDoneAt(long now) {
		return duration <= 0 || now - start >= duration;
	}
}

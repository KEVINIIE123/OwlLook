package owllook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TransitionTest {
	private static final long MS = 1_000_000L;
	/** A clock reading that is far from 0, and negative, as System.nanoTime() may be. */
	private static final long T0 = -5_000_000_000L;

	private final Transition transition = new Transition();

	@Test
	void startsAndEndsExactly() {
		transition.animateTo(1.0f, 250, T0);

		assertEquals(0.0f, transition.valueAt(T0));
		assertFalse(transition.isDoneAt(T0 + 249 * MS));
		assertEquals(1.0f, transition.valueAt(T0 + 250 * MS));
		assertTrue(transition.isDoneAt(T0 + 250 * MS));
		assertEquals(1.0f, transition.valueAt(T0 + 9000 * MS));
	}

	@Test
	void onlyMovesForwardAndSlowsDown() {
		transition.animateTo(1.0f, 200, T0);
		float previous = 0.0f;
		float previousStep = Float.MAX_VALUE;

		for (int ms = 10; ms <= 200; ms += 10) {
			float value = transition.valueAt(T0 + ms * MS);
			float step = value - previous;
			assertTrue(step > 0, "went backwards at " + ms);
			assertTrue(step < previousStep, "sped up at " + ms);
			previous = value;
			previousStep = step;
		}
	}

	@Test
	void zeroMillisecondsJumps() {
		transition.animateTo(1.0f, 0, T0);

		assertTrue(transition.isDoneAt(T0));
		assertEquals(1.0f, transition.valueAt(T0));
	}

	@Test
	void turningAroundHalfwayDoesNotJumpAndTakesProportionallyLess() {
		transition.animateTo(1.0f, 400, T0);
		long turn = T0 + 50 * MS;
		float reached = transition.valueAt(turn);
		assertTrue(reached > 0.1f && reached < 0.9f);

		transition.animateTo(0.0f, 1000, turn);

		assertEquals(reached, transition.valueAt(turn), 1e-6f);
		assertFalse(transition.isDoneAt(turn + (long) (reached * 1000 * 0.99) * MS));
		assertTrue(transition.isDoneAt(turn + (long) (reached * 1000 * 1.01) * MS));
		assertEquals(0.0f, transition.valueAt(turn + 1000 * MS));
	}

	@Test
	void animatingToTheCurrentValueIsDoneRightAway() {
		transition.jumpTo(0.0f);
		transition.animateTo(0.0f, 1000, T0);

		assertTrue(transition.isDoneAt(T0));
	}
}

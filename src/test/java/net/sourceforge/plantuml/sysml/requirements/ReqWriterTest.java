package net.sourceforge.plantuml.sysml.requirements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** The doc text of the boxes of the requirements view. */
class ReqWriterTest {

	@Test
	void the_first_paragraph_on_one_line() {
		assertEquals("The kettle shall boil water in at most 180 s.",
				ReqWriter.clean("The kettle shall boil water\nin at most 180 s.\n\n#table(\n  columns: 2,\n)"));
		assertEquals("One.", ReqWriter.clean("\n\nOne.\r\n  \t\r\nTwo."));
		assertEquals("Only one.", ReqWriter.clean("Only one."));
	}

	@Test
	void a_long_paragraph_is_cut() {
		final String word = "word ";
		final String doc = word.repeat(50) + "\n\nNext.";
		final String text = ReqWriter.clean(doc);
		assertEquals(true, text.endsWith("…"));
		assertEquals(true, text.length() <= ReqWriter.TEXT_LENGTH + 1);
	}

	@Test
	void no_text() {
		assertNull(ReqWriter.clean(null));
		assertNull(ReqWriter.clean(" \n\n "));
	}
}

/* ========================================================================
 * PlantUML : a free UML diagram generator
 * ========================================================================
 *
 * (C) Copyright 2009-2024, Arnaud Roques
 *
 * Project Info:  https://plantuml.com
 *
 * If you like this project or if you find it useful, you can support us at:
 *
 * https://plantuml.com/patreon (only 1$ per month!)
 * https://plantuml.com/paypal
 *
 * This file is part of PlantUML.
 *
 * PlantUML is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * PlantUML distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public
 * License for more details.
 *
 * You should have received a copy of the GNU General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301,
 * USA.
 *
 *
 * Original Author:  David Fyfe
 *
 *
 */
package net.sourceforge.plantuml.sysml;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The layout of a saved view: the <code>layout</code> attribute of its
 * <code>DiagramView</code> metadata, one hint per line.
 *
 * <pre>
 * 'SYS-001' left of 'SYS-002'
 * 'BEH-001'::top::idle above 'BEH-001'::top::heating
 * 'BEH-001'::top::init first
 * 'IC-001'::pumpSystem::A1::J1 on right
 * 'PA-050' at (980, 260)
 * order 'SQ-001'::interaction::lifelines::user, 'SQ-001'::interaction::lifelines::system
 * </pre>
 *
 * An element is named the way an <code>expose</code> names it: an ID, then
 * the path to the element (see {@link SysmlNames}); a name that is not a
 * basic name is written between quotes. The hints are kept in the form of
 * the references the SVG has (<code>data-sysml-name</code>), so that the
 * diagram finds the element of a hint among the ones it draws:
 * <code>!pragma sysml_layout &lt;hint&gt;</code>, one per hint, after the
 * generated source. A hint whose element the diagram does not draw is a
 * warning, not an error: the model changes under a saved layout.
 * <ul>
 * <li><code>left of</code>, <code>right of</code>, <code>above</code>,
 * <code>below</code>: where an element is drawn next to another;</li>
 * <li><code>first</code>, <code>last</code>: the element starts or ends the
 * flow of the diagram;</li>
 * <li><code>on left</code>, <code>on right</code>, <code>on top</code>,
 * <code>on bottom</code>: the side of its owner a port is drawn on;</li>
 * <li><code>at (x, y)</code>: where an element is drawn, in pixels from the
 * top left corner of its owner;</li>
 * <li><code>order A, B, C</code>: the order of the lifelines of a sequence
 * view.</li>
 * </ul>
 * The diagram follows the hints as far as its layout allows (see
 * <code>ElkSysmlLayout</code>): an element placed along the flow of the
 * layered layout (above another when the diagram goes down) is drawn in a
 * later layer; across the flow, it is ordered against the elements of the same
 * layer at the top level of the diagram. A sequence view takes only
 * <code>order</code>, which no other view takes. An element <code>at (x, y)</code>
 * is moved there after the layout, with what it holds, and the edges that
 * join it to the rest of the diagram are routed again; the other elements
 * stay where the layout put them.
 */
public final class SysmlLayout {

	/** The name of the pragma. */
	public static final String PRAGMA = "sysml_layout";

	public enum Kind {
		LEFT_OF("left of"), RIGHT_OF("right of"), ABOVE("above"), BELOW("below"), FIRST("first"), LAST("last"),
		SIDE("on"), AT("at"), ORDER("order");

		private final String keyword;

		Kind(String keyword) {
			this.keyword = keyword;
		}

		public String getKeyword() {
			return keyword;
		}
	}

	/** One hint. */
	public static final class Hint {
		private final Kind kind;
		private final List<String> keys;
		private final String side;
		private final double x;
		private final double y;

		private Hint(Kind kind, List<String> keys, String side, double x, double y) {
			this.kind = kind;
			this.keys = Collections.unmodifiableList(keys);
			this.side = side;
			this.x = x;
			this.y = y;
		}

		public Kind getKind() {
			return kind;
		}

		/**
		 * The elements, as references: the element placed, then the one it is
		 * placed against (<code>left of</code>...), or the lifelines in order.
		 */
		public List<String> getKeys() {
			return keys;
		}

		/** <code>left</code>, <code>right</code>, <code>top</code> or <code>bottom</code>, for {@link Kind#SIDE}. */
		public String getSide() {
			return side;
		}

		public double getX() {
			return x;
		}

		public double getY() {
			return y;
		}

		/** The hint as it is written, with the keys in the form of references. */
		@Override
		public String toString() {
			switch (kind) {
			case ORDER:
				return "order " + String.join(", ", keys);
			case FIRST:
			case LAST:
				return keys.get(0) + " " + kind.getKeyword();
			case SIDE:
				return keys.get(0) + " on " + side;
			case AT:
				return keys.get(0) + " at (" + number(x) + ", " + number(y) + ")";
			default:
				return keys.get(0) + " " + kind.getKeyword() + " " + keys.get(1);
			}
		}
	}

	private static final List<String> SIDES = Arrays.asList("left", "right", "top", "bottom");

	private final List<Hint> hints;

	private SysmlLayout(List<Hint> hints) {
		this.hints = Collections.unmodifiableList(hints);
	}

	public List<Hint> getHints() {
		return hints;
	}

	/**
	 * The hints of a <code>layout</code> attribute.
	 *
	 * @param location where the attribute is, for the errors
	 */
	public static SysmlLayout parse(String text, String location) throws SysmlException {
		final List<Hint> result = new ArrayList<>();
		if (text != null) {
			final String[] lines = text.split("\r?\n", -1);
			for (int i = 0; i < lines.length; i++) {
				final String line = lines[i].trim();
				if (line.isEmpty())
					continue;
				try {
					result.add(new Scanner(line).hint());
				} catch (IllegalArgumentException e) {
					throw new SysmlException(location + ": layout line " + (i + 1) + " '" + line + "': "
							+ e.getMessage());
				}
			}
		}
		return new SysmlLayout(result);
	}

	/** One hint: <code>sysml_layout</code> pragma values are parsed back with it. */
	public static Hint parseHint(String line) {
		return new Scanner(line.trim()).hint();
	}

	/** Reads one line. Errors are {@link IllegalArgumentException}s with the reason. */
	private static final class Scanner {
		private final String s;
		private int pos;

		private Scanner(String s) {
			this.s = s;
		}

		private Hint hint() {
			if (word("order")) {
				final List<String> keys = new ArrayList<>();
				keys.add(reference());
				while (symbol(','))
					keys.add(reference());
				end();
				if (keys.size() < 2)
					throw new IllegalArgumentException("order needs two elements or more");
				return new Hint(Kind.ORDER, keys, null, 0, 0);
			}
			final String key = reference();
			final List<String> keys = new ArrayList<>();
			keys.add(key);
			if (word("left")) {
				expectWord("of");
				return relative(Kind.LEFT_OF, keys);
			}
			if (word("right")) {
				expectWord("of");
				return relative(Kind.RIGHT_OF, keys);
			}
			if (word("above"))
				return relative(Kind.ABOVE, keys);
			if (word("below"))
				return relative(Kind.BELOW, keys);
			if (word("first")) {
				end();
				return new Hint(Kind.FIRST, keys, null, 0, 0);
			}
			if (word("last")) {
				end();
				return new Hint(Kind.LAST, keys, null, 0, 0);
			}
			if (word("on")) {
				final String side = name().toLowerCase(Locale.ROOT);
				if (SIDES.contains(side) == false)
					throw new IllegalArgumentException("expected left, right, top or bottom after 'on'");
				end();
				return new Hint(Kind.SIDE, keys, side, 0, 0);
			}
			if (word("at")) {
				expect('(');
				final double x = number();
				expect(',');
				final double y = number();
				expect(')');
				end();
				return new Hint(Kind.AT, keys, null, x, y);
			}
			throw new IllegalArgumentException(
					"expected left of, right of, above, below, first, last, on <side> or at (x, y) after " + key);
		}

		private Hint relative(Kind kind, List<String> keys) {
			keys.add(reference());
			end();
			if (keys.get(0).equals(keys.get(1)))
				throw new IllegalArgumentException("an element cannot be placed against itself");
			return new Hint(kind, keys, null, 0, 0);
		}

		/** <code>'BEH-001'::top::idle</code>, in the form of {@link SysmlNames#reference}. */
		private String reference() {
			final List<String> segments = new ArrayList<>();
			segments.add(SysmlNames.quote(segment()));
			while (true) {
				skipSpaces();
				if (s.startsWith("::", pos) == false)
					break;
				pos += 2;
				segments.add(SysmlNames.quote(segment()));
			}
			return String.join("::", segments);
		}

		private String segment() {
			skipSpaces();
			if (pos < s.length() && s.charAt(pos) == '\'') {
				final StringBuilder sb = new StringBuilder();
				for (pos++; pos < s.length(); pos++) {
					final char c = s.charAt(pos);
					if (c == '\\' && pos + 1 < s.length()) {
						sb.append(s.charAt(++pos));
					} else if (c == '\'') {
						pos++;
						if (sb.length() == 0)
							throw new IllegalArgumentException("empty name");
						return sb.toString();
					} else {
						sb.append(c);
					}
				}
				throw new IllegalArgumentException("a quote is not closed");
			}
			final String name = name();
			if (name.isEmpty())
				throw new IllegalArgumentException(pos < s.length() ? "unexpected '" + s.charAt(pos) + "'"
						: "expected an element");
			return name;
		}

		/** An unquoted name; item IDs may be written without quotes (<code>SYS-001</code>). */
		private String name() {
			skipSpaces();
			final int start = pos;
			while (pos < s.length()) {
				final char c = s.charAt(pos);
				if (Character.isLetterOrDigit(c) || c == '_' || c == '-')
					pos++;
				else
					break;
			}
			return s.substring(start, pos);
		}

		private boolean word(String word) {
			skipSpaces();
			final int end = pos + word.length();
			if (s.regionMatches(true, pos, word, 0, word.length())
					&& (end == s.length() || Character.isLetterOrDigit(s.charAt(end)) == false)) {
				pos = end;
				return true;
			}
			return false;
		}

		private void expectWord(String word) {
			if (word(word) == false)
				throw new IllegalArgumentException("expected '" + word + "'");
		}

		private boolean symbol(char c) {
			skipSpaces();
			if (pos < s.length() && s.charAt(pos) == c) {
				pos++;
				return true;
			}
			return false;
		}

		private void expect(char c) {
			if (symbol(c) == false)
				throw new IllegalArgumentException("expected '" + c + "'");
		}

		private double number() {
			skipSpaces();
			final int start = pos;
			if (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+'))
				pos++;
			while (pos < s.length() && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.'))
				pos++;
			try {
				return Double.parseDouble(s.substring(start, pos));
			} catch (NumberFormatException e) {
				throw new IllegalArgumentException("expected a number");
			}
		}

		private void end() {
			skipSpaces();
			if (pos < s.length())
				throw new IllegalArgumentException("unexpected '" + s.substring(pos) + "'");
		}

		private void skipSpaces() {
			while (pos < s.length() && Character.isWhitespace(s.charAt(pos)))
				pos++;
		}
	}

	private static String number(double d) {
		if (d == Math.rint(d) && Math.abs(d) < 1e15)
			return String.valueOf((long) d);
		return String.valueOf(d);
	}

}

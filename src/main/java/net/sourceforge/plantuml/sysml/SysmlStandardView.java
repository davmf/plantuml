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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The view definitions of the SysML v2 standard library
 * (<code>StandardViewDefinitions</code>) that a saved view may be typed by,
 * and the generators (profiles and views) that draw each of them.
 *
 * <pre>
 * view &lt;'VIEW-001'&gt; 'Heating only' : StateTransitionView {
 *     expose 'BEH-001'::top::heating::**;
 * }
 * view &lt;'VIEW-004'&gt; 'Hardware types' : GeneralView {
 *     expose 'TRK-HW'::**;
 *     filter &#64;SysML::PartDefinition;
 * }
 * </pre>
 *
 * A view is typed by a standard view definition directly (by name, by short
 * name, qualified or not), or through a <code>view def</code> of the files
 * that specializes one; the filters of such a definition apply too. Within a
 * {@link #GENERAL} view, the metaclasses its filters name
 * (<code>&#64;SysML::RequirementUsage</code>...) choose between the
 * requirements, use case and definitions views.
 * <p>
 * The geometry, grid and browser views are not diagrams, nor are the
 * renderings <code>asElementTable</code> and <code>asTextualNotation</code>:
 * a view typed or rendered so is refused.
 */
public enum SysmlStandardView {

	GENERAL("GeneralView", "gv", "requirements", "usecases", "definitions"),
	INTERCONNECTION("InterconnectionView", "iv", "interconnect", "interpcba", "cots", "pcba", "swarch"),
	ACTION_FLOW("ActionFlowView", "afv", "activity"),
	STATE_TRANSITION("StateTransitionView", "stv", "statemachine"),
	SEQUENCE("SequenceView", "sv", "sequence"),
	GEOMETRY("GeometryView", "gev"),
	GRID("GridView", "grv"),
	BROWSER("BrowserView", "bv");

	/** The metaclass name prefixes of the requirements view. */
	private static final List<String> REQUIREMENT_METACLASSES = Arrays.asList("Requirement", "Concern",
			"VerificationCase", "AnalysisCase", "SatisfyRequirement");

	/** The metaclass name prefixes of the use case view. */
	private static final List<String> USE_CASE_METACLASSES = Arrays.asList("UseCase", "IncludeUseCase");

	/** The renderings that make no diagram. */
	private static final Set<String> NOT_DIAGRAMS = new HashSet<>(
			Arrays.asList("asElementTable", "asTextualNotation", "TabularRendering", "TextualRendering"));

	/** <code>&#64;SysML::PartUsage</code>, <code>&#64; PartUsage</code>. */
	private static final Pattern METACLASS = Pattern
			.compile("@\\s*((?:'[^']*'|\\w+)(?:\\s*::\\s*(?:'[^']*'|\\w+))*)");

	private final String name;
	private final String shortName;
	private final List<String> generators;

	private SysmlStandardView(String name, String shortName, String... generators) {
		this.name = name;
		this.shortName = shortName;
		this.generators = Collections.unmodifiableList(Arrays.asList(generators));
	}

	/** The name in the standard library: <code>StateTransitionView</code>. */
	public String getName() {
		return name;
	}

	/** The names of the generators that draw it, in the order they are tried. */
	public List<String> getGenerators() {
		return generators;
	}

	public boolean isDiagram() {
		return generators.isEmpty() == false;
	}

	/** The standard view of this name or short name, possibly qualified. */
	static SysmlStandardView byName(String written) {
		final String simple = lastSegment(written);
		for (SysmlStandardView v : values())
			if (v.name.equals(simple) || v.shortName.equals(simple))
				return v;
		return null;
	}

	/**
	 * What a view usage is typed by: the standard view and the generators to
	 * try, in order; <code>null</code> when it is typed by none (directly or
	 * through the view definitions of the files).
	 */
	static Typed resolve(SysmlNode view, List<SysmlNode> parsed) throws SysmlException {
		final List<String> filters = new ArrayList<>();
		collectFilters(view, filters);
		final SysmlStandardView kind = kindOf(view, parsed, filters, new HashSet<SysmlNode>());
		checkRenderings(view);
		if (kind == null)
			return null;
		if (kind.isDiagram() == false)
			throw new SysmlException(view.getLocation() + ": view '" + label(view) + "' is a " + kind.name
					+ ", which is not drawn as a diagram (expected a GeneralView, InterconnectionView, ActionFlowView,"
					+ " StateTransitionView or SequenceView)");
		if (kind != GENERAL)
			return new Typed(kind, kind.generators);
		return new Typed(kind, generalGenerators(filters));
	}

	/** A view typed by a standard view, with the generators to try. */
	static final class Typed {
		private final SysmlStandardView kind;
		private final List<String> generators;

		private Typed(SysmlStandardView kind, List<String> generators) {
			this.kind = kind;
			this.generators = Collections.unmodifiableList(generators);
		}

		SysmlStandardView getKind() {
			return kind;
		}

		List<String> getGenerators() {
			return generators;
		}
	}

	/**
	 * The generators of a general view: those whose metaclasses the filters
	 * name, in the order named, else all three.
	 */
	static List<String> generalGenerators(List<String> filters) {
		final List<String> result = new ArrayList<>();
		for (String filter : filters) {
			final Matcher m = METACLASS.matcher(filter);
			while (m.find()) {
				final String generator = generatorOf(lastSegment(m.group(1)));
				if (generator != null && result.contains(generator) == false)
					result.add(generator);
			}
		}
		return result.isEmpty() ? new ArrayList<>(GENERAL.generators) : result;
	}

	private static String generatorOf(String metaclass) {
		for (String prefix : REQUIREMENT_METACLASSES)
			if (metaclass.startsWith(prefix))
				return "requirements";
		for (String prefix : USE_CASE_METACLASSES)
			if (metaclass.startsWith(prefix))
				return "usecases";
		if (metaclass.endsWith("Definition"))
			return "definitions";
		return null;
	}

	private static SysmlStandardView kindOf(SysmlNode node, List<SysmlNode> parsed, List<String> filters,
			Set<SysmlNode> seen) {
		if (seen.add(node) == false)
			return null;
		final List<String> supertypes = new ArrayList<>(node.getTypes());
		supertypes.addAll(node.getSpecializes());
		for (String written : supertypes) {
			final SysmlStandardView standard = byName(written);
			if (standard != null)
				return standard;
			final SysmlNode definition = findViewDefinition(parsed, lastSegment(written));
			if (definition != null) {
				collectFilters(definition, filters);
				final SysmlStandardView inherited = kindOf(definition, parsed, filters, seen);
				if (inherited != null)
					return inherited;
			}
		}
		return null;
	}

	private static void collectFilters(SysmlNode owner, List<String> filters) {
		for (SysmlNode member : owner.getChildren())
			if (member.isKeyword("filter") && member.getValue() != null)
				filters.add(member.getValue().getRaw());
	}

	private static void checkRenderings(SysmlNode view) throws SysmlException {
		for (SysmlNode member : view.getChildren()) {
			if (member.isKeyword("render") == false)
				continue;
			final String rendering = member.getType() != null ? member.getType() : member.getName();
			if (rendering != null && NOT_DIAGRAMS.contains(lastSegment(rendering)))
				throw new SysmlException(member.getLocation() + ": view '" + label(view) + "' renders "
						+ lastSegment(rendering) + ", which is not a diagram");
		}
	}

	private static SysmlNode findViewDefinition(List<SysmlNode> parsed, String name) {
		final List<SysmlNode> todo = new ArrayList<>(parsed);
		while (todo.isEmpty() == false) {
			final SysmlNode n = todo.remove(0);
			if (n.isKeyword("view") && n.isDefinition() && (name.equals(n.getName()) || name.equals(n.getShortName())))
				return n;
			todo.addAll(n.getChildren());
		}
		return null;
	}

	private static String label(SysmlNode view) {
		if (view.getShortName() != null)
			return view.getShortName();
		return view.getName() == null ? "" : view.getName();
	}

	/** <code>StandardViewDefinitions::'GeneralView'</code> gives <code>GeneralView</code>. */
	static String lastSegment(String written) {
		final String[] segments = written.trim().split("\\s*::\\s*");
		String last = segments[segments.length - 1].trim();
		if (last.length() > 1 && last.startsWith("'") && last.endsWith("'"))
			last = last.substring(1, last.length() - 1);
		return last;
	}

}

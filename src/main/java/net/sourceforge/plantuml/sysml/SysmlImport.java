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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import net.sourceforge.plantuml.sysml.activity.ActProfile;
import net.sourceforge.plantuml.sysml.definitions.DefProfile;
import net.sourceforge.plantuml.sysml.interconnect.IcProfile;
import net.sourceforge.plantuml.sysml.interpcba.CotsProfile;
import net.sourceforge.plantuml.sysml.interpcba.IpProfile;
import net.sourceforge.plantuml.sysml.pcba.PcbaProfile;
import net.sourceforge.plantuml.sysml.requirements.ReqView;
import net.sourceforge.plantuml.sysml.requirements.UseCaseView;
import net.sourceforge.plantuml.sysml.sequence.SeqProfile;
import net.sourceforge.plantuml.sysml.statemachine.SmProfile;
import net.sourceforge.plantuml.sysml.swarch.SwProfile;
import net.sourceforge.plantuml.sysml.timing.TimingProfile;

/**
 * The whole import of <code>!include_sysml</code>, from the text of the files
 * to the generated source: parses every file, finds the diagram root, picks
 * the profile that draws it and writes it. Shared by the directive and by the
 * browser engine, which hands over text it holds rather than files.
 * <p>
 * Without <code>profile=</code>, the profiles are tried in the order of
 * {@link #PROFILES}: system-level profiles come before the ones whose roots
 * they use as parts (an InterconnectSystem file set often holds PCBAs too).
 * TimingProfile comes first: a TimingDiagram is never part of another
 * profile's root, but its file set holds the boards and state machines its
 * lifelines reference.
 * <p>
 * <code>view=</code> selects one of {@link #VIEWS} instead: generators that
 * draw plain SysML v2 (requirements, definitions...) rather than one profile.
 * Every file set has roots for them, so they are only tried without being
 * asked for when no profile has a root at all: see {@link #FALLBACK_VIEWS}.
 */
public final class SysmlImport {

	public static final List<SysmlProfile> PROFILES = Collections.unmodifiableList(Arrays.<SysmlProfile>asList(
			new TimingProfile(), new IcProfile(), new IpProfile(), new SmProfile(), new SeqProfile(), new ActProfile(),
			new SwProfile(), new PcbaProfile(), new CotsProfile()));

	/**
	 * The views, selected by name with <code>view=</code>. A view implements
	 * {@link SysmlProfile}; its {@link SysmlProfile#getName()} is the value of
	 * <code>view=</code>.
	 */
	public static final List<SysmlProfile> VIEWS = Collections.unmodifiableList(Arrays.<SysmlProfile>asList(
	// views are registered here, one per line
			new DefProfile(),
			new ReqView(),
			new UseCaseView()));

	/**
	 * The views tried, in this order, when the files hold no root of any
	 * profile and neither <code>profile=</code> nor <code>view=</code> is
	 * given: plain SysML v2 is then drawn by the first view that has something
	 * to draw (use cases, else requirements, else definitions).
	 */
	private static final List<String> FALLBACK_VIEWS = Collections
			.unmodifiableList(Arrays.asList("usecases", "requirements", "definitions"));

	private SysmlImport() {
	}

	/**
	 * @param names             the file names, for messages and the leading
	 *                          comment
	 * @param texts             the content of each file, in the same order
	 * @param options           the <code>key=value</code> options of the
	 *                          directive
	 * @param isFunctionDefined tells which label functions the diagram already
	 *                          defines: only the others get a default
	 */
	public static List<String> importSysml(List<String> names, List<String> texts, Map<String, String> options,
			Predicate<String> isFunctionDefined) throws SysmlException {
		final List<SysmlNode> parsed = parse(names, texts);
		final SysmlDiagramView diagram = options.containsKey(SysmlOptions.DIAGRAM)
				? SysmlDiagramView.expand(parsed, options)
				: null;
		final List<String> lines = importParsed(names, parsed,
				diagram == null ? new SysmlOptions(options) : diagram.toSysmlOptions(), isFunctionDefined, diagram);
		if (diagram == null)
			return lines;
		final List<String> result = new ArrayList<>(diagram.getBefore());
		result.addAll(lines);
		result.addAll(staleLayout(diagram, lines));
		result.addAll(diagram.getAfter());
		return result;
	}

	/**
	 * Refuses the hints of a view's layout that its diagram cannot follow: a
	 * sequence view orders its lifelines and nothing else, a timing view takes
	 * no hint, and only a sequence view has lifelines to order.
	 */
	private static void checkLayout(SysmlDiagramView diagram, SysmlProfile profile) throws SysmlException {
		final boolean sequence = profile instanceof SeqProfile;
		for (SysmlLayout.Hint hint : diagram.getLayout().getHints()) {
			final boolean order = hint.getKind() == SysmlLayout.Kind.ORDER;
			final String refused;
			if (sequence && order == false)
				refused = "a sequence view takes only order hints (order A, B, C)";
			else if (sequence == false && profile.isGraphLayout() == false)
				refused = "the " + profile.getName() + " view takes no layout hint";
			else if (sequence == false && order)
				refused = "order is for the lifelines of a sequence view";
			else
				continue;
			throw new SysmlException("view " + diagram.getId() + ": layout '" + hint + "': " + refused);
		}
	}

	/**
	 * A warning for each element of the view's layout that the diagram does not
	 * draw: an element renamed or removed since the layout was saved.
	 */
	private static List<String> staleLayout(SysmlDiagramView diagram, List<String> lines) {
		final String prefix = "!pragma " + SysmlNames.PRAGMA + " ";
		final Set<String> drawn = new HashSet<>();
		for (String line : lines)
			if (line.startsWith(prefix)) {
				final String[] aliasAndReference = line.substring(prefix.length()).split(" ", 2);
				if (aliasAndReference.length == 2)
					drawn.add(aliasAndReference[1]);
			}
		final Set<String> stale = new LinkedHashSet<>();
		for (SysmlLayout.Hint hint : diagram.getLayout().getHints())
			for (String key : hint.getKeys())
				if (drawn.contains(key) == false)
					stale.add(key);
		final List<String> result = new ArrayList<>();
		for (String key : stale)
			result.add("' sysml warning: view " + diagram.getId() + ": the layout names " + key
					+ ", which the diagram does not draw");
		return result;
	}

	private static List<String> importParsed(List<String> names, List<SysmlNode> parsed, SysmlOptions parsedOptions,
			Predicate<String> isFunctionDefined, SysmlDiagramView diagram) throws SysmlException {
		final Description description = describe(parsed, parsedOptions);
		final Root selected = description.getSelected();
		if (selected == null) {
			final String typed = parsedOptions.getStandardView() == null ? ""
					: " for a " + parsedOptions.getStandardView().getName();
			if (parsedOptions.getRoot() != null)
				throw new SysmlException("no diagram root named '" + parsedOptions.getRoot() + "'" + typed
						+ (description.roots.isEmpty() ? "" : " (found: " + description.foundList() + ")"));
			final List<String> expected = new ArrayList<>();
			for (SysmlProfile profile : selectProfiles(parsedOptions))
				expected.add("'" + profile.getRootDescription() + "'");
			throw new SysmlException(
					"no diagram root found" + typed + " (expected " + String.join(", ", expected) + ")");
		}
		Map<String, List<String>> optionKeys = selected.profile.getOptionKeys();
		if (VIEWS.contains(selected.profile)) {
			optionKeys = new LinkedHashMap<>(optionKeys);
			optionKeys.put(SysmlOptions.VIEW, null);
		} else if (parsedOptions.getView() != null && optionKeys.containsKey(SysmlOptions.VIEW) == false) {
			throw new SysmlException("unknown view '" + parsedOptions.getView() + "' (expected one of "
					+ viewNames() + ")");
		}
		parsedOptions.check(selected.profile.getName(), optionKeys);
		if (diagram != null)
			checkLayout(diagram, selected.profile);
		final List<String> lines = selected.profile.generate(selected.model, selected.node, parsedOptions,
				String.join(" ", names), isFunctionDefined);
		if (selected.profile.isGraphLayout() && parsedOptions.isElk()) {
			final List<String> result = new ArrayList<>(lines.size() + 1);
			result.add("!pragma layout elk");
			result.addAll(lines);
			return result;
		}
		return lines;
	}

	/**
	 * What the files hold, for a user interface: every root of every profile
	 * (in the order {@link #importSysml} tries them) and the one it would
	 * draw with these options. Only <code>root=</code> and
	 * <code>profile=</code> matter here; the other options are not checked.
	 */
	public static Description describe(List<String> names, List<String> texts, Map<String, String> options)
			throws SysmlException {
		final List<SysmlNode> parsed = parse(names, texts);
		if (options.containsKey(SysmlOptions.DIAGRAM))
			return describe(parsed, SysmlDiagramView.expand(parsed, options).toSysmlOptions());
		return describe(parsed, new SysmlOptions(options));
	}

	/** Most files kept by {@link #PARSED}; past it, the cache starts again. */
	private static final int PARSED_LIMIT = 4096;

	/**
	 * The last parse of each file, by name, with the text it was parsed from.
	 * A host that draws many diagrams of the same file set (StrictDoc draws one
	 * per item, from every file of the project) parses each file once: a file
	 * is parsed again only when its text changes. Parsed nodes are never
	 * modified afterwards (models and generators only read them), so they can
	 * be shared.
	 */
	private static final Map<String, Parsed> PARSED = new HashMap<>();

	private static final class Parsed {
		private final String text;
		private final SysmlNode root;

		private Parsed(String text, SysmlNode root) {
			this.text = text;
			this.root = root;
		}
	}

	private static List<SysmlNode> parse(List<String> names, List<String> texts) throws SysmlException {
		if (names.size() != texts.size())
			throw new IllegalArgumentException("names and texts differ in size");
		final List<SysmlNode> parsed = new ArrayList<>();
		for (int i = 0; i < names.size(); i++)
			parsed.add(parse(names.get(i), texts.get(i)));
		return parsed;
	}

	private static SysmlNode parse(String name, String text) throws SysmlException {
		synchronized (PARSED) {
			final Parsed cached = PARSED.get(name);
			if (cached != null && cached.text.equals(text))
				return cached.root;
		}
		final SysmlNode root = SysmlParser.parse(name, text);
		synchronized (PARSED) {
			if (PARSED.size() >= PARSED_LIMIT)
				PARSED.clear();
			PARSED.put(name, new Parsed(text, root));
		}
		return root;
	}

	private static Description describe(List<SysmlNode> parsed, SysmlOptions options) throws SysmlException {
		final Description result = new Description();
		result.diagrams.addAll(SysmlDiagramView.findViews(parsed));
		// A typed view tries its views only when they have something to draw,
		// as the fallback does: a view has roots in every file set.
		final boolean typed = options.getGenerators() != null;
		for (SysmlProfile profile : selectProfiles(options))
			addRoots(result, profile, parsed, options, typed && VIEWS.contains(profile));
		if (result.roots.isEmpty() && options.getProfile() == null && options.getView() == null && typed == false)
			for (String name : FALLBACK_VIEWS)
				if (addRoots(result, findView(name), parsed, options, true))
					break;
		return result;
	}

	/**
	 * @param ifDrawable only add the roots when the generator has something to
	 *                   draw
	 * @return whether roots were added
	 */
	private static boolean addRoots(Description result, SysmlProfile profile, List<SysmlNode> parsed,
			SysmlOptions options, boolean ifDrawable) {
		final String rootName = options.getRoot();
		final SysmlModel model = new SysmlModel(profile.getStopNames());
		for (SysmlNode root : parsed)
			model.add(root);
		if (ifDrawable && profile.isDrawable(model) == false)
			return false;
		final int before = result.roots.size();
		final SysmlWorkspace workspace = new SysmlWorkspace(parsed);
		for (SysmlNode node : profile.findRoots(model)) {
			final Root root = new Root(profile, model, node, workspace.getItemId(node));
			result.roots.add(root);
			if (result.selected == null && (rootName == null || rootName.equals(node.getName())
					|| rootName.equals(node.getQualifiedName()) || rootName.equals(node.getShortName())
					|| rootName.equals(workspace.getItemId(node))))
				result.selected = root;
		}
		return result.roots.size() > before;
	}

	/** See {@link SysmlImport#describe}. */
	public static final class Description {
		private final List<Root> roots = new ArrayList<>();
		private final List<SysmlDiagramView.ViewInfo> diagrams = new ArrayList<>();
		private Root selected;

		/** The saved views (SysML <code>view</code> usages) of the files, for <code>diagram=</code>. */
		public List<SysmlDiagramView.ViewInfo> getDiagrams() {
			return Collections.unmodifiableList(diagrams);
		}

		public List<Root> getRoots() {
			return Collections.unmodifiableList(roots);
		}

		/** The root that would be drawn, or <code>null</code>. */
		public Root getSelected() {
			return selected;
		}

		private String foundList() {
			final List<String> found = new ArrayList<>();
			for (Root r : roots)
				if (r.getName() != null)
					found.add(r.getName() + " (" + r.getProfile().getName() + ")");
			return String.join(", ", found);
		}
	}

	/** A diagram root found in the files. */
	public static final class Root {
		private final SysmlProfile profile;
		private final SysmlModel model;
		private final SysmlNode node;
		private final String id;

		private Root(SysmlProfile profile, SysmlModel model, SysmlNode node, String id) {
			this.profile = profile;
			this.model = model;
			this.node = node;
			this.id = id;
		}

		/**
		 * The ID of the root: its short name or, in the tracker layout, its
		 * item ID. <code>null</code> without either.
		 */
		public String getId() {
			return id;
		}

		public SysmlProfile getProfile() {
			return profile;
		}

		public String getName() {
			return node.getName();
		}

		public String getQualifiedName() {
			return node.getQualifiedName();
		}

		/** The name of the file the root is declared in. */
		public String getSource() {
			return node.getSource();
		}
	}

	/**
	 * The view named by <code>view=</code>, or <code>null</code>: another value
	 * is an option of the profile (InterconnectProfile's
	 * <code>view=physical</code>).
	 */
	private static SysmlProfile findView(String name) {
		if (name != null)
			for (SysmlProfile candidate : VIEWS)
				if (candidate.getName().equals(name))
					return candidate;
		return null;
	}

	private static List<String> viewNames() {
		final List<String> names = new ArrayList<>();
		for (SysmlProfile candidate : VIEWS)
			names.add(candidate.getName());
		return names;
	}

	private static List<SysmlProfile> selectProfiles(SysmlOptions options) throws SysmlException {
		final SysmlProfile view = findView(options.getView());
		if (view != null) {
			if (options.getProfile() != null)
				throw new SysmlException("options profile= and view=" + view.getName() + " cannot be used together");
			checkAllowed(options, "view=" + view.getName(), view);
			return Collections.singletonList(view);
		}
		final String name = options.getProfile();
		if (name == null) {
			if (options.getGenerators() == null)
				return PROFILES;
			final List<SysmlProfile> result = new ArrayList<>();
			for (String generator : options.getGenerators())
				result.add(findGenerator(generator));
			return result;
		}
		final List<String> names = new ArrayList<>();
		for (SysmlProfile profile : PROFILES) {
			if (profile.getName().equals(name)) {
				checkAllowed(options, "profile=" + name, profile);
				return Collections.singletonList(profile);
			}
			names.add(profile.getName());
		}
		throw new SysmlException("unknown profile '" + name + "' (expected one of " + names + ")");
	}

	/** Refuses a profile or view that does not draw the standard view of a typed view. */
	private static void checkAllowed(SysmlOptions options, String option, SysmlProfile generator)
			throws SysmlException {
		final List<String> allowed = options.getGenerators();
		if (allowed != null && allowed.contains(generator.getName()) == false)
			throw new SysmlException(option + " does not draw a " + options.getStandardView().getName()
					+ " (expected " + String.join(", ", allowed) + ")");
	}

	/** The profile or view of this name. */
	private static SysmlProfile findGenerator(String name) {
		final SysmlProfile view = findView(name);
		if (view != null)
			return view;
		for (SysmlProfile profile : PROFILES)
			if (profile.getName().equals(name))
				return profile;
		throw new IllegalStateException("no generator named " + name);
	}

}

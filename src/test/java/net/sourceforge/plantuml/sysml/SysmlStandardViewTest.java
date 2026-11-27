package net.sourceforge.plantuml.sysml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Saved views typed by the standard view definitions of SysML v2
 * (<code>view ... : StateTransitionView</code>): see {@link SysmlStandardView}.
 */
class SysmlStandardViewTest {

	private static final Path WORKSPACE = Paths.get("src", "test", "resources", "vega", "sysml", "workspace");

	/** The files of the kettle workspace, without its views. */
	private static final List<String> KETTLE = Arrays.asList("MODEL", "StrictDocWorkspace", "TRK-STK", "STK-001",
			"TRK-SYS", "SYS-F-HEATING", "SYS-001", "SYS-002", "TRK-BEH", "BEH-001");

	/** The files of the hardware design tracker. */
	private static final List<String> HARDWARE = Arrays.asList("StrictDocWorkspace", "TRK-HW", "HW-F-POWER", "HW-001",
			"HW-002");

	private static final class SysmlFiles {
		private final List<String> names = new ArrayList<>();
		private final List<String> texts = new ArrayList<>();

		private SysmlFiles add(String name, String text) {
			names.add(name);
			texts.add(text);
			return this;
		}
	}

	private static String read(String id) throws IOException {
		return new String(Files.readAllBytes(WORKSPACE.resolve(id + ".sysml")), StandardCharsets.UTF_8);
	}

	private static SysmlFiles files(List<String> ids) throws IOException {
		final SysmlFiles result = new SysmlFiles();
		for (String id : ids)
			result.add(id + ".sysml", read(id));
		return result;
	}

	/** The kettle workspace with these three views. */
	private static SysmlFiles kettle(String view1, String view2, String view3) throws IOException {
		return files(KETTLE).add("VIEW-001.sysml", view1).add("VIEW-002.sysml", view2).add("VIEW-003.sysml", view3);
	}

	private static List<String> draw(SysmlFiles files, String... options) throws SysmlException {
		final Map<String, String> map = new LinkedHashMap<>();
		for (String option : options) {
			final int eq = option.indexOf('=');
			map.put(option.substring(0, eq), option.substring(eq + 1));
		}
		return SysmlImport.importSysml(files.names, files.texts, map, name -> false);
	}

	private static String typed(String text, String title, String type) {
		final String typedText = text.replace(title + " {", title + " : " + type + " {");
		assertNotEquals(text, typedText, "the fixture has no view titled " + title);
		return typedText;
	}

	@Test
	void typing_the_saved_views_draws_them_as_before() throws Exception {
		final SysmlFiles untyped = kettle(read("VIEW-001"), read("VIEW-002"), read("VIEW-003"));
		final SysmlFiles typed = kettle(typed(read("VIEW-001"), "'Heating only'", "StateTransitionView"),
				typed(read("VIEW-002"), "'Needs and requirements'", "StandardViewDefinitions::GeneralView"),
				typed(read("VIEW-003"), "'Traces of the boil time'", "gv"));
		for (String id : Arrays.asList("VIEW-001", "VIEW-002", "VIEW-003"))
			assertEquals(draw(untyped, "diagram=" + id), draw(typed, "diagram=" + id), id);
	}

	@Test
	void a_view_definition_passes_its_type_on() throws Exception {
		final String view = "package 'VIEW-001' {\n" //
				+ "    view def Behaviour :> StateTransitionView;\n" //
				+ "    view <'VIEW-001'> 'Heating only' : Behaviour {\n" //
				+ "        @StrictDocWorkspace::DiagramView { options = \"transitions=primary\";"
				+ " plantuml = \"note right of ramp : reviewed\\nnote right of hold : ok\"; }\n" //
				+ "        expose 'BEH-001'::top::heating::**;\n" //
				+ "    }\n" //
				+ "}\n";
		final SysmlFiles original = kettle(read("VIEW-001"), read("VIEW-002"), read("VIEW-003"));
		final SysmlFiles viaDefinition = kettle(view, read("VIEW-002"), read("VIEW-003"));
		assertEquals(draw(original, "diagram=VIEW-001"), draw(viaDefinition, "diagram=VIEW-001"));
	}

	@Test
	void a_filter_of_a_general_view_chooses_the_definitions_view() throws Exception {
		final String view = "package 'VIEW-HW' {\n" //
				+ "    view <'VIEW-HW'> 'Hardware types' : GeneralView {\n" //
				+ "        expose 'TRK-HW'::**;\n" //
				+ "        filter @SysML::PartDefinition;\n" //
				+ "    }\n" //
				+ "}\n";
		final List<String> saved = draw(files(HARDWARE).add("VIEW-HW.sysml", view), "diagram=VIEW-HW");
		final List<String> direct = draw(files(HARDWARE).add("VIEW-HW.sysml", view), "view=definitions",
				"root=TRK-HW");
		// the saved view only adds the view variables
		assertEquals(direct, saved.subList(2, saved.size()));
		assertTrue(saved.get(0).startsWith("!$sysml_view = "));
	}

	@Test
	void a_package_tells_a_state_transition_view_nothing() throws Exception {
		final String view = "package 'VIEW-001' {\n" //
				+ "    view <'VIEW-001'> 'Behaviour' : StateTransitionView { expose 'TRK-BEH'::**; }\n" //
				+ "}\n";
		final List<String> saved = draw(kettle(view, read("VIEW-002"), read("VIEW-003")), "diagram=VIEW-001");
		final List<String> direct = draw(kettle(view, read("VIEW-002"), read("VIEW-003")), "profile=statemachine");
		assertEquals(direct, saved.subList(2, saved.size()));
	}

	@Test
	void options_that_contradict_the_type_are_refused() throws Exception {
		final String view = "package 'VIEW-001' {\n" //
				+ "    view <'VIEW-001'> 'Heating only' : StateTransitionView {\n" //
				+ "        @StrictDocWorkspace::DiagramView { options = \"profile=interconnect\"; plantuml = \"\"; }\n" //
				+ "        expose 'BEH-001'::top::heating::**;\n" //
				+ "    }\n" //
				+ "}\n";
		final SysmlException e = assertThrows(SysmlException.class,
				() -> draw(kettle(view, read("VIEW-002"), read("VIEW-003")), "diagram=VIEW-001"));
		assertEquals("profile=interconnect does not draw a StateTransitionView (expected statemachine)",
				e.getMessage());
	}

	@Test
	void a_state_transition_view_of_requirements_finds_no_root() throws Exception {
		final String view = "package 'VIEW-003' {\n" //
				+ "    view <'VIEW-003'> 'Boil time' : stv { expose 'SYS-001'; }\n" //
				+ "}\n";
		final SysmlFiles files = files(Arrays.asList("MODEL", "StrictDocWorkspace", "TRK-SYS", "SYS-F-HEATING",
				"SYS-001", "SYS-002")).add("VIEW-003.sysml", view);
		final SysmlException e = assertThrows(SysmlException.class, () -> draw(files, "diagram=VIEW-003"));
		assertTrue(e.getMessage().contains("for a StateTransitionView"), e.getMessage());
	}

	@Test
	void views_that_are_not_diagrams_are_refused() throws Exception {
		final String grid = "package 'VIEW-001' { view <'VIEW-001'> 'Matrix' : GridView { expose 'TRK-SYS'::**; } }";
		final SysmlException e1 = assertThrows(SysmlException.class,
				() -> draw(kettle(grid, read("VIEW-002"), read("VIEW-003")), "diagram=VIEW-001"));
		assertTrue(e1.getMessage().contains("is a GridView, which is not drawn as a diagram"), e1.getMessage());

		final String table = "package 'VIEW-001' { view <'VIEW-001'> 'Table' : GeneralView {"
				+ " expose 'TRK-SYS'::**; render Views::asElementTable; } }";
		final SysmlException e2 = assertThrows(SysmlException.class,
				() -> draw(kettle(table, read("VIEW-002"), read("VIEW-003")), "diagram=VIEW-001"));
		assertTrue(e2.getMessage().contains("renders asElementTable, which is not a diagram"), e2.getMessage());
	}

	@Test
	void a_definitions_view_draws_one_package() throws Exception {
		final String view = "package 'VIEW-002' { view <'VIEW-002'> 'Types' : GeneralView {"
				+ " expose 'TRK-STK'::**; expose 'TRK-SYS'::**; filter @SysML::PartDefinition; } }";
		final SysmlException e = assertThrows(SysmlException.class,
				() -> draw(kettle(read("VIEW-001"), view, read("VIEW-003")), "diagram=VIEW-002"));
		assertTrue(e.getMessage().contains("the definitions view draws one package: expose one package, not 2"),
				e.getMessage());
	}

	@Test
	void filters_name_the_general_views_in_order() throws Exception {
		assertEquals(Arrays.asList("requirements", "usecases", "definitions"),
				SysmlStandardView.generalGenerators(Collections.<String>emptyList()));
		assertEquals(Arrays.asList("usecases", "requirements"), SysmlStandardView
				.generalGenerators(Collections.singletonList("@SysML::UseCaseUsage or@SysML::RequirementDefinition")));
		assertEquals(Collections.singletonList("definitions"), SysmlStandardView
				.generalGenerators(Arrays.asList("@ SysML::PartDefinition", "@SysML::PortDefinition")));
		// a filter that names no metaclass the views know leaves them all
		assertEquals(Arrays.asList("requirements", "usecases", "definitions"),
				SysmlStandardView.generalGenerators(Collections.singletonList("@Safety and Safety::isMandatory")));

		// the parser keeps the whole condition of a filter
		final SysmlNode root = SysmlParser.parse("f.sysml",
				"view v : GeneralView { filter @SysML::UseCaseUsage or @SysML::RequirementUsage; }");
		final SysmlNode filter = root.getChildren().get(0).getChildren().get(0);
		assertTrue(filter.isKeyword("filter"));
		assertEquals(Arrays.asList("usecases", "requirements"),
				SysmlStandardView.generalGenerators(Collections.singletonList(filter.getValue().getRaw())));
	}

	@Test
	void standard_views_by_name_short_name_or_qualified_name() {
		assertEquals(SysmlStandardView.INTERCONNECTION, SysmlStandardView.byName("InterconnectionView"));
		assertEquals(SysmlStandardView.INTERCONNECTION, SysmlStandardView.byName("iv"));
		assertEquals(SysmlStandardView.SEQUENCE,
				SysmlStandardView.byName("StandardViewDefinitions::'SequenceView'"));
		assertNull(SysmlStandardView.byName("MyView"));
	}

}

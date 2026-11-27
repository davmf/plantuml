package net.sourceforge.plantuml.sysml;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.List;

import org.junit.jupiter.api.Test;

import net.sourceforge.plantuml.BlockUml;
import net.sourceforge.plantuml.SourceStringReader;
import net.sourceforge.plantuml.TitledDiagram;

/**
 * The layout of a saved view (<code>DiagramView.layout</code>): see
 * {@link SysmlLayout}.
 */
class SysmlLayoutTest {

	private static final Path WORKSPACE = Paths.get("src", "test", "resources", "vega", "sysml", "workspace");

	private static final List<String> KETTLE = Arrays.asList("MODEL", "StrictDocWorkspace", "TRK-STK", "STK-001",
			"TRK-SYS", "SYS-F-HEATING", "SYS-001", "SYS-002", "TRK-BEH", "BEH-001", "VIEW-001", "VIEW-002");

	private static List<String> hints(String text) throws SysmlException {
		final List<String> result = new ArrayList<>();
		for (SysmlLayout.Hint hint : SysmlLayout.parse(text, "V.sysml:3").getHints())
			result.add(hint.toString());
		return result;
	}

	/** VIEW-003 of the kettle (it exposes SYS-001) with this layout attribute, as SysML writes it. */
	private static List<String> drawWithLayout(String layout) throws IOException, SysmlException {
		final List<String> names = new ArrayList<>();
		final List<String> texts = new ArrayList<>();
		for (String id : KETTLE) {
			names.add(id + ".sysml");
			texts.add(new String(Files.readAllBytes(WORKSPACE.resolve(id + ".sysml")), StandardCharsets.UTF_8));
		}
		names.add("VIEW-003.sysml");
		texts.add("package 'VIEW-003' {\n" //
				+ "    view <'VIEW-003'> 'Traces of the boil time' {\n" //
				+ "        @StrictDocWorkspace::DiagramView { options = \"depth=2\"; plantuml = \"\"; layout = \"" + layout
				+ "\"; }\n" //
				+ "        expose 'SYS-001';\n" //
				+ "    }\n" //
				+ "}\n");
		return SysmlImport.importSysml(names, texts, Collections.singletonMap("diagram", "VIEW-003"), name -> false);
	}

	@Test
	void every_kind_of_hint_is_read_and_written_in_the_form_of_references() throws Exception {
		assertEquals(Arrays.asList( //
				"'SYS-001' left of 'SYS-002'", //
				"'SYS-001' right of 'STK-001'", //
				"'BEH-001'::top::idle above 'BEH-001'::top::heating", //
				"'BEH-001'::top::idle below 'BEH-001'::top::init", //
				"'BEH-001'::top::init first", //
				"'BEH-001'::top::heating last", //
				"IC::pumpSystem::A1::J1 on right", //
				"'PA-050' at (980, 260.5)", //
				"order 'SQ-1'::user, 'SQ-1'::system, 'SQ-1'::audit"), //
				hints("SYS-001 left of 'SYS-002'\n" //
						+ "  'SYS-001'   RIGHT OF STK-001  \n" //
						+ "\n" //
						+ "'BEH-001'::'top'::idle above 'BEH-001' :: top :: heating\n" //
						+ "'BEH-001'::top::idle below 'BEH-001'::top::init\n" //
						+ "'BEH-001'::top::init first\n" //
						+ "'BEH-001'::top::heating last\n" //
						+ "IC::pumpSystem::A1::J1 on Right\n" //
						+ "'PA-050' at ( 980 , 260.5 )\n" //
						+ "order 'SQ-1'::user, 'SQ-1'::system,'SQ-1'::audit\n"));
		// a written hint reads back the same
		final SysmlLayout.Hint hint = SysmlLayout.parseHint("'Boil time'::'it\\'s' at (-3, 4)");
		assertEquals("'Boil time'::'it\\'s' at (-3, 4)", hint.toString());
		assertEquals(Arrays.asList("'Boil time'::'it\\'s'"), hint.getKeys());
		assertEquals(-3, hint.getX());
	}

	@Test
	void a_malformed_line_names_its_line_and_why() {
		final String[][] cases = { //
				{ "A left B", "line 1 'A left B': expected 'of'" }, //
				{ "\nA above", "line 2 'A above': expected an element" }, //
				{ "A on middle", "expected left, right, top or bottom after 'on'" }, //
				{ "A at (1 2)", "expected ','" }, //
				{ "A at (x, 2)", "expected a number" }, //
				{ "A beside B", "expected left of, right of, above, below, first, last, on <side> or at (x, y) after A" }, //
				{ "A first B", "unexpected 'B'" }, //
				{ "'A left of B", "a quote is not closed" }, //
				{ "A left of A", "an element cannot be placed against itself" }, //
				{ "order A", "order needs two elements or more" }, //
				{ "A::** first", "unexpected '*'" }, //
		};
		for (String[] c : cases) {
			final SysmlException e = assertThrows(SysmlException.class, () -> SysmlLayout.parse(c[0], "V.sysml:3"),
					c[0]);
			assertTrue(e.getMessage().startsWith("V.sysml:3: layout line "), e.getMessage());
			assertTrue(e.getMessage().contains(c[1]), e.getMessage());
		}
	}

	@Test
	void a_saved_view_passes_its_layout_to_the_diagram() throws Exception {
		final List<String> lines = drawWithLayout("SYS-001 left of SYS-002\\n'STK-001' first");
		final int names = lines.indexOf("!pragma sysml_name SYS_001 'SYS-001'");
		final int first = lines.indexOf("!pragma sysml_layout 'SYS-001' left of 'SYS-002'");
		assertTrue(names >= 0 && first > names, lines.toString());
		assertEquals(first + 1, lines.indexOf("!pragma sysml_layout 'STK-001' first"));
		for (String line : lines)
			assertTrue(line.contains("the layout names") == false, line);

		// the diagram keeps the hints, in order
		final StringBuilder sb = new StringBuilder("@startuml\n");
		for (String line : lines)
			sb.append(line).append('\n');
		sb.append("@enduml\n");
		final BlockUml block = new SourceStringReader(sb.toString()).getBlocks().get(0);
		assertEquals(Arrays.asList("'SYS-001' left of 'SYS-002'", "'STK-001' first"),
				((TitledDiagram) block.getDiagram()).getPragma().getSysmlLayout());
	}

	@Test
	void an_element_the_diagram_does_not_draw_is_a_warning() throws Exception {
		final List<String> lines = drawWithLayout("'SYS-999' left of SYS-001\\n'BEH-001'::top::idle first");
		assertTrue(lines.contains("' sysml warning: view VIEW-003: the layout names 'SYS-999', which the diagram does not draw"),
				lines.toString());
		assertTrue(lines.contains(
				"' sysml warning: view VIEW-003: the layout names 'BEH-001'::top::idle, which the diagram does not draw"),
				lines.toString());
		// the hints are kept: the element may come back
		assertTrue(lines.contains("!pragma sysml_layout 'SYS-999' left of 'SYS-001'"));
	}

	@Test
	void a_hint_the_view_cannot_follow_refuses_the_view() {
		final SysmlException e = assertThrows(SysmlException.class, () -> drawWithLayout("order SYS-001, SYS-002"));
		assertEquals("view VIEW-003: layout 'order 'SYS-001', 'SYS-002'': order is for the lifelines of a sequence view",
				e.getMessage());
	}

	@Test
	void a_malformed_layout_refuses_the_view() {
		final SysmlException e = assertThrows(SysmlException.class, () -> drawWithLayout("SYS-001 near SYS-002"));
		assertTrue(e.getMessage().startsWith("VIEW-003.sysml:2: layout line 1 'SYS-001 near SYS-002'"),
				e.getMessage());
	}

}

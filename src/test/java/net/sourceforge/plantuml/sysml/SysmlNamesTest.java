package net.sourceforge.plantuml.sysml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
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
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import net.sourceforge.plantuml.FileFormat;
import net.sourceforge.plantuml.FileFormatOption;
import net.sourceforge.plantuml.SourceStringReader;

/**
 * The SysML names of the drawn elements, from the generators to the SVG
 * (<code>data-sysml-name</code>): see {@link SysmlNames}.
 */
class SysmlNamesTest {

	private static final Path WORKSPACE = Paths.get("src", "test", "resources", "vega", "sysml", "workspace");

	private static final List<String> KETTLE = Arrays.asList("MODEL", "StrictDocWorkspace", "TRK-STK", "STK-001",
			"TRK-SYS", "SYS-F-HEATING", "SYS-001", "SYS-002", "TRK-BEH", "BEH-001", "VIEW-001", "VIEW-002",
			"VIEW-003");

	private static final Pattern SYSML_NAME = Pattern.compile("data-sysml-name=\"([^\"]*)\"");

	private static List<String> names() {
		final List<String> result = new ArrayList<>();
		for (String id : KETTLE)
			result.add(id + ".sysml");
		return result;
	}

	private static List<String> texts() throws IOException {
		final List<String> result = new ArrayList<>();
		for (String id : KETTLE)
			result.add(new String(Files.readAllBytes(WORKSPACE.resolve(id + ".sysml")), StandardCharsets.UTF_8));
		return result;
	}

	private static List<String> draw(String... options) throws Exception {
		final Map<String, String> map = new LinkedHashMap<>();
		for (String option : options) {
			final int eq = option.indexOf('=');
			map.put(option.substring(0, eq), option.substring(eq + 1));
		}
		return SysmlImport.importSysml(names(), texts(), map, name -> false);
	}

	private static List<String> pragmas(List<String> lines) {
		final List<String> result = new ArrayList<>();
		for (String line : lines)
			if (line.startsWith("!pragma sysml_name "))
				result.add(line.substring("!pragma sysml_name ".length()));
		return result;
	}

	/** The SVG of the lines, laid out by Smetana so that the test needs no Graphviz. */
	private static String svg(List<String> lines) throws IOException {
		final StringBuilder sb = new StringBuilder("@startuml\n!pragma layout smetana\n");
		for (String line : lines)
			sb.append(line).append('\n');
		sb.append("@enduml\n");
		final ByteArrayOutputStream baos = new ByteArrayOutputStream();
		new SourceStringReader(sb.toString()).outputImage(baos, 0, new FileFormatOption(FileFormat.SVG));
		return new String(baos.toByteArray(), StandardCharsets.UTF_8);
	}

	private static TreeSet<String> sysmlNames(String svg) {
		final TreeSet<String> result = new TreeSet<>();
		final Matcher m = SYSML_NAME.matcher(svg);
		while (m.find())
			result.add(m.group(1).replace("&apos;", "'"));
		return result;
	}

	@Test
	void references_have_the_form_of_an_expose() throws Exception {
		final List<SysmlNode> parsed = new ArrayList<>();
		final List<String> names = names();
		final List<String> texts = texts();
		for (int i = 0; i < names.size(); i++)
			parsed.add(SysmlParser.parse(names.get(i), texts.get(i)));
		final SysmlWorkspace workspace = new SysmlWorkspace(parsed);

		// an item, by its ID
		final SysmlNode requirement = workspace.getTopLevel("SYS-001").getChildren().get(1);
		assertEquals("'SYS-001'", SysmlNames.reference(workspace, requirement));
		// a tracker, by its name
		assertEquals("'TRK-SYS'", SysmlNames.reference(workspace, workspace.getTopLevel("TRK-SYS")));
		// a state, by the ID of its item and its path
		final List<String> states = pragmas(draw("profile=statemachine", "layout=default"));
		assertTrue(states.contains("heating 'BEH-001'::top::heating"), states.toString());
		assertTrue(states.contains("ramp 'BEH-001'::top::heating::regions::ramp"), states.toString());
	}

	@Test
	void names_are_quoted_as_sysml_quotes_them() {
		assertEquals("top", SysmlNames.quote("top"));
		assertEquals("'SYS-001'", SysmlNames.quote("SYS-001"));
		assertEquals("'Boil time'", SysmlNames.quote("Boil time"));
		assertEquals("'it\\'s'", SysmlNames.quote("it's"));
	}

	@Test
	void an_element_without_a_name_has_no_reference() throws Exception {
		final SysmlNode root = SysmlParser.parse("f.sysml", "package P { part { part a; } }");
		final SysmlNode a = root.getChildren().get(0).getChildren().get(0).getChildren().get(0);
		assertEquals("a", a.getName());
		assertNull(SysmlNames.reference(new SysmlWorkspace(Collections.singletonList(root)), a));
	}

	@Test
	void the_svg_of_a_requirements_view_names_its_boxes() throws Exception {
		final String svg = svg(draw("diagram=VIEW-003", "layout=default"));
		assertEquals(new TreeSet<>(Arrays.asList("'STK-001'", "'SYS-001'", "'SYS-002'")), sysmlNames(svg));
	}

	@Test
	void the_svg_of_a_state_view_names_its_states_and_composite_states() throws Exception {
		final String svg = svg(draw("diagram=VIEW-001", "layout=default"));
		assertEquals(new TreeSet<>(Arrays.asList("'BEH-001'::top::heating", "'BEH-001'::top::heating::regions::start",
				"'BEH-001'::top::heating::regions::ramp", "'BEH-001'::top::heating::regions::hold")),
				sysmlNames(svg));
	}

	@Test
	void the_pragma_names_any_entity() throws Exception {
		final String svg = svg(Arrays.asList("class A", "class B", "A --> B", "!pragma sysml_name A 'PA-030'::power"));
		assertEquals(Collections.singleton("'PA-030'::power"), sysmlNames(svg));
		// without the pragma, the SVG is as before
		assertTrue(svg(Arrays.asList("class A", "class B", "A --> B")).contains("data-sysml-name") == false);
	}

}

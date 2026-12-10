package net.sourceforge.plantuml.sysml.requirements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import net.sourceforge.plantuml.sysml.SysmlException;
import net.sourceforge.plantuml.sysml.SysmlImport;

/** The kinds of trace and of item the requirements view names. */
class ReqViewTest {

	private static final String RISKS = "package Risks {\n" //
			+ "    requirement <'US-1'> 'Clean the device' { }\n" //
			+ "    requirement <'SYS-1'> 'User manual' { }\n" //
			+ "    requirement <'SYS-2'> 'Derived' { }\n" //
			+ "    requirement <'SYS-3'> 'Plain' { }\n" //
			+ "    #risk requirement <'RISK-1'> 'Leakage current' { doc /* Electric shock */ }\n" //
			+ "    #riskControl dependency from 'SYS-1' to 'RISK-1';\n" //
			+ "    #cause dependency from 'RISK-1' to 'US-1';\n" //
			+ "    #derivation dependency from 'SYS-2' to 'SYS-1';\n" //
			+ "    dependency from 'SYS-3' to 'SYS-1';\n" //
			+ "}\n";

	private static List<String> draw(String name, String text) throws SysmlException {
		final Map<String, String> options = Collections.singletonMap("view", "requirements");
		return SysmlImport.importSysml(Collections.singletonList(name), Collections.singletonList(text), options,
				n -> false);
	}

	private static String relation(List<String> lines, String from, String to) {
		String result = null;
		for (String line : lines)
			if (line.contains(" <.. ") && line.startsWith(alias(lines, to) + " ")
					&& line.contains(" <.. " + alias(lines, from) + " ")) {
				assertEquals(null, result, "one relation from " + from + " to " + to);
				result = line;
			}
		assertTrue(result != null, "a relation from " + from + " to " + to + " in " + lines);
		return result;
	}

	/** The alias of the class whose label holds the short id. */
	private static String alias(List<String> lines, String id) {
		for (String line : lines) {
			final String t = line.trim();
			if (t.startsWith("class \"") && t.contains("\"" + id + "\"")) {
				final int as = t.indexOf("\" as ");
				return t.substring(as + 5).split("[ {<]")[0];
			}
		}
		throw new AssertionError("no class " + id + " in " + lines);
	}

	private static String declaration(List<String> lines, String id) {
		for (String line : lines)
			if (line.trim().startsWith("class \"") && line.contains("\"" + id + "\""))
				return line;
		throw new AssertionError("no class " + id + " in " + lines);
	}

	@Test
	void a_risk_control_is_labelled_control() throws SysmlException {
		final String line = relation(draw("risks1.sysml", RISKS), "SYS-1", "RISK-1");
		assertTrue(line.contains("<<control>>"), line);
		assertTrue(line.contains("$sysml_relation_label(\"controls_for\")"), line);
	}

	@Test
	void a_cause_is_labelled_cause() throws SysmlException {
		final String line = relation(draw("risks2.sysml", RISKS), "RISK-1", "US-1");
		assertTrue(line.contains("<<cause>>"), line);
		assertTrue(line.contains("$sysml_relation_label(\"caused_by\")"), line);
	}

	@Test
	void derivations_and_plain_dependencies_keep_their_labels() throws SysmlException {
		final List<String> lines = draw("risks3.sysml", RISKS);
		assertTrue(relation(lines, "SYS-2", "SYS-1").contains("$sysml_relation_label(\"derives_from\")"));
		assertTrue(relation(lines, "SYS-3", "SYS-1").contains("$sysml_relation_label(\"depends_on\")"));
	}

	private static final String USE_CASES = "package UseCases {\n" //
			+ "    requirement <'SBOM-1'> 'SBOM format' { }\n" //
			+ "    #useCase requirement <'UC-1'> 'Generate the SBOM' { doc /* Goal */ }\n" //
			+ "    #refine dependency from 'UC-1' to 'SBOM-1';\n" //
			+ "}\n";

	@Test
	void a_use_case_refines_a_requirement() throws SysmlException {
		final String line = relation(draw("usecases1.sysml", USE_CASES), "UC-1", "SBOM-1");
		assertTrue(line.contains("<<refine>>"), line);
		assertTrue(line.contains("$sysml_relation_label(\"refines\")"), line);
	}

	@Test
	void a_use_case_is_headed_use_case() throws SysmlException {
		final List<String> lines = draw("usecases2.sysml", USE_CASES);
		final String useCase = declaration(lines, "UC-1");
		assertTrue(useCase.contains("\"use case\")"), useCase);
		assertTrue(useCase.contains("<<useCase>>"), useCase);
		final String requirement = declaration(lines, "SBOM-1");
		assertTrue(requirement.contains("\"requirement\")"), requirement);
		assertFalse(requirement.contains("<<useCase>>"), requirement);
	}

	@Test
	void a_risk_is_headed_risk() throws SysmlException {
		final List<String> lines = draw("risks4.sysml", RISKS);
		final String risk = declaration(lines, "RISK-1");
		assertTrue(risk.contains("\"risk\")"), risk);
		assertTrue(risk.contains("<<risk>>"), risk);
		final String requirement = declaration(lines, "SYS-1");
		assertTrue(requirement.contains("\"requirement\")"), requirement);
		assertFalse(requirement.contains("<<risk>>"), requirement);
	}
}

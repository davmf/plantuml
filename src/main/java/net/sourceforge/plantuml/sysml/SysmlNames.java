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
import java.util.List;
import java.util.Map;

/**
 * The SysML names of the elements a generator draws, carried to the diagram.
 * <p>
 * A generator names each PlantUML element after its model element
 * (<code>SysmlText.unique(SysmlText.sanitize(name))</code>), so the alias says
 * little about the element. For each element it draws, it also writes
 * <code>!pragma sysml_name &lt;alias&gt; &lt;reference&gt;</code>; the diagram
 * keeps the references (<code>Pragma.getSysmlName</code>) and the SVG has them
 * as <code>data-sysml-name</code> on the element's group. A host can then find
 * a drawn element by its SysML name, and the layout of a view can name
 * elements the way its exposes do.
 * <p>
 * A reference has the form of an <code>expose</code> of a saved view: the ID of
 * the nearest element that has one (its short name, else the name of its item
 * package), then the path to the element (<code>'BEH-001'::top::heating</code>
 * for the state <code>heating</code> in the state machine of
 * <code>BEH-001</code>). An element with no ID above it has its qualified name
 * (<code>'TRK-SYS'</code> for a tracker package).
 */
public final class SysmlNames {

	/** The name of the pragma. */
	public static final String PRAGMA = "sysml_name";

	private SysmlNames() {
	}

	/**
	 * The reference of an element, or <code>null</code> when the element or an
	 * element on the path to it has no name.
	 */
	public static String reference(SysmlWorkspace workspace, SysmlNode node) {
		final List<String> path = new ArrayList<>();
		for (SysmlNode n = node; n != null && n.getParent() != null; n = n.getParent()) {
			if (n.getShortName() != null) {
				path.add(0, quote(n.getShortName()));
				return String.join("::", path);
			}
			final SysmlNode pkg = workspace.getItemPackage(n);
			if (pkg != null) {
				path.add(0, quote(pkg.getName()));
				return String.join("::", path);
			}
			if (n.getName() == null)
				return null;
			path.add(0, quote(n.getName()));
		}
		return path.isEmpty() ? null : String.join("::", path);
	}

	/**
	 * A name as SysML writes it: as it is when it is a basic name,
	 * <code>'between quotes'</code> otherwise.
	 */
	public static String quote(String name) {
		if (name.matches("[A-Za-z_][A-Za-z0-9_]*"))
			return name;
		return "'" + name.replace("\\", "\\\\").replace("'", "\\'") + "'";
	}

	/**
	 * The pragma lines of the elements drawn, one per alias that has a
	 * reference.
	 */
	public static List<String> pragmas(SysmlWorkspace workspace, Map<String, SysmlNode> named) {
		final List<String> result = new ArrayList<>();
		for (Map.Entry<String, SysmlNode> ent : named.entrySet()) {
			final String reference = reference(workspace, ent.getValue());
			if (reference != null)
				result.add("!pragma " + PRAGMA + " " + ent.getKey() + " "
						+ reference.replace("\r", "").replace("\n", " "));
		}
		return result;
	}

}

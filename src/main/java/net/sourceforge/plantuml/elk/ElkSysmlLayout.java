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
package net.sourceforge.plantuml.elk;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sourceforge.plantuml.abel.Entity;
import net.sourceforge.plantuml.elk.proxy.core.options.CoreOptions;
import net.sourceforge.plantuml.elk.proxy.core.options.PortSide;
import net.sourceforge.plantuml.elk.proxy.graph.ElkNode;
import net.sourceforge.plantuml.elk.proxy.graph.ElkPort;
import net.sourceforge.plantuml.elk.proxy.graph.util.ElkGraphUtil;
import net.sourceforge.plantuml.elk.proxy.layered.options.LayerConstraint;
import net.sourceforge.plantuml.elk.proxy.layered.options.LayeredOptions;
import net.sourceforge.plantuml.elk.proxy.layered.options.NodePlacementStrategy;
import net.sourceforge.plantuml.elk.proxy.layered.options.OrderingStrategy;
import net.sourceforge.plantuml.skin.Pragma;
import net.sourceforge.plantuml.sysml.SysmlLayout;
import net.sourceforge.plantuml.sysml.SysmlLayout.Hint;
import net.sourceforge.plantuml.sysml.SysmlLayout.Kind;

/**
 * The layout hints of a saved SysML view (<code>!pragma sysml_layout</code>,
 * see {@link SysmlLayout}) applied to the ELK graph of a diagram. The elements
 * are found by their SysML names (<code>Entity.getSysmlName()</code>).
 * <ul>
 * <li>Along the flow of the layered layout (<code>above</code> and
 * <code>below</code> when the diagram goes down, <code>left of</code> and
 * <code>right of</code> when it goes right): an edge that is laid out but not
 * drawn, from the element that comes first to the other, puts the second in
 * a later layer; it keeps its direction where it makes a cycle with the
 * edges of the diagram (<code>priority.direction</code>).</li>
 * <li>Across the flow: the two elements are created in that order, and the
 * graph keeps the order of its nodes in each layer
 * (<code>considerModelOrder</code>, <code>forceNodeModelOrder</code>). This
 * orders elements that share a layer, at the top level of the diagram only:
 * the hierarchy is laid out as a whole (<code>INCLUDE_CHILDREN</code>), where
 * elkjs 0.12 keeps the order of the top level only and fails when a nested
 * graph asks for it, so the hints inside a package or a composite state are
 * left out. (A composite state laid out on its own, for its concurrent
 * regions, is a top level.)</li>
 * <li><code>first</code>, <code>last</code>: the first or last layer
 * (<code>layerConstraint</code>).</li>
 * <li><code>on &lt;side&gt;</code>: the side of a port.</li>
 * </ul>
 * The constraint options of ELK that look meant for this
 * (<code>layerChoiceConstraint</code>, <code>inLayerPredOf</code>...) have no
 * effect in elkjs 0.12, so they are not used. Hints whose elements are not
 * drawn are left out (the sysml warnings name them), and so are the hints
 * that are not for this kind of diagram (<code>order</code>) or not yet
 * applied (<code>at</code>).
 */
final class ElkSysmlLayout {

	/** An element to place before another. */
	private static final class Pair {
		private final String before;
		private final String after;

		private Pair(String before, String after) {
			this.before = before;
			this.after = after;
		}
	}

	private final List<Pair> along = new ArrayList<>();
	private final List<Pair> across = new ArrayList<>();
	private final Map<String, LayerConstraint> layers = new HashMap<>();
	private final Map<String, PortSide> sides = new HashMap<>();

	ElkSysmlLayout(Pragma pragma, boolean leftToRight) {
		for (String raw : pragma.getSysmlLayout()) {
			final Hint hint;
			try {
				hint = SysmlLayout.parseHint(raw);
			} catch (IllegalArgumentException e) {
				continue;
			}
			final List<String> keys = hint.getKeys();
			final Kind kind = hint.getKind();
			if (kind == Kind.LEFT_OF || kind == Kind.RIGHT_OF || kind == Kind.ABOVE || kind == Kind.BELOW) {
				final boolean first = kind == Kind.LEFT_OF || kind == Kind.ABOVE;
				final Pair pair = first ? new Pair(keys.get(0), keys.get(1)) : new Pair(keys.get(1), keys.get(0));
				final boolean horizontal = kind == Kind.LEFT_OF || kind == Kind.RIGHT_OF;
				(horizontal == leftToRight ? along : across).add(pair);
			} else if (kind == Kind.FIRST) {
				layers.put(keys.get(0), LayerConstraint.FIRST);
			} else if (kind == Kind.LAST) {
				layers.put(keys.get(0), LayerConstraint.LAST);
			} else if (kind == Kind.SIDE) {
				sides.put(keys.get(0), side(hint.getSide()));
			}
		}
	}

	private static PortSide side(String side) {
		if ("left".equals(side))
			return PortSide.WEST;
		if ("right".equals(side))
			return PortSide.EAST;
		if ("top".equals(side))
			return PortSide.NORTH;
		return PortSide.SOUTH;
	}

	boolean isEmpty() {
		return along.isEmpty() && across.isEmpty() && layers.isEmpty() && sides.isEmpty();
	}

	/**
	 * The top level of the diagram in the order to create it, its groups
	 * (clusters) first, then its leaves: an element placed before another
	 * across the flow comes before it. A group comes before a leaf anyway; a
	 * leaf cannot come before a group, and such a hint is left out.
	 *
	 * @return whether the order follows a hint, for the graph to keep it
	 */
	boolean order(List<Entity> groups, List<Entity> leaves) {
		boolean result = order(groups) | order(leaves);
		for (Pair pair : across)
			if (indexOf(groups, pair.before) != -1 && indexOf(leaves, pair.after) != -1)
				result = true;
		return result;
	}

	/** The siblings in the order to create them, each hint followed in turn. */
	private boolean order(List<Entity> siblings) {
		boolean result = false;
		// Each move puts an element right before another; a cycle of hints
		// would move forever, so the moves are bounded
		for (int round = 0; round <= across.size(); round++) {
			boolean moved = false;
			for (Pair pair : across) {
				final int before = indexOf(siblings, pair.before);
				final int after = indexOf(siblings, pair.after);
				if (before == -1 || after == -1)
					continue;
				result = true;
				if (before > after) {
					siblings.add(after, siblings.remove(before));
					moved = true;
				}
			}
			if (moved == false)
				break;
		}
		return result;
	}

	private static int indexOf(List<Entity> siblings, String sysmlName) {
		for (int i = 0; i < siblings.size(); i++)
			if (sysmlName.equals(siblings.get(i).getSysmlName()))
				return i;
		return -1;
	}

	/** A container whose nodes keep, in each layer, the order they were created in. */
	static void keepOrder(ElkNode container) {
		container.setProperty(LayeredOptions.CONSIDER_MODEL_ORDER_STRATEGY, OrderingStrategy.NODES_AND_EDGES);
		container.setProperty(LayeredOptions.CROSSING_MINIMIZATION_FORCE_NODE_MODEL_ORDER, Boolean.TRUE);
	}

	/**
	 * The hints along the flow, the layers and the sides of ports, once every
	 * node, cluster and port is in the graph.
	 */
	void apply(Map<Entity, ElkNode> nodes, Map<Entity, ElkNode> clusters, Map<Entity, ElkPort> ports) {
		final Map<String, ElkNode> byName = new HashMap<>();
		for (Map<Entity, ElkNode> map : Arrays.asList(clusters, nodes))
			for (Map.Entry<Entity, ElkNode> ent : map.entrySet())
				if (ent.getKey().getSysmlName() != null)
					byName.put(ent.getKey().getSysmlName(), ent.getValue());

		for (Pair pair : along) {
			final ElkNode before = byName.get(pair.before);
			final ElkNode after = byName.get(pair.after);
			if (before != null && after != null && before != after)
				// Laid out, not drawn: the drawing draws the edges of the links.
				// Where it makes a cycle with them, the hint wins.
				ElkGraphUtil.createSimpleEdge(before, after).setProperty(LayeredOptions.PRIORITY_DIRECTION,
						Integer.valueOf(10));
		}

		for (Map.Entry<String, LayerConstraint> ent : layers.entrySet()) {
			final ElkNode node = byName.get(ent.getKey());
			if (node == null)
				continue;
			node.setProperty(LayeredOptions.LAYERING_LAYER_CONSTRAINT, ent.getValue());
			// As for `together`: the default node placer fails on some
			// combinations of layer constraints
			if (node.getParent() != null)
				node.getParent().setProperty(LayeredOptions.NODE_PLACEMENT_STRATEGY,
						NodePlacementStrategy.LINEAR_SEGMENTS);
		}

		for (Map.Entry<Entity, ElkPort> ent : ports.entrySet()) {
			final String name = ent.getKey().getSysmlName();
			if (name != null && sides.containsKey(name))
				ent.getValue().setProperty(CoreOptions.PORT_SIDE, sides.get(name));
		}
	}

}

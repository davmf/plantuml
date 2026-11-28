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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.sourceforge.plantuml.abel.Entity;
import net.sourceforge.plantuml.abel.Link;
import net.sourceforge.plantuml.elk.proxy.core.options.CoreOptions;
import net.sourceforge.plantuml.elk.proxy.core.options.PortSide;
import net.sourceforge.plantuml.elk.proxy.graph.ElkBendPoint;
import net.sourceforge.plantuml.elk.proxy.graph.ElkEdge;
import net.sourceforge.plantuml.elk.proxy.graph.ElkEdgeSection;
import net.sourceforge.plantuml.elk.proxy.graph.ElkLabel;
import net.sourceforge.plantuml.elk.proxy.graph.ElkNode;
import net.sourceforge.plantuml.elk.proxy.graph.ElkPort;
import net.sourceforge.plantuml.elk.proxy.graph.util.ElkGraphUtil;
import net.sourceforge.plantuml.elk.proxy.layered.options.LayerConstraint;
import net.sourceforge.plantuml.elk.proxy.layered.options.LayeredOptions;
import net.sourceforge.plantuml.elk.proxy.layered.options.NodePlacementStrategy;
import net.sourceforge.plantuml.elk.proxy.layered.options.OrderingStrategy;
import net.sourceforge.plantuml.klimt.geom.XPoint2D;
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
 * <li><code>at (x, y)</code>: after the layout, the element is moved there
 * and the edges that join it to the rest are routed again (see
 * {@link #pin}).</li>
 * </ul>
 * The constraint options of ELK that look meant for this
 * (<code>layerChoiceConstraint</code>, <code>inLayerPredOf</code>...) have no
 * effect in elkjs 0.12, so they are not used. Hints whose elements are not
 * drawn are left out (the sysml warnings name them), and so are the hints
 * that are not for this kind of diagram (<code>order</code>).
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
	private final Map<String, double[]> pins = new LinkedHashMap<>();
	private final boolean leftToRight;

	ElkSysmlLayout(Pragma pragma, boolean leftToRight) {
		this.leftToRight = leftToRight;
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
			} else if (kind == Kind.AT) {
				pins.put(keys.get(0), new double[] { hint.getX(), hint.getY() });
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
		return along.isEmpty() && across.isEmpty() && layers.isEmpty() && sides.isEmpty() && pins.isEmpty();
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
		final Map<String, ElkNode> byName = byName(nodes, clusters);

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

	/** A node moved by a pin, by how much in the frame of its parent. */
	private static final class Moved {
		private final ElkNode node;
		private final double dx;
		private final double dy;

		private Moved(ElkNode node, double dx, double dy) {
			this.node = node;
			this.dx = dx;
			this.dy = dy;
		}
	}

	/** Room left around a pinned node in a cluster that grows to hold it. */
	private static final double MARGIN = 15;

	/**
	 * The pins (<code>at (x, y)</code>), once the graph is laid out: a pinned
	 * node is moved there, relative to the top left corner of its parent, and
	 * a cluster it no longer fits in grows. What a pinned node holds moves with
	 * it. The edges that join a moved node to the rest of the diagram are drawn
	 * again: from the end that did not move to the end that moved, along the
	 * flow, then across it, then along it again; their labels move with their
	 * ends. The other nodes stay where the layout put them.
	 */
	void pin(Map<Entity, ElkNode> nodes, Map<Entity, ElkNode> clusters, Map<Entity, ElkPort> ports,
			Map<Link, ElkEdge> edges) {
		if (pins.isEmpty())
			return;
		final Map<String, ElkNode> byName = byName(nodes, clusters);
		final List<Moved> moved = new ArrayList<>();
		for (Map.Entry<String, double[]> ent : pins.entrySet()) {
			final ElkNode node = byName.get(ent.getKey());
			if (node == null)
				continue;
			final double dx = ent.getValue()[0] - node.getX();
			final double dy = ent.getValue()[1] - node.getY();
			if (Math.abs(dx) < 0.01 && Math.abs(dy) < 0.01)
				continue;
			node.setLocation(ent.getValue()[0], ent.getValue()[1]);
			grow(node);
			moved.add(new Moved(node, dx, dy));
		}
		if (moved.isEmpty())
			return;

		for (Map.Entry<Link, ElkEdge> ent : edges.entrySet()) {
			final ElkNode source = owner(ent.getKey().getEntity1(), nodes, clusters, ports);
			final ElkNode target = owner(ent.getKey().getEntity2(), nodes, clusters, ports);
			final ElkEdge edge = ent.getValue();
			final ElkNode container = edge.getContainingNode();
			double sx = 0, sy = 0, tx = 0, ty = 0;
			for (Moved m : moved) {
				// An edge inside a moved node moves with it
				if (container == null || isInside(container, m.node))
					continue;
				if (source != null && isInside(source, m.node)) {
					sx += m.dx;
					sy += m.dy;
				}
				if (target != null && isInside(target, m.node)) {
					tx += m.dx;
					ty += m.dy;
				}
			}
			if (sx == 0 && sy == 0 && tx == 0 && ty == 0)
				continue;
			final boolean together = sx == tx && sy == ty;
			final List<double[]> middles = new ArrayList<>();
			for (ElkEdgeSection section : edge.getSections()) {
				if (together) {
					final List<Double> points = new ArrayList<>();
					points.add(section.getStartX() + sx);
					points.add(section.getStartY() + sy);
					for (ElkBendPoint pt : section.getBendPoints()) {
						points.add(pt.getX() + sx);
						points.add(pt.getY() + sy);
					}
					points.add(section.getEndX() + sx);
					points.add(section.getEndY() + sy);
					section.setPoints(toArray(points));
				} else {
					final double[] points = route(section, sx, sy, tx, ty,
							ports.containsKey(ent.getKey().getEntity1()) ? null : source,
							ports.containsKey(ent.getKey().getEntity2()) ? null : target, container);
					section.setPoints(points);
					middles.add(new double[] { (points[2] + points[4]) / 2, (points[3] + points[5]) / 2 });
				}
			}
			for (ElkLabel label : edge.getLabels()) {
				// The text says which label it is: 1 at the tail, 2 at the head,
				// X in the middle
				final String type = label.getText();
				if ("X".equals(type) && together == false && middles.size() > 0) {
					// On the part of the route across the flow, beside it
					final double[] middle = middles.get(0);
					if (leftToRight)
						label.setLocation(middle[0] + 4, middle[1] - label.getHeight() / 2);
					else
						label.setLocation(middle[0] - label.getWidth() / 2, middle[1] - label.getHeight() - 2);
					continue;
				}
				final double lx = "1".equals(type) ? sx : "2".equals(type) ? tx : (sx + tx) / 2;
				final double ly = "1".equals(type) ? sy : "2".equals(type) ? ty : (sy + ty) / 2;
				label.setLocation(label.getX() + lx, label.getY() + ly);
			}
		}
	}

	/**
	 * An orthogonal route of a section whose ends moved: along the flow, across
	 * it, then along it to the end. It turns across the flow next to the end
	 * that did not move: just outside the outermost cluster that holds that
	 * end without the other (on the side of the other end), else where the
	 * layout turned first (in the gap between that end's layer and the next),
	 * else a little after that end; halfway when both ends moved. An end that
	 * moved past the other along the flow meets its node on the other side.
	 *
	 * @param source the node of the start, <code>null</code> for a port
	 * @param target the node of the end, <code>null</code> for a port
	 * @return the start, the two bend points and the end, as x, y pairs
	 */
	private double[] route(ElkEdgeSection section, double sx, double sy, double tx, double ty, ElkNode source,
			ElkNode target, ElkNode container) {
		double x1 = section.getStartX() + sx, y1 = section.getStartY() + sy;
		double x2 = section.getEndX() + tx, y2 = section.getEndY() + ty;
		final boolean startStays = sx == 0 && sy == 0;
		final boolean endStays = tx == 0 && ty == 0;
		if (startStays == false && source != null) {
			final double a = facing(source, container, leftToRight ? x1 : y1, leftToRight ? x2 : y2);
			if (leftToRight)
				x1 = a;
			else
				y1 = a;
		}
		if (endStays == false && target != null) {
			final double a = facing(target, container, leftToRight ? x2 : y2, leftToRight ? x1 : y1);
			if (leftToRight)
				x2 = a;
			else
				y2 = a;
		}
		final List<ElkBendPoint> bends = new ArrayList<>(section.getBendPoints());
		// Coordinates along the flow
		final double a1 = leftToRight ? x1 : y1, a2 = leftToRight ? x2 : y2;
		final double step = Math.signum(a2 - a1) * 10;
		double turn = (a1 + a2) / 2;
		if (startStays) {
			turn = bends.isEmpty() ? a1 + step : along(bends.get(0));
			final ElkNode outer = outermost(source, container);
			if (outer != null)
				turn = outside(outer, a2 > a1);
		} else if (endStays) {
			turn = bends.isEmpty() ? a2 - step : along(bends.get(bends.size() - 1));
			final ElkNode outer = outermost(target, container);
			if (outer != null)
				turn = outside(outer, a1 > a2);
		}
		if (leftToRight)
			return new double[] { x1, y1, turn, y1, turn, y2, x2, y2 };
		return new double[] { x1, y1, x1, turn, x2, turn, x2, y2 };
	}

	/**
	 * Where a moved end meets its node along the flow: on the side that faces
	 * the other end when the other end is past the node, else where it was.
	 *
	 * @param end   the end, along the flow, in the frame of the container
	 * @param other the other end, along the flow
	 */
	private double facing(ElkNode node, ElkNode container, double end, double other) {
		final XPoint2D corner = CucaDiagramFileMakerElk.getPosition(node);
		final XPoint2D origin = container == null ? new XPoint2D(0, 0)
				: CucaDiagramFileMakerElk.getPosition(container);
		final double first = leftToRight ? corner.getX() - origin.getX() : corner.getY() - origin.getY();
		final double last = first + (leftToRight ? node.getWidth() : node.getHeight());
		if (other >= last)
			return last;
		if (other <= first)
			return first;
		return end;
	}

	/** Room between a route and a cluster it goes round. */
	private static final double GAP = 10;

	/**
	 * The outermost cluster around a node, inside the container of an edge;
	 * <code>null</code> when the node is a child of the container itself.
	 */
	private static ElkNode outermost(ElkNode node, ElkNode container) {
		if (node == null || container == null)
			return null;
		ElkNode result = null;
		for (ElkNode n = node.getParent(); n != null && n.equals(container) == false; n = n.getParent())
			result = n;
		return result;
	}

	/**
	 * Just outside a child of the container, along the flow: after it when the
	 * other end is further along the flow, else before it.
	 */
	private double outside(ElkNode child, boolean after) {
		final double start = leftToRight ? child.getX() : child.getY();
		final double length = leftToRight ? child.getWidth() : child.getHeight();
		if (after)
			return start + length + GAP;
		// Going down, the title of a cluster is drawn above it (MyElkCluster):
		// the size of its label
		double title = 0;
		if (leftToRight == false)
			for (ElkLabel label : child.getLabels())
				title = Math.max(title, label.getHeight() + 4);
		return start - title - GAP;
	}

	private double along(ElkBendPoint point) {
		return leftToRight ? point.getX() : point.getY();
	}

	/** The clusters around a moved node grow to hold it, up to the top level. */
	private static void grow(ElkNode node) {
		for (ElkNode child = node, parent = node.getParent(); parent != null
				&& parent.getParent() != null; child = parent, parent = parent.getParent()) {
			final double width = Math.max(parent.getWidth(), child.getX() + child.getWidth() + MARGIN);
			final double height = Math.max(parent.getHeight(), child.getY() + child.getHeight() + MARGIN);
			if (width == parent.getWidth() && height == parent.getHeight())
				return;
			parent.setDimensions(width, height);
		}
	}

	/** Whether a node is this one or inside it. */
	private static boolean isInside(ElkNode node, ElkNode container) {
		for (ElkNode n = node; n != null; n = n.getParent())
			if (n.equals(container))
				return true;
		return false;
	}

	/** The node an edge meets for an entity: its node, its cluster, or the node of its port. */
	private static ElkNode owner(Entity entity, Map<Entity, ElkNode> nodes, Map<Entity, ElkNode> clusters,
			Map<Entity, ElkPort> ports) {
		final ElkNode node = nodes.get(entity);
		if (node != null)
			return node;
		final ElkNode cluster = clusters.get(entity);
		if (cluster != null)
			return cluster;
		final ElkPort port = ports.get(entity);
		return port == null ? null : port.getParent();
	}

	private static Map<String, ElkNode> byName(Map<Entity, ElkNode> nodes, Map<Entity, ElkNode> clusters) {
		final Map<String, ElkNode> result = new HashMap<>();
		for (Map<Entity, ElkNode> map : Arrays.asList(clusters, nodes))
			for (Map.Entry<Entity, ElkNode> ent : map.entrySet())
				if (ent.getKey().getSysmlName() != null)
					result.put(ent.getKey().getSysmlName(), ent.getValue());
		return result;
	}

	private static double[] toArray(List<Double> values) {
		final double[] result = new double[values.size()];
		for (int i = 0; i < result.length; i++)
			result[i] = values.get(i);
		return result;
	}

}

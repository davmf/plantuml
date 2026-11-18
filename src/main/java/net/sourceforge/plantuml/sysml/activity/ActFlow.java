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
package net.sourceforge.plantuml.sysml.activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.sourceforge.plantuml.sysml.SysmlModel;
import net.sourceforge.plantuml.sysml.SysmlNodes;
import net.sourceforge.plantuml.sysml.SysmlOptions;
import net.sourceforge.plantuml.sysml.SysmlText;
import net.sourceforge.plantuml.sysml.activity.ActWriter.Edge;
import net.sourceforge.plantuml.sysml.activity.ActWriter.Element;

/**
 * Writes an Activity in PlantUML's activity syntax: <code>start</code>, one
 * <code>:action;</code> per Action, <code>stop</code>.
 * <p>
 * The profile has no initial, final, fork or decision nodes: they are
 * inferred from the edges. Each container (the activity, each region) is a
 * graph with a virtual entry before the nodes nothing flows into and a
 * virtual exit after the nodes nothing flows out of. A node with several
 * outgoing edges opens a <code>fork</code> (or an <code>if</code> /
 * <code>switch</code> when its edges carry guards), closed at the node's
 * immediate postdominator. That only works for structured flow: when a node
 * would have to be written twice, or an edge is left over (cycles, edges
 * between branches), {@link Unstructured} is thrown and the activity is
 * drawn as a graph instead.
 * <ul>
 * <li>an ObjectNode is an <code>&lt;&lt;object&gt;&gt;</code> box;</li>
 * <li>Partitions are swimlanes;</li>
 * <li>regions are <code>partition</code> frames; an ExpansionRegion holds
 * its input collections, input elements, contents, output elements and
 * output collections, in that order when no edge says otherwise;</li>
 * <li>an interruptFlow leaves its region through a connector, drawn
 * beside the region's contents, and resumes from the same connector as a
 * flow of its own.</li>
 * </ul>
 */
final class ActFlow {

	/** The activity cannot be written as structured control flow. */
	static final class Unstructured extends Exception {
		Unstructured(String message) {
			super(message);
		}
	}

	private static final class Arc {
		final Element to;
		/** <code>null</code> for an arc the writer adds (entry, exit, expansion order) */
		final Edge edge;

		Arc(Element to, Edge edge) {
			this.to = to;
			this.edge = edge;
		}
	}

	/** The nodes of one container, with their arcs and immediate postdominators. */
	private static final class Graph {
		final Element entry = new Element();
		final Element exit = new Element();
		final List<Element> nodes = new ArrayList<>();
		final Map<Element, List<Arc>> out = new LinkedHashMap<>();
		final Map<Element, Integer> in = new HashMap<>();
		final Map<Element, Element> ipdom = new HashMap<>();
		int arcs;

		Graph() {
			out.put(entry, new ArrayList<Arc>());
			out.put(exit, new ArrayList<Arc>());
		}

		void add(Element e) {
			nodes.add(e);
			out.put(e, new ArrayList<Arc>());
		}

		boolean contains(Element e) {
			return out.containsKey(e);
		}

		void arc(Element from, Element to, Edge edge) {
			for (Arc a : out.get(from))
				if (a.to == to)
					return;
			out.get(from).add(new Arc(to, edge));
			in.put(to, inDegree(to) + 1);
			arcs++;
		}

		int inDegree(Element e) {
			final Integer result = in.get(e);
			return result == null ? 0 : result;
		}

		/** Immediate postdominators, from the postdominator sets. */
		void postdominators() throws Unstructured {
			final List<Element> all = new ArrayList<>(out.keySet());
			final Map<Element, Set<Element>> pdom = new HashMap<>();
			for (Element e : all)
				pdom.put(e, new LinkedHashSet<>(all));
			pdom.get(exit).retainAll(Collections.singleton(exit));
			boolean changed = true;
			while (changed) {
				changed = false;
				for (Element e : all) {
					if (e == exit)
						continue;
					final Set<Element> next = new LinkedHashSet<>();
					boolean first = true;
					for (Arc a : out.get(e)) {
						if (first)
							next.addAll(pdom.get(a.to));
						else
							next.retainAll(pdom.get(a.to));
						first = false;
					}
					next.add(e);
					if (next.equals(pdom.get(e)) == false) {
						pdom.put(e, next);
						changed = true;
					}
				}
			}
			for (Element e : all) {
				if (e == exit || out.get(e).size() < 2)
					continue;
				if (pdom.get(e).contains(exit) == false)
					throw new Unstructured(label(e) + " never reaches the end");
				final Set<Element> strict = new HashSet<>(pdom.get(e));
				strict.remove(e);
				for (Element d : strict)
					if (pdom.get(d).equals(strict))
						ipdom.put(e, d);
			}
		}
	}

	private static String label(Element e) {
		return e.name == null ? "the start" : e.name;
	}

	private final SysmlModel model;
	private final SysmlOptions options;
	private final boolean userEdgeLabel;
	private final List<Element> nodes;
	private final List<Element> regions;
	private final List<Element> partitions;
	private final List<Edge> edges;

	private final List<String> out = new ArrayList<>();
	/** The region drawing each region member (collections, elements, contents) */
	private final Map<Element, Element> regionOf = new HashMap<>();
	private final Map<Element, List<Edge>> interrupts = new LinkedHashMap<>();
	private final Map<Edge, Integer> connectors = new HashMap<>();
	private final Set<Element> written = new HashSet<>();
	private final boolean lanes;
	private String lane;
	private int consumed;
	private int total;

	ActFlow(SysmlModel model, SysmlOptions options, boolean userEdgeLabel, List<Element> nodes, List<Element> regions,
			List<Element> partitions, List<Edge> edges) {
		this.model = model;
		this.options = options;
		this.userEdgeLabel = userEdgeLabel;
		this.nodes = nodes;
		this.regions = regions;
		this.partitions = partitions;
		this.edges = edges;
		for (Element r : regions) {
			for (Element e : r.ports)
				regionOf.put(e, r);
			for (Element e : r.inner)
				regionOf.put(e, r);
		}
		for (Element e : nodes)
			if (e.container != null && e.container.isRegion())
				regionOf.put(e, e.container);
		boolean anyLane = false;
		for (Element e : nodes)
			if (laneOf(e) != null)
				anyLane = true;
		this.lanes = anyLane;
	}

	List<String> write(String activityName) throws Unstructured {
		final Graph top = topGraph();
		if (lanes)
			declareLanes();
		// A frame would repeat in every swimlane: there the name is a title
		final boolean frame = options.isFrame() && lanes == false;
		if (options.isFrame() && lanes)
			out.add("title " + SysmlText.call("$sysml_activity_label", activityName));
		if (frame)
			out.add("partition \"" + SysmlText.call("$sysml_activity_label", activityName) + "\" {");

		if (top.out.get(top.entry).isEmpty() == false) {
			switchLane(top.out.get(top.entry).get(0).to);
			out.add("start");
			chain(top, top.entry, top.exit);
			out.add("stop");
		}
		for (List<Edge> list : interrupts.values())
			for (Edge edge : list) {
				final Element target = unit(edge.to, null);
				if (written.contains(target))
					throw new Unstructured(edge.node.getName() + ": the interrupted flow joins another flow");
				switchLane(target);
				out.add("(" + connectors.get(edge) + ")");
				out.add(arrow(edge, edge.guard) + "");
				chain(top, target, top.exit);
				out.add("stop");
			}
		for (Element e : top.nodes)
			if (written.contains(e) == false && isolated(top, e)) {
				switchLane(e);
				node(e);
				out.add("detach");
			}
		if (frame)
			out.add("}");

		for (Element e : top.nodes)
			if (written.contains(e) == false)
				throw new Unstructured(label(e) + " is in a cycle");
		if (consumed != total)
			throw new Unstructured("some edges join parallel branches");
		return out;
	}

	// ------------------------------------------------------------------
	// Graphs
	// ------------------------------------------------------------------

	/** The node standing for an edge end in a container: a region stands for its members. */
	private Element unit(Element e, Element container) {
		if (e.owner != null)
			e = e.owner;
		final Element region = regionOf.get(e);
		if (container == null && region != null)
			return region;
		return e;
	}

	private Graph topGraph() throws Unstructured {
		final Graph g = new Graph();
		for (Element r : regions)
			if (r.container == null || r.container.isRegion() == false)
				g.add(r);
		for (Element e : nodes)
			if (regionOf.containsKey(e) == false)
				g.add(e);
		final Set<Element> interruptTargets = new HashSet<>();
		for (Edge edge : edges) {
			final Element from = unit(edge.from, null);
			final Element to = unit(edge.to, null);
			if (edge.isInterrupt()) {
				List<Edge> list = interrupts.get(from);
				if (list == null) {
					list = new ArrayList<>();
					interrupts.put(from, list);
				}
				list.add(edge);
				connectors.put(edge, connectors.size() + 1);
				interruptTargets.add(to);
				continue;
			}
			if (from == to || g.contains(from) == false || g.contains(to) == false)
				continue;
			g.arc(from, to, edge);
			total++;
		}
		for (Element e : g.nodes) {
			if (isolated(g, e) || interruptTargets.contains(e))
				continue;
			if (g.inDegree(e) == 0)
				g.arc(g.entry, e, null);
			if (g.out.get(e).isEmpty())
				g.arc(e, g.exit, null);
		}
		for (Element e : interruptTargets)
			if (g.inDegree(e) == 0 && g.out.get(e).isEmpty())
				g.arc(e, g.exit, null);
		g.postdominators();
		return g;
	}

	private boolean isolated(Graph g, Element e) {
		if (g.inDegree(e) > 0 || g.out.get(e).isEmpty() == false || interrupts.containsKey(e))
			return false;
		for (List<Edge> list : interrupts.values())
			for (Edge edge : list)
				if (unit(edge.to, null) == e)
					return false;
		return true;
	}

	/**
	 * A region's members. An ExpansionRegion's are layered: collections in,
	 * elements in, contents, elements out, collections out; a member nothing
	 * flows into is fed by the last members of the layer before it.
	 */
	private Graph regionGraph(Element r) throws Unstructured {
		final Graph g = new Graph();
		final List<List<Element>> layers = new ArrayList<>();
		if (r.is(ActProfile.EXPANSION_REGION)) {
			layers.add(filter(r.ports, true));
			layers.add(filter(r.inner, true));
		}
		final List<Element> contents = new ArrayList<>();
		for (Element e : nodes)
			if (e.container == r)
				contents.add(e);
		layers.add(contents);
		if (r.is(ActProfile.EXPANSION_REGION)) {
			layers.add(filter(r.inner, false));
			layers.add(filter(r.ports, false));
		}
		for (List<Element> layer : layers)
			for (Element e : layer)
				g.add(e);
		for (Edge edge : edges) {
			if (edge.isInterrupt())
				continue;
			final Element from = unit(edge.from, r);
			final Element to = unit(edge.to, r);
			final boolean fromInside = g.contains(from);
			final boolean toInside = g.contains(to);
			if (fromInside && toInside)
				g.arc(from, to, edge);
			else if (fromInside && to == r)
				g.arc(from, g.exit, edge);
			else if (toInside && from == r)
				g.arc(g.entry, to, edge);
			else
				continue;
			total++;
		}
		final Set<Element> sinks = new HashSet<>();
		for (Element e : g.nodes)
			if (g.out.get(e).isEmpty())
				sinks.add(e);
		List<Element> previous = null;
		for (List<Element> layer : layers) {
			if (layer.isEmpty())
				continue;
			for (Element e : layer)
				if (g.inDegree(e) == 0) {
					if (previous == null) {
						g.arc(g.entry, e, null);
						continue;
					}
					boolean fed = false;
					for (Element p : previous)
						if (sinks.contains(p)) {
							g.arc(p, e, null);
							fed = true;
						}
					if (fed == false)
						g.arc(g.entry, e, null);
				}
			previous = layer;
		}
		for (Element e : g.nodes)
			if (g.out.get(e).isEmpty())
				g.arc(e, g.exit, null);
		if (g.nodes.isEmpty())
			g.arc(g.entry, g.exit, null);
		g.postdominators();
		return g;
	}

	private static List<Element> filter(List<Element> list, boolean input) {
		final List<Element> result = new ArrayList<>();
		for (Element e : list)
			if (e.input == input)
				result.add(e);
		return result;
	}

	// ------------------------------------------------------------------
	// Writing
	// ------------------------------------------------------------------

	/** Writes from a node up to (not including) a stop node. */
	private void chain(Graph g, Element from, Element stop) throws Unstructured {
		Element current = from;
		while (current != stop) {
			if (current != g.entry) {
				if (written.contains(current))
					throw new Unstructured(label(current) + " is reached by more than one path");
				node(current);
			}
			final List<Arc> arcs = g.out.get(current);
			if (arcs.size() == 1) {
				step(arcs.get(0), "");
				current = arcs.get(0).to;
				continue;
			}
			if (arcs.isEmpty())
				throw new Unstructured(label(current) + " does not reach the end");
			final Element join = g.ipdom.get(current);
			if (join == null)
				throw new Unstructured(label(current) + " has branches that do not join");
			branches(g, arcs, join);
			current = join;
		}
	}

	private void branches(Graph g, List<Arc> arcs, Element join) throws Unstructured {
		boolean guarded = false;
		for (Arc a : arcs)
			if (a.edge != null && a.edge.guard.isEmpty() == false)
				guarded = true;
		if (guarded == false) {
			out.add("fork");
			for (int i = 0; i < arcs.size(); i++) {
				if (i > 0)
					out.add("fork again");
				branch(g, arcs.get(i), join);
			}
			out.add("end fork");
			return;
		}
		if (arcs.size() == 2) {
			out.add("if () then (" + guard(arcs.get(0)) + ")");
			branch(g, arcs.get(0), join);
			out.add("else (" + guard(arcs.get(1)) + ")");
			branch(g, arcs.get(1), join);
			out.add("endif");
			return;
		}
		out.add("switch ()");
		for (Arc a : arcs) {
			out.add("case (" + guard(a) + ")");
			branch(g, a, join);
		}
		out.add("endswitch");
	}

	private void branch(Graph g, Arc arc, Element join) throws Unstructured {
		step(arc, null);
		chain(g, arc.to, join);
	}

	/**
	 * Accounts for an arc and writes its arrow when it is not plain.
	 *
	 * @param guard the guard to label it with; <code>null</code> when the
	 *              branch shows it
	 */
	private void step(Arc arc, String guard) {
		if (arc.edge == null)
			return;
		consumed++;
		final String line = arrow(arc.edge, guard == null ? "" : arc.edge.guard);
		if (line.isEmpty() == false)
			out.add(line);
	}

	private static String guard(Arc a) {
		if (a.edge == null || a.edge.guard.isEmpty())
			return "else";
		return "[" + a.edge.guard + "]";
	}

	private String arrow(Edge edge, String guard) {
		final boolean labelled = guard.isEmpty() == false || edge.weight.isEmpty() == false || edge.isInterrupt()
				|| userEdgeLabel;
		String head = "->";
		if (options.isStyle() && edge.isInterrupt())
			head = "-[#C62828]->";
		else if (options.isStyle() && "objectFlow".equals(edge.kind))
			head = "-[dashed]->";
		if (labelled)
			return head + " " + SysmlText.call("$sysml_edge_label", edge.kind, guard, edge.weight, edge.name) + ";";
		return "->".equals(head) ? "" : head;
	}

	private void node(Element e) throws Unstructured {
		written.add(e);
		switchLane(e);
		if (e.isRegion()) {
			region(e);
			return;
		}
		if (e.is(ActProfile.OBJECT_NODE)) {
			out.add(":" + SysmlText.call("$sysml_object_label", e.name, SysmlNodes.text(model, e.node, "typeName", ""),
					SysmlNodes.text(model, e.node, "ordering", ""), SysmlNodes.text(model, e.node, "upper", ""))
					+ "; <<object>>");
			return;
		}
		out.add(":" + SysmlText.call("$sysml_action_label", e.name) + ";");
	}

	private void region(Element r) throws Unstructured {
		final String mode = r.is(ActProfile.EXPANSION_REGION) ? SysmlNodes.text(model, r.node, "mode", "") : "";
		out.add("partition \"" + SysmlText.call("$sysml_region_label", r.name, r.category, mode) + "\" <<"
				+ r.category + ">> {");
		final Graph g = regionGraph(r);
		final List<Edge> leaving = interrupts.get(r);
		final String saved = lane;
		if (leaving == null) {
			chain(g, g.entry, g.exit);
		} else {
			out.add("split");
			chain(g, g.entry, g.exit);
			for (Edge edge : leaving) {
				out.add("split again");
				out.add("-[hidden]->");
				out.add("(" + connectors.get(edge) + ")");
				out.add("detach");
			}
			out.add("end split");
		}
		lane = saved;
		out.add("}");
	}

	// ------------------------------------------------------------------
	// Swimlanes
	// ------------------------------------------------------------------

	private static Element laneOf(Element e) {
		Element c = e.container;
		if (c != null && c.isRegion())
			c = c.container;
		return c != null && c.is(ActProfile.PARTITION) ? c : null;
	}

	private String laneLabel(Element partition) {
		if (partition == null)
			return " ";
		return SysmlText.call("$sysml_partition_label", partition.name,
				SysmlNodes.text(model, partition.node, "represents", ""));
	}

	private void declareLanes() {
		final Set<Element> used = new HashSet<>();
		boolean unassigned = false;
		for (Element e : nodes) {
			final Element p = laneOf(regionOf.containsKey(e) ? regionOf.get(e) : e);
			if (p == null)
				unassigned = true;
			else
				used.add(p);
		}
		for (Element r : regions)
			if (laneOf(r) == null)
				unassigned = true;
		for (Element p : partitions)
			if (used.contains(p))
				out.add("|" + laneLabel(p) + "|");
		if (unassigned)
			out.add("|" + laneLabel(null) + "|");
	}

	/** Region members stay in the region's lane: a frame cannot span lanes. */
	private void switchLane(Element e) {
		if (lanes == false || regionOf.containsKey(e))
			return;
		final String label = laneLabel(laneOf(e));
		if (label.equals(lane) == false) {
			out.add("|" + label + "|");
			lane = label;
		}
	}

}

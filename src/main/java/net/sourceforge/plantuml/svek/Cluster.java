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
 * Original Author:  Arnaud Roques
 * Contribution :  Hisashi Miyashita
 *
 *
 */
package net.sourceforge.plantuml.svek;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.atmp.CucaDiagram;
import net.sourceforge.plantuml.abel.CucaNote;
import net.sourceforge.plantuml.abel.Entity;
import net.sourceforge.plantuml.abel.EntityPosition;
import net.sourceforge.plantuml.abel.GroupType;
import net.sourceforge.plantuml.abel.Together;
import net.sourceforge.plantuml.core.DiagramType;
import net.sourceforge.plantuml.decoration.symbol.USymbol;
import net.sourceforge.plantuml.decoration.symbol.USymbols;
import net.sourceforge.plantuml.dot.GraphvizVersion;
import net.sourceforge.plantuml.klimt.UGroup;
import net.sourceforge.plantuml.klimt.UGroupType;
import net.sourceforge.plantuml.klimt.UStroke;
import net.sourceforge.plantuml.klimt.UTranslate;
import net.sourceforge.plantuml.klimt.color.ColorType;
import net.sourceforge.plantuml.klimt.color.Colors;
import net.sourceforge.plantuml.klimt.color.HColor;
import net.sourceforge.plantuml.klimt.color.HColorSet;
import net.sourceforge.plantuml.klimt.color.HColors;
import net.sourceforge.plantuml.klimt.drawing.UGraphic;
import net.sourceforge.plantuml.klimt.font.StringBounder;
import net.sourceforge.plantuml.klimt.geom.HorizontalAlignment;
import net.sourceforge.plantuml.klimt.geom.MagneticBorder;
import net.sourceforge.plantuml.klimt.geom.Side;
import net.sourceforge.plantuml.klimt.geom.MagneticBorderNone;
import net.sourceforge.plantuml.klimt.geom.Moveable;
import net.sourceforge.plantuml.klimt.geom.RectangleArea;
import net.sourceforge.plantuml.klimt.geom.XDimension2D;
import net.sourceforge.plantuml.klimt.geom.XPoint2D;
import net.sourceforge.plantuml.klimt.shape.TextBlock;
import net.sourceforge.plantuml.klimt.shape.UComment;
import net.sourceforge.plantuml.klimt.shape.ULine;
import net.sourceforge.plantuml.skin.AlignmentParam;
import net.sourceforge.plantuml.skin.PragmaKey;
import net.sourceforge.plantuml.stereo.Stereotype;
import net.sourceforge.plantuml.style.ISkinParam;
import net.sourceforge.plantuml.style.PName;
import net.sourceforge.plantuml.style.SName;
import net.sourceforge.plantuml.style.Style;
import net.sourceforge.plantuml.style.StyleBuilder;
import net.sourceforge.plantuml.style.StyleQueries;
import net.sourceforge.plantuml.style.StyleQuery;
import net.sourceforge.plantuml.svek.image.EntityImageNoteLink;
import net.sourceforge.plantuml.svek.image.EntityImagePort;
import net.sourceforge.plantuml.svek.image.EntityImageState;
import net.sourceforge.plantuml.svek.image.EntityImageStateCommon;
import net.sourceforge.plantuml.url.Url;
import net.sourceforge.plantuml.utils.LineLocation;
import net.sourceforge.plantuml.utils.MyCollections;
import net.sourceforge.plantuml.utils.Position;

public class Cluster implements Moveable {

	// /* private */ static final String RANK_SAME = "same";
	/* private */ static final String RANK_SOURCE = "source";
	/* private */ static final String RANK_SINK = "sink";
	public final static String CENTER_ID = "za";

	private final Cluster parentCluster;
	private final Entity group;
	private final List<SvekNode> nodes = new ArrayList<>();
	private final List<Cluster> children = new ArrayList<>();
	private final int color;
	private final int colorTitle;
	private final int colorNoteTop;
	private final int colorNoteBottom;
	private final ISkinParam skinParam;
	protected final CucaDiagram diagram;

	private ClusterHeader clusterHeader;

	private XPoint2D xyTitle;

	private XPoint2D xyNoteTop;
	private XPoint2D xyNoteBottom;

	private RectangleArea rectangleArea;
	private boolean insidePortsRepositioned;
	private final LineLocation location;

	public void moveDelta(double deltaX, double deltaY) {
		if (this.xyNoteTop != null)
			this.xyNoteTop = this.xyNoteTop.move(deltaX, deltaY);
		if (this.xyNoteBottom != null)
			this.xyNoteBottom = this.xyNoteBottom.move(deltaX, deltaY);
		if (this.xyTitle != null)
			this.xyTitle = this.xyTitle.move(deltaX, deltaY);
		if (this.rectangleArea != null)
			this.rectangleArea = this.rectangleArea.move(deltaX, deltaY);

	}

	private Set<EntityPosition> entityPositionsExceptNormal() {
		final Set<EntityPosition> result = EnumSet.<EntityPosition>noneOf(EntityPosition.class);
		for (SvekNode sh : nodes)
			if (sh.getEntityPosition() != EntityPosition.NORMAL)
				result.add(sh.getEntityPosition());

		return MyCollections.unmodifiableSet(result);
	}

	public Cluster(LineLocation location, CucaDiagram diagram, ColorSequence colorSequence, Entity root) {
		this(location, diagram, null, colorSequence, root);
	}

	private Cluster(LineLocation location, CucaDiagram diagram, Cluster parentCluster, ColorSequence colorSequence,
			Entity group) {
		if (group == null)
			throw new IllegalStateException();

		this.location = location;
		this.parentCluster = parentCluster;
		this.group = group;
		this.diagram = diagram;

		this.color = colorSequence.getValue();
		this.colorTitle = colorSequence.getValue();
		this.colorNoteTop = colorSequence.getValue();
		this.colorNoteBottom = colorSequence.getValue();
		this.skinParam = group.getColors().mute(diagram.getSkinParam());
	}

	@Override
	public String toString() {
		return super.toString() + " " + group;
	}

	public final Cluster getParentCluster() {
		return parentCluster;
	}

	public void addNode(SvekNode node) {
		this.nodes.add(Objects.requireNonNull(node));
		node.setCluster(this);
	}

	public final List<SvekNode> getNodes() {
		return MyCollections.unmodifiableList(nodes);
	}

	public final List<SvekNode> getNodes(EnumSet<EntityPosition> position) {
		final List<SvekNode> result = new ArrayList<>();
		for (SvekNode node : nodes)
			if (position.contains(node.getEntityPosition()))
				result.add(node);
		return MyCollections.unmodifiableList(result);
	}

	private List<SvekNode> getNodesOrderedTop(Collection<SvekEdge> lines) {
		final List<SvekNode> firsts = new ArrayList<>();
		final Map<String, SvekNode> shs = new HashMap<String, SvekNode>();

		for (final Iterator<SvekNode> it = nodes.iterator(); it.hasNext();) {
			final SvekNode node = it.next();
			shs.put(node.getUid(), node);
		}

		for (SvekEdge l : lines)
			if (l.isInverted()) {
				final SvekNode sh = shs.get(l.getStartUidPrefix());
				if (sh != null && isNormalPosition(sh))
					firsts.add(0, sh);
			}

		return firsts;
	}

	private boolean isNormalPosition(final SvekNode sh) {
		return sh.getEntityPosition() == EntityPosition.NORMAL;
	}

	private List<SvekNode> getNodesOrderedWithoutTop(Collection<SvekEdge> lines) {
		final List<SvekNode> all = new ArrayList<>(nodes);
		final Map<String, SvekNode> shs = new HashMap<String, SvekNode>();

		for (final Iterator<SvekNode> it = all.iterator(); it.hasNext();) {
			final SvekNode sh = it.next();
			if (isNormalPosition(sh) == false) {
				it.remove();
				continue;
			}
			shs.put(sh.getUid(), sh);
		}

		for (SvekEdge l : lines)
			if (l.isInverted()) {
				final SvekNode sh = shs.get(l.getStartUidPrefix());
				if (sh != null)
					all.remove(sh);
			}

		return all;
	}

	public final List<Cluster> getChildren() {
		return MyCollections.unmodifiableList(children);
	}

	public Cluster createChild(LineLocation location, ClusterHeader clusterHeader, ColorSequence colorSequence,
			Entity g) {
		final Cluster child = new Cluster(location, diagram, this, colorSequence, g);
		child.clusterHeader = clusterHeader;
		this.children.add(child);
		return child;
	}

	public final Set<Entity> getGroups() {
		return Collections.singleton(group);
	}

	final Entity getGroup() {
		return group;
	}

	public final int getTitleAndAttributeWidth() {
		final double minimumWidth = getStyle().value(PName.MinimumWidth).asDouble();
		return Math.max(clusterHeader.getTitleAndAttributeWidth(), (int) Math.ceil(minimumWidth));
	}

	public final int getTitleAndAttributeHeight() {
		return clusterHeader.getTitleAndAttributeHeight();
	}

	public RectangleArea getRectangleArea() {
		return rectangleArea;
	}

	public void setRectangleArea(RectangleArea rect) {
		this.rectangleArea = rect;
	}

	public void setTitlePosition(XPoint2D pos) {
		this.xyTitle = pos;
	}

	public void setNoteTopPosition(XPoint2D pos) {
		this.xyNoteTop = pos;
	}

	public void setNoteBottomPosition(XPoint2D pos) {
		this.xyNoteBottom = pos;
	}

	static public StyleQuery getDefaultStyleDefinition(SName diagramStyleName, USymbol symbol,
			GroupType groupType) {
		if (diagramStyleName == SName.stateDiagram)
			return StyleQueries.STATEDIAG_STATE_GROUP;
		if (symbol != null)
			return StyleQueries.GROUP.add(diagramStyleName).addSNames(symbol.getSNames());
		if (groupType == GroupType.PACKAGE)
			return StyleQueries.PACKAGE_GROUP.add(diagramStyleName);

		return StyleQueries.GROUP.add(diagramStyleName);
	}

	public void drawU(UGraphic ug) {
		if (group.isHidden())
			return;

		if (diagram.getPragma().isTrue(PragmaKey.KERMOR)) {
			if (xyNoteTop != null)
				getCucaNote(Position.TOP).drawU(ug.apply(UTranslate.point(xyNoteTop)));
			if (xyNoteBottom != null)
				getCucaNote(Position.BOTTOM).drawU(ug.apply(UTranslate.point(xyNoteBottom)));
		}

		final String fullName = group.getName();
		if (fullName.startsWith("##") == false)
			ug.draw(new UComment("cluster " + fullName));

		final DiagramType diagramType = diagram.getDiagramType();
		final Style style = getStyle();
		final double shadowing = style.getShadowing();
		HColor borderColor;
		if (group.getColors().getColor(ColorType.LINE) != null)
			borderColor = group.getColors().getColor(ColorType.LINE);
		else
			borderColor = style.value(PName.LineColor).asColor(skinParam.getIHtmlColorSet());
		double rounded = style.value(PName.RoundCorner).asDouble();

		if (skinParam.strictUmlStyle())
			rounded = 0;

		final double diagonalCorner = style.value(PName.DiagonalCorner).asDouble();

		// ug.startGroup(Collections.singletonMap(UGroupType.ID, "cluster_" +
		// fullName));

		final UGroup uGroup = new UGroup(group.getLocation());
		uGroup.put(UGroupType.CLASS, "cluster");
		uGroup.put(UGroupType.ID, "cluster_" + fullName);
		uGroup.put(UGroupType.DATA_ENTITY, group.getName());
		uGroup.put(UGroupType.DATA_UID, group.getUid());
		uGroup.put(UGroupType.DATA_QUALIFIED_NAME, group.getQuark().getQualifiedName());
		uGroup.putSysmlName(group.getSysmlName());
		ug.startGroup(uGroup);

		final Url url = group.getUrl99();
		if (url != null)
			ug.startUrl(url);

		try {
			if (entityPositionsExceptNormal().size() > 0 && group.getGroupType() != GroupType.CONNECTOR)
				manageEntryExitPoint(ug.getStringBounder());

			repositionConnectorGroups(ug.getStringBounder());

			if (skinParam.useSwimlanes(diagramType)) {
				drawSwinLinesState(ug, borderColor);
				return;
			}
			final boolean isState = diagramType == DiagramType.STATE;

			if (isState && group.getUSymbol() == null) {
				drawUState(ug, diagramType, rounded, shadowing);
				return;
			}
			PackageStyle packageStyle = group.getPackageStyle();
			if (packageStyle == null)
				packageStyle = skinParam.packageStyle();

			final UStroke stroke = getStrokeInternal(group, style);

			HColor backColor = getBackColor(style);
			backColor = getBackColor(backColor, group.getStereotype(), diagramType.getStyleName(), group.getUSymbol(),
					skinParam.getCurrentStyleBuilder(), skinParam.getIHtmlColorSet(), group.getGroupType());

			final ClusterDecoration decoration = new ClusterDecoration(packageStyle, group.getUSymbol(),
					clusterHeader.getTitle(), clusterHeader.getStereo(), rectangleArea, stroke);
//			final HorizontalAlignment horizontalAlignment = skinParam
//			.getHorizontalAlignment(AlignmentParam.packageTitleAlignment, null, false, null);
			final HorizontalAlignment horizontalAlignment = clusterHeader.getTitleHorizontalAlignment();

			decoration.drawU(ug, backColor, borderColor, shadowing, rounded, horizontalAlignment,
					skinParam.getStereotypeAlignment(), diagonalCorner);

		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			if (url != null)
				ug.closeUrl();
			ug.closeGroup();
		}
	}

	private Style getStyle() {
		final DiagramType diagramType = diagram.getDiagramType();
		final USymbol uSymbol = group.getUSymbol() == null ? USymbols.PACKAGE : group.getUSymbol();
		final Style style = skinParam.getCurrentStyleBuilder().getMergedStyle(getDefaultStyleDefinition(
				diagramType.getStyleName(), uSymbol, group.getGroupType()).withStereotype(group.getStereotype()));
		return style;
	}

	EntityImageNoteLink getCucaNote(Position position) {
		final List<CucaNote> notes = getGroup().getNotes(position);
		if (notes.size() == 0)
			return null;
		final CucaNote note = notes.get(0);
		return new EntityImageNoteLink(note.getDisplay(), note.getColors(), skinParam,
				skinParam.getCurrentStyleBuilder());
	}

	static public UStroke getStrokeInternal(Entity group, Style style) {
		final Colors colors = group.getColors();
		if (colors.getSpecificLineStroke() != null)
			return colors.getSpecificLineStroke();

		return style.getStroke();
	}

	void manageEntryExitPoint(StringBounder stringBounder) {
		if (insidePortsRepositioned)
			return;

		final Collection<RectangleArea> insides = new ArrayList<>();
		final List<XPoint2D> points = new ArrayList<>();
		for (SvekNode sh : nodes)
			if (isNormalPosition(sh))
				insides.add(sh.getRectangleArea());
			else
				points.add(sh.getRectangleArea().getPointCenter());

		for (Cluster in : children)
			if (in.getRectangleArea() == null)
				System.err.println("Frontier null for " + in);
			else
				insides.add(in.getRectangleArea());

		final FrontierCalculator frontierCalculator = new FrontierCalculator(getRectangleArea(), insides, points,
				skinParam.getRankdir());
		if (getTitleAndAttributeWidth() > 0 && getTitleAndAttributeHeight() > 0)
			frontierCalculator.ensureMinWidth(getTitleAndAttributeWidth() + 10);

		this.rectangleArea = frontierCalculator.getSuggestedPosition();
		adjustRectangleForInsidePorts(stringBounder);

		final double widthTitle = clusterHeader.getTitle().calculateDimension(stringBounder).getWidth();
		final double minX = rectangleArea.getMinX();
		final double minY = rectangleArea.getMinY();
		this.xyTitle = new XPoint2D(minX + ((rectangleArea.getWidth() - widthTitle) / 2), minY + IEntityImage.MARGIN);
	}

	private void adjustRectangleForInsidePorts(StringBounder stringBounder) {
		int maxInsidePortCount = 0;
		double maxLeftLabelWidth = 0;
		double maxRightLabelWidth = 0;
		for (SvekNode node : nodes) {
			if (node.getEntityPosition().isPort() == false)
				continue;
			if (EntityImagePort.hasInsideLabel(node.getEntity()) == false)
				continue;
			final EnumSet<EntityPosition> positions = node.getEntityPosition().isInput()
					? EntityPosition.getInputs() : EntityPosition.getOutputs();
			int count = 0;
			for (SvekNode other : nodes)
				if (positions.contains(other.getEntityPosition())
						&& EntityImagePort.hasInsideLabel(other.getEntity()))
					count++;
			maxInsidePortCount = Math.max(maxInsidePortCount, count);
			if (node.getImage() instanceof EntityImagePort) {
				final double labelWidth = ((EntityImagePort) node.getImage())
						.getInsideLabelWidth(stringBounder);
				if (node.getEntityPosition().isInput())
					maxLeftLabelWidth = Math.max(maxLeftLabelWidth, labelWidth);
				else
					maxRightLabelWidth = Math.max(maxRightLabelWidth, labelWidth);
			}
		}
		if (maxInsidePortCount == 0)
			return;
		final RectangleArea beforeResize = rectangleArea;
		final boolean hasBoardPorts = hasBoardPortNodes();
		final double symbolSize = 2 * EntityPosition.RADIUS;
		final double spacing = EntityImagePort.getInsidePortSpacing();
		final double titleHeight = getTitleAndAttributeHeight();
		final double labelGap = 5;
		final double gap = labelGap * 3;
		if (hasBoardPorts == false) {
			final double neededHeight = titleHeight + gap
					+ (maxInsidePortCount - 1) * spacing + symbolSize + gap;
			final double currentHeight = rectangleArea.getHeight();
			if (neededHeight < currentHeight)
				this.rectangleArea = rectangleArea.withMaxY(
						rectangleArea.getMinY() + neededHeight);
		} else {
			final double margin = titleHeight + symbolSize;
			final double neededHeight = 2 * margin
					+ (maxInsidePortCount - 1) * spacing;
			final double currentHeight = rectangleArea.getHeight();
			if (neededHeight > currentHeight)
				this.rectangleArea = rectangleArea.withMaxY(
						rectangleArea.getMinY() + neededHeight);
		}
		final double innerGap = symbolSize * 3;
		final double neededWidth = maxLeftLabelWidth + maxRightLabelWidth
				+ symbolSize * 2 + labelGap * 4 + innerGap;
		final double titleWidth = getTitleAndAttributeWidth() + 10;
		final Map<Side, List<SvekNode>> outsidePorts = outsidePortsBySide(beforeResize);
		double outsideWidth = 0;
		for (Side side : new Side[] { Side.NORTH, Side.SOUTH })
			outsideWidth = Math.max(outsideWidth,
					totalSlotWidth(outsidePorts.get(side), stringBounder) + symbolSize * 2);
		final double minWidth = Math.max(Math.max(neededWidth, titleWidth), outsideWidth);
		final double currentWidth = rectangleArea.getWidth();
		if (hasBoardPorts == false && minWidth != currentWidth) {
			final double delta = (currentWidth - minWidth) / 2;
			this.rectangleArea = rectangleArea
					.addMinX(delta)
					.addMaxX(-delta);
		} else if (hasBoardPorts && minWidth > currentWidth) {
			final double delta = (minWidth - currentWidth) / 2;
			this.rectangleArea = rectangleArea
					.addMinX(-delta)
					.addMaxX(delta);
		}
		if (insidePortsRepositioned == false) {
			repositionInsidePortNodes();
			moveOutsidePortNodes(outsidePorts, stringBounder);
			insidePortsRepositioned = true;
		}
	}

	/**
	 * Ports labelled outside, still where Graphviz put them on the frontier of
	 * {@code before}, grouped by the side they sit on and sorted along it.
	 */
	private Map<Side, List<SvekNode>> outsidePortsBySide(RectangleArea before) {
		final Map<Side, List<SvekNode>> result = new HashMap<>();
		for (Side side : Side.values())
			result.put(side, new ArrayList<SvekNode>());
		for (SvekNode node : nodes) {
			if (node.getEntityPosition().isPort() == false)
				continue;
			if (EntityImagePort.hasInsideLabel(node.getEntity()))
				continue;
			final Side side = before.getClosestSide(node.getRectangleArea().getPointCenter());
			if (side != null)
				result.get(side).add(node);
		}
		for (Map.Entry<Side, List<SvekNode>> entry : result.entrySet()) {
			final boolean horizontal = entry.getKey() == Side.NORTH || entry.getKey() == Side.SOUTH;
			Collections.sort(entry.getValue(), new Comparator<SvekNode>() {
				public int compare(SvekNode a, SvekNode b) {
					return horizontal ? Double.compare(a.getMinX(), b.getMinX())
							: Double.compare(a.getMinY(), b.getMinY());
				}
			});
		}
		return result;
	}

	/** Room taken along a top or bottom edge by a port and its outside label. */
	private static double slotWidth(SvekNode node, StringBounder stringBounder) {
		final double labelGap = 5;
		double width = 2 * EntityPosition.RADIUS;
		if (node.getImage() instanceof EntityImagePort)
			width = Math.max(width,
					((EntityImagePort) node.getImage()).getMaxWidthFromLabelForEntryExit(stringBounder));
		return width + 2 * labelGap;
	}

	private static double totalSlotWidth(List<SvekNode> ports, StringBounder stringBounder) {
		double total = 0;
		for (SvekNode node : ports)
			total += slotWidth(node, stringBounder);
		return total;
	}

	/**
	 * The rectangle has just been resized for the inside-label ports, so the
	 * ports labelled outside are no longer on its frontier. Put each one back on
	 * the same side, in the same order: spread evenly along the top and bottom
	 * edges so their labels cannot overlap, and kept at the same relative height
	 * on the left and right edges.
	 */
	private void moveOutsidePortNodes(Map<Side, List<SvekNode>> outsidePorts, StringBounder stringBounder) {
		final double symbolSize = 2 * EntityPosition.RADIUS;
		for (Side side : new Side[] { Side.NORTH, Side.SOUTH }) {
			final List<SvekNode> ports = outsidePorts.get(side);
			if (ports.isEmpty())
				continue;
			final double y = side == Side.NORTH ? rectangleArea.getMinY() : rectangleArea.getMaxY();
			final double length = rectangleArea.getWidth() - 2 * symbolSize;
			final double extra = Math.max(0, length - totalSlotWidth(ports, stringBounder)) / ports.size();
			double cursor = rectangleArea.getMinX() + symbolSize + extra / 2;
			for (SvekNode node : ports) {
				final double slot = slotWidth(node, stringBounder);
				moveCenterTo(node, cursor + slot / 2, y);
				cursor += slot + extra;
			}
		}
		for (Side side : new Side[] { Side.WEST, Side.EAST }) {
			final double x = side == Side.WEST ? rectangleArea.getMinX() : rectangleArea.getMaxX();
			for (SvekNode node : outsidePorts.get(side)) {
				final double y = Math.max(rectangleArea.getMinY() + symbolSize,
						Math.min(rectangleArea.getMaxY() - symbolSize, node.getRectangleArea().getPointCenter().getY()));
				moveCenterTo(node, x, y);
			}
		}
	}

	private static void moveCenterTo(SvekNode node, double x, double y) {
		final XPoint2D center = node.getRectangleArea().getPointCenter();
		node.moveDelta(x - center.getX(), y - center.getY());
	}

	private void repositionInsidePortNodes() {
		final boolean hasBoardPorts = hasBoardPortNodes();
		final double symbolSize = 2 * EntityPosition.RADIUS;
		final double labelGap = 5;
		final double gap = labelGap * 3;
		final double spacing = EntityImagePort.getInsidePortSpacing();
		final double titleHeight = getTitleAndAttributeHeight();
		final double startY = rectangleArea.getMinY() + titleHeight + gap;

		final List<SvekNode> inputs = new ArrayList<>();
		final List<SvekNode> outputs = new ArrayList<>();
		for (SvekNode node : nodes) {
			if (node.getEntityPosition().isPort() == false)
				continue;
			if (EntityImagePort.hasInsideLabel(node.getEntity()) == false)
				continue;
			if (node.getEntityPosition().isInput())
				inputs.add(node);
			else
				outputs.add(node);
		}
		Collections.sort(inputs, new Comparator<SvekNode>() {
			public int compare(SvekNode a, SvekNode b) {
				return Double.compare(a.getMinY(), b.getMinY());
			}
		});
		Collections.sort(outputs, new Comparator<SvekNode>() {
			public int compare(SvekNode a, SvekNode b) {
				return Double.compare(a.getMinY(), b.getMinY());
			}
		});
		if (hasBoardPorts) {
			repositionBoardPorts(inputs, symbolSize, true);
			repositionBoardPorts(outputs, symbolSize, false);
		} else {
			for (int i = 0; i < inputs.size(); i++) {
				final SvekNode node = inputs.get(i);
				final double targetX = rectangleArea.getMinX() - symbolSize / 2;
				final double targetY = startY + i * spacing;
				node.moveDelta(targetX - node.getMinX(), targetY - node.getMinY());
			}
			for (int i = 0; i < outputs.size(); i++) {
				final SvekNode node = outputs.get(i);
				final double targetX = rectangleArea.getMaxX() - symbolSize / 2;
				final double targetY = startY + i * spacing;
				node.moveDelta(targetX - node.getMinX(), targetY - node.getMinY());
			}
		}
	}

	private void repositionBoardPorts(List<SvekNode> ports,
			double symbolSize, boolean isInput) {
		if (ports.isEmpty())
			return;
		final double titleHeight = getTitleAndAttributeHeight();
		final double margin = titleHeight + symbolSize;
		final double availableHeight = rectangleArea.getHeight() - 2 * margin;
		final double spacing = ports.size() > 1
				? availableHeight / (ports.size() - 1)
				: 0;
		final double targetX = isInput
				? rectangleArea.getMinX() - symbolSize / 2
				: rectangleArea.getMaxX() - symbolSize / 2;
		for (int i = 0; i < ports.size(); i++) {
			final SvekNode node = ports.get(i);
			final double targetY;
			if (ports.size() == 1)
				targetY = rectangleArea.getMinY() + margin
						+ availableHeight / 2;
			else
				targetY = rectangleArea.getMinY() + margin + i * spacing;
			node.moveDelta(targetX - node.getMinX(),
					targetY - node.getMinY());
		}
	}

	private boolean hasBoardPortNodes() {
		for (SvekNode node : nodes)
			if (node.getEntityPosition().isPort()
					&& EntityImagePort.isBoardPort(node.getEntity())
					&& EntityImagePort.hasInsideLabel(node.getEntity()) == false)
				return true;
		return false;
	}

	private boolean connectorsRepositioned;

	private void repositionConnectorGroups(StringBounder stringBounder) {
		if (connectorsRepositioned)
			return;

		final List<Cluster> connectors = new ArrayList<>();
		for (Cluster child : children)
			if (child.getGroup().getGroupType() == GroupType.CONNECTOR)
				connectors.add(child);

		if (connectors.isEmpty())
			return;

		connectorsRepositioned = true;

		final double connectorPadding = 10;
		final double pinSpacing = 30;
		final double pinSize = 12;
		final double connectorInternalPadding = 8;

		final Map<Side, List<Cluster>> bySide = new HashMap<>();
		for (Side s : Side.values())
			bySide.put(s, new ArrayList<Cluster>());

		for (Cluster connector : connectors) {
			final Side side = connector.getGroup().getConnectorSide();
			bySide.get(side != null ? side : Side.EAST).add(connector);
		}

		for (Map.Entry<Side, List<Cluster>> entry : bySide.entrySet()) {
			final Side side = entry.getKey();
			final List<Cluster> sideConnectors = entry.getValue();
			if (sideConnectors.isEmpty())
				continue;

			if (side == Side.EAST || side == Side.WEST)
				repositionConnectorsVertical(sideConnectors, side, pinSpacing, pinSize,
						connectorInternalPadding, connectorPadding, stringBounder);
			else
				repositionConnectorsHorizontal(sideConnectors, side, pinSpacing, pinSize,
						connectorInternalPadding, connectorPadding, stringBounder);
		}
	}

	private double getMaxPinLabelWidth(List<SvekNode> pins, StringBounder stringBounder) {
		double maxWidth = 0;
		for (SvekNode pin : pins) {
			if (pin.getImage() instanceof EntityImagePort) {
				final double w = ((EntityImagePort) pin.getImage()).getInsideLabelWidth(stringBounder);
				maxWidth = Math.max(maxWidth, w);
			}
		}
		return maxWidth;
	}

	private void repositionConnectorsVertical(List<Cluster> sideConnectors, Side side,
			double pinSpacing, double pinSize, double internalPad, double connectorPad,
			StringBounder stringBounder) {
		final double boardEdgeX = (side == Side.EAST)
				? rectangleArea.getMaxX() : rectangleArea.getMinX();
		final double labelGap = 5;

		double curY = rectangleArea.getMinY() + getTitleAndAttributeHeight() + connectorPad;

		for (Cluster connector : sideConnectors) {
			final List<SvekNode> pins = connector.getNodes();
			final int pinCount = Math.max(pins.size(), 1);
			final double titleHeight = connector.getTitleAndAttributeHeight();
			final double connectorHeight = internalPad * 2 + titleHeight
					+ (pinCount - 1) * pinSpacing + pinSize;
			final double maxLabelWidth = getMaxPinLabelWidth(pins, stringBounder);
			final double connectorWidth = Math.max(60,
					internalPad * 2 + pinSize + labelGap + maxLabelWidth);

			final double connectorX;
			if (side == Side.EAST)
				connectorX = boardEdgeX - connectorWidth / 2;
			else
				connectorX = boardEdgeX - connectorWidth / 2;

			final RectangleArea targetRect = new RectangleArea(
					connectorX, curY, connectorX + connectorWidth, curY + connectorHeight);

			moveClusterTo(connector, targetRect);

			final double pinStartY = curY + titleHeight + internalPad;
			final double pinX = connectorX + internalPad;
			for (int i = 0; i < pins.size(); i++) {
				final SvekNode pin = pins.get(i);
				final double targetPinY = pinStartY + i * pinSpacing;
				pin.moveDelta(pinX - pin.getMinX(), targetPinY - pin.getMinY());
			}

			this.rectangleArea = this.rectangleArea.merge(targetRect);

			curY += connectorHeight + connectorPad;
		}
	}

	private void repositionConnectorsHorizontal(List<Cluster> sideConnectors, Side side,
			double pinSpacing, double pinSize, double internalPad, double connectorPad,
			StringBounder stringBounder) {
		final double boardEdgeY = (side == Side.SOUTH)
				? rectangleArea.getMaxY() : rectangleArea.getMinY();
		final double labelGap = 5;

		double curX = rectangleArea.getMinX() + connectorPad;

		for (Cluster connector : sideConnectors) {
			final List<SvekNode> pins = connector.getNodes();
			final int pinCount = Math.max(pins.size(), 1);
			final double maxLabelWidth = getMaxPinLabelWidth(pins, stringBounder);
			final double effectivePinSpacing = Math.max(pinSpacing,
					maxLabelWidth + labelGap);
			final double titleHeight = connector.getTitleAndAttributeHeight();
			final double connectorWidth = internalPad * 2
					+ (pinCount - 1) * effectivePinSpacing + pinSize;
			final double connectorHeight = titleHeight + internalPad * 2 + pinSize
					+ labelGap + 14;

			final double connectorY;
			if (side == Side.SOUTH)
				connectorY = boardEdgeY - connectorHeight / 2;
			else
				connectorY = boardEdgeY - connectorHeight / 2;

			final RectangleArea targetRect = new RectangleArea(
					curX, connectorY, curX + connectorWidth, connectorY + connectorHeight);

			moveClusterTo(connector, targetRect);

			final double pinStartX = curX + internalPad;
			final double pinY = connectorY + titleHeight + internalPad;
			for (int i = 0; i < pins.size(); i++) {
				final SvekNode pin = pins.get(i);
				final double targetPinX = pinStartX + i * effectivePinSpacing;
				pin.moveDelta(targetPinX - pin.getMinX(), pinY - pin.getMinY());
			}

			this.rectangleArea = this.rectangleArea.merge(targetRect);

			curX += connectorWidth + connectorPad;
		}
	}

	private void moveClusterTo(Cluster cluster, RectangleArea target) {
		if (cluster.getRectangleArea() == null)
			return;
		cluster.rectangleArea = target;
		cluster.xyTitle = null;
	}

	private void drawSwinLinesState(UGraphic ug, HColor borderColor) {
		clusterHeader.getTitle().drawU(ug.apply(UTranslate.dx(xyTitle.x)));

		final ULine line = ULine.vline(rectangleArea.getHeight());
		ug = ug.apply(borderColor);
		ug.apply(UTranslate.dx(rectangleArea.getMinX())).draw(line);
		ug.apply(UTranslate.dx(rectangleArea.getMaxX())).draw(line);

	}

	// GroupPngMakerState

	private void drawUState(UGraphic ug, DiagramType diagramType, double rounded, double shadowing) {

		HColor borderColor = group.getColors().getColor(ColorType.LINE);
		final StyleBuilder styleBuilder = skinParam.getCurrentStyleBuilder();
		final HColorSet colorSet = skinParam.getIHtmlColorSet();
		if (borderColor == null) {
			borderColor = EntityImageStateCommon.getStyleState(group.getStereotype(), styleBuilder)
					.value(PName.LineColor).asColor(colorSet);
		}

		HColor northBackcolor = group.getColors().getColor(ColorType.BACK);
		HColor centerBackColor = northBackcolor;
		HColor southBackcolor = northBackcolor;
		if (northBackcolor == null) {
			northBackcolor = styleBuilder
					.getMergedStyle(
							EntityImageStateCommon.STYLE.add(SName.name).withStereotype(group.getStereotype()))
					.value(PName.BackGroundColor).asColor(colorSet);
			centerBackColor = styleBuilder.getMergedStyle(EntityImageStateCommon.STYLE.add(SName.description)
					.withStereotype(group.getStereotype())).value(PName.BackGroundColor).asColor(colorSet);
			southBackcolor = styleBuilder
					.getMergedStyle(
							EntityImageStateCommon.STYLE.add(SName.body).withStereotype(group.getStereotype()))
					.value(PName.BackGroundColor).asColor(colorSet);
		}

		final TextBlock attribute = ((Entity) group).getStateDescription(skinParam);
		final double attributeHeight = attribute.calculateDimension(ug.getStringBounder()).getHeight();
		if (rectangleArea.getDimension().getWidth() == 0) {
			System.err.println("Cluster::drawUState issue");
			return;
		}

		UStroke stroke = group.getColors().getSpecificLineStroke();
		if (stroke == null) {
			final StyleBuilder styleBuilder4 = skinParam.getCurrentStyleBuilder();
			stroke = EntityImageStateCommon.getStyleState(group.getStereotype(), styleBuilder4).getStroke();
		}

		final double descriptionHeight = attributeHeight + (attributeHeight > 0 ? IEntityImage.MARGIN : 0);

		final double nameHeight = clusterHeader.getTitle().calculateDimension(ug.getStringBounder()).getHeight()
				+ IEntityImage.MARGIN;

		final RoundedContainer r = new RoundedContainer(borderColor, rectangleArea.getDimension(), nameHeight,
				descriptionHeight, northBackcolor, centerBackColor, southBackcolor, stroke, rounded, shadowing);

		r.drawU(ug.apply(rectangleArea.getPosition()));

		clusterHeader.getTitleHorizontalAlignment().draw(
				ug.apply(new UTranslate(rectangleArea.getMinX(), xyTitle.getY())), clusterHeader.getTitle(),
				IEntityImage.MARGIN, 0, rectangleArea.getWidth());

		if (attributeHeight > 0)
			attribute.drawU(ug.apply(new UTranslate(rectangleArea.getMinX() + IEntityImage.MARGIN,
					rectangleArea.getMinY() + nameHeight + IEntityImage.MARGIN / 2.0)));

		final Stereotype stereotype = group.getStereotype();
		final boolean withSymbol = stereotype != null && stereotype.isWithOOSymbol();
		if (withSymbol)
			EntityImageState.drawSymbol(ug.apply(borderColor), rectangleArea.getMaxX(), rectangleArea.getMaxY());

	}

	public void setPosition(XPoint2D min, XPoint2D max) {
		this.rectangleArea = RectangleArea.build(min, max);
	}

	public boolean printCluster1(StringBuilder sb, Collection<SvekEdge> lines, StringBounder stringBounder) {
		final List<SvekNode> tmp = getNodesOrderedTop(lines);
		if (tmp.size() == 0)
			return false;
		for (SvekNode node : tmp)
			node.appendShape(sb, stringBounder);

		return true;

	}

	private int togetherCounter = 0;

	private void printTogether(Together together, Collection<Together> otherTogethers, StringBuilder sb,
			List<SvekNode> nodesOrderedWithoutTop, StringBounder stringBounder, Collection<SvekEdge> lines,
			DotMode dotMode, GraphvizVersion graphvizVersion, DiagramType type) {
		sb.append("subgraph " + getClusterId() + "t" + togetherCounter + " {\n");
		for (SvekNode node : nodesOrderedWithoutTop)
			if (node.getTogether() == together)
				node.appendShape(sb, stringBounder);

		for (Cluster child : children)
			if (child.group.getTogether() == together)
				child.printInternal(sb, lines, stringBounder, dotMode, graphvizVersion, type);

		for (Together otherTogether : otherTogethers)
			if (otherTogether.getParent() == together)
				printTogether(otherTogether, otherTogethers, sb, nodesOrderedWithoutTop, stringBounder, lines, dotMode,
						graphvizVersion, type);

		sb.append("}\n");
		togetherCounter++;

	}

	public SvekNode printCluster2(StringBuilder sb, Collection<SvekEdge> lines, StringBounder stringBounder,
			DotMode dotMode, GraphvizVersion graphvizVersion, DiagramType type) {

		SvekNode added = null;
		final Collection<Together> togethers = new LinkedHashSet<>();
		final List<SvekNode> nodesOrderedWithoutTop = getNodesOrderedWithoutTop(lines);
		for (SvekNode node : nodesOrderedWithoutTop) {
			final Together together = node.getTogether();
			if (together == null)
				node.appendShape(sb, stringBounder);
			else
				addTogetherWithParents(togethers, together);

			added = node;
		}
		for (Cluster child : children)
			if (child.group.getTogether() != null)
				addTogetherWithParents(togethers, child.group.getTogether());

		for (Together together : togethers)
			if (together.getParent() == null)
				printTogether(together, togethers, sb, nodesOrderedWithoutTop, stringBounder, lines, dotMode,
						graphvizVersion, type);

		if (skinParam.useRankSame() && dotMode != DotMode.NO_LEFT_RIGHT_AND_XLABEL
				&& graphvizVersion.ignoreHorizontalLinks() == false)
			appendRankSame(sb, lines);

		for (Cluster child : children)
			if (child.group.getTogether() == null)
				child.printInternal(sb, lines, stringBounder, dotMode, graphvizVersion, type);

		return added;
	}

	private static void addTogetherWithParents(Collection<Together> collection, Together together) {
		Together t = together;
		while (t != null) {
			collection.add(t);
			t = t.getParent();
		}
	}

	public void printCluster3_forKermor(StringBuilder sb, Collection<SvekEdge> lines, StringBounder stringBounder,
			DotMode dotMode, GraphvizVersion graphvizVersion, DiagramType type) {
		final List<SvekNode> tmp = getNodes(EntityPosition.getNormals());

		if (tmp.size() == 0) {
			sb.append(getClusterId() + "empty [shape=point,label=\"\"];");
			SvekUtils.println(sb);
		} else {
			for (SvekNode node : tmp)
				node.appendShape(sb, stringBounder);
		}

		for (Cluster child : getChildren())
			child.printInternal(sb, lines, stringBounder, dotMode, graphvizVersion, type);
	}

	private void printInternal(StringBuilder sb, Collection<SvekEdge> lines, StringBounder stringBounder,
			DotMode dotMode, GraphvizVersion graphvizVersion, DiagramType type) {
		new ClusterDotString(this, skinParam).printInternal(sb, lines, stringBounder, dotMode, graphvizVersion, type);
	}

	private void appendRankSame(StringBuilder sb, Collection<SvekEdge> lines) {
		for (String same : getRankSame(lines)) {
			sb.append(same);
			SvekUtils.println(sb);
		}
	}

	private Set<String> getRankSame(Collection<SvekEdge> lines) {
		final Set<String> rankSame = new HashSet<>();
		for (SvekEdge l : lines) {
			if (l.hasEntryPoint())
				continue;

			final String startUid = l.getStartUidPrefix();
			final String endUid = l.getEndUidPrefix();
			if (isInCluster(startUid) && isInCluster(endUid)) {
				final String same = l.rankSame();
				if (same != null)
					rankSame.add(same);

			}
		}
		return rankSame;
	}

	private boolean isInCluster(String uid) {
		for (SvekNode node : nodes)
			if (node.getUid().equals(uid))
				return true;

		return false;
	}

	public String getClusterId() {
		return "cluster" + color;
	}

	static String getSpecialPointId(Entity group) {
		return CENTER_ID + group.getUid();
	}

	String getMinPoint(DiagramType type) {
		if (skinParam.useSwimlanes(type))
			return "minPoint" + color;

		return null;
	}

	String getMaxPoint(DiagramType type) {
		if (skinParam.useSwimlanes(type))
			return "maxPoint" + color;

		return null;
	}

	public boolean isLabel() {
		return getTitleAndAttributeHeight() > 0 || getTitleAndAttributeWidth() > 0;
	}

	int getColor() {
		return color;
	}

	int getTitleColor() {
		return colorTitle;
	}

	private final HColor getBackColor(Style style) {
		if (group.isRoot())
			return null;

		final HColor result = group.getColors().getColor(ColorType.BACK);
		if (result != null)
			return result;

		return style.value(PName.BackGroundColor).asColor(skinParam.getIHtmlColorSet());
	}

	boolean isClusterOf(Entity ent) {
		if (ent.isGroup() == false)
			return false;

		return group == ent;
	}

	public static HColor getBackColor(HColor backColor, Stereotype stereotype, SName styleName, USymbol symbol,
			StyleBuilder styleBuilder, HColorSet colorSet, GroupType groupType) {

		final Style style = styleBuilder
				.getMergedStyle(getDefaultStyleDefinition(styleName, symbol, groupType).withStereotype(stereotype));
		if (backColor == null)
			backColor = style.value(PName.BackGroundColor).asColor(colorSet);

		if (backColor == null || backColor.equals(HColors.transparent()))
			backColor = HColors.transparent();

		return backColor;
	}

	public final int getColorNoteTop() {
		return colorNoteTop;
	}

	public final int getColorNoteBottom() {
		return colorNoteBottom;
	}

	public XDimension2D getTitleDimension(StringBounder stringBounder) {
		return clusterHeader.getTitle().calculateDimension(stringBounder);
	}

	public MagneticBorder getMagneticBorder() {

		if (group.getUSymbol() == null && group.getGroupType() != GroupType.PACKAGE)
			return new MagneticBorderNone();

		final USymbol uSymbol = group.getUSymbol();
		PackageStyle packageStyle = group.getPackageStyle();
		if (packageStyle == null)
			packageStyle = skinParam.packageStyle();

		final DiagramType diagramType = DiagramType.CLASS;

		final Style style = skinParam.getCurrentStyleBuilder().getMergedStyle(getDefaultStyleDefinition(
				diagramType.getStyleName(), uSymbol, group.getGroupType()).withStereotype(group.getStereotype()));

		final UStroke stroke = getStrokeInternal(group, style);

		final ClusterDecoration decoration = new ClusterDecoration(packageStyle, group.getUSymbol(),
				clusterHeader.getTitle(), clusterHeader.getStereo(), rectangleArea, stroke);

		final TextBlock textBlock = decoration.getTextBlock(HColors.BLACK, HColors.BLACK, 0, 0,
				skinParam.getHorizontalAlignment(AlignmentParam.packageTitleAlignment, null, false, null),
				skinParam.getStereotypeAlignment(), 0);

		final MagneticBorder orig = textBlock.getMagneticBorder();

		return new MagneticBorder() {
			public UTranslate getForceAt(StringBounder stringBounder, XPoint2D position) {
				return orig.getForceAt(stringBounder,
						position.move(-rectangleArea.getMinX(), -rectangleArea.getMinY()));
			}
		};
	}

}

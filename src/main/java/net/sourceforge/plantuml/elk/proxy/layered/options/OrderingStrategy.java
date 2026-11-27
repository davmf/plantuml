package net.sourceforge.plantuml.elk.proxy.layered.options;

import net.sourceforge.plantuml.elk.proxy.ElkObjectProxy;
import net.sourceforge.plantuml.elk.proxy.Reflect;

public enum OrderingStrategy implements ElkObjectProxy {

	NONE, NODES_AND_EDGES, PREFER_EDGES, PREFER_NODES;

	@Override
	public Enum getTrueObject() {
		return Reflect.getEnum("org.eclipse.elk.alg.layered.options.OrderingStrategy", name());
	}

}

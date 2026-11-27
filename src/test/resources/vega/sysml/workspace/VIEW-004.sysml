package 'VIEW-004' {
    private import 'TRK-BEH'::*;

    view <'VIEW-004'> 'Behaviour, laid out' : StateTransitionView {
        @StrictDocWorkspace::DiagramView {
            options = "";
            plantuml = "";
            layout = "'BEH-001'::top::init first\n'BEH-001'::top::idle left of 'BEH-001'::top::heating\n'BEH-001'::top::removed last";
        }
        expose 'BEH-001';
    }
}

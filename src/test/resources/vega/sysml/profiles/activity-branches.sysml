package Branchy {
  doc /* Guarded edges out of check() become a decision that merges
     * before notify(); notify()'s two unguarded edges become a fork,
     * joined before the end. */

  private import ActivityProfile::*;
  part activity : Activity {
    :>> name = "Branching";
    part :>> rootActions {
      part a : Action { :>> name = "check()"; }
      part b : Action { :>> name = "accept()"; }
      part c : Action { :>> name = "reject()"; }
      part d : Action { :>> name = "notify()"; }
      part e : Action { :>> name = "log()"; }
      part f : Action { :>> name = "archive()"; }
    }
    connection e1 : ActivityEdge { :>> kind = FlowKind::controlFlow; :>> guard = "valid";
      connect source to rootActions.a.outgoing; connect target to rootActions.b.incoming; }
    connection e2 : ActivityEdge { :>> kind = FlowKind::controlFlow; :>> guard = "invalid";
      connect source to rootActions.a.outgoing; connect target to rootActions.c.incoming; }
    connection e3 : ActivityEdge { :>> kind = FlowKind::controlFlow;
      connect source to rootActions.b.outgoing; connect target to rootActions.d.incoming; }
    connection e4 : ActivityEdge { :>> kind = FlowKind::controlFlow;
      connect source to rootActions.c.outgoing; connect target to rootActions.d.incoming; }
    connection e5 : ActivityEdge { :>> kind = FlowKind::controlFlow;
      connect source to rootActions.d.outgoing; connect target to rootActions.e.incoming; }
    connection e6 : ActivityEdge { :>> kind = FlowKind::controlFlow;
      connect source to rootActions.d.outgoing; connect target to rootActions.f.incoming; }
  }
}

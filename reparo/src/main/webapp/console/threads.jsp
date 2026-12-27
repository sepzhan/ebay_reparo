<%@page import="java.util.*"%>
<%@page import="java.lang.Thread.State"%>
<%@page import="java.lang.management.ThreadMXBean"%>
<%@page import="java.lang.management.ManagementFactory"%>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Service Threads</h2>
<%
ThreadMXBean threads = ManagementFactory.getThreadMXBean();
out.print("<hr/>Thread-Dump At:" + (new java.util.Date()).toString() + "<br/><hr/>");
Map map = Thread.getAllStackTraces();
Iterator itr = map.keySet().iterator();
while (itr.hasNext()) {
    Thread t = (Thread)itr.next();
    long cpuNanoSec = threads.getThreadCpuTime(t.getId());
    StackTraceElement[] elem = (StackTraceElement[])map.get(t);

    out.print("\"" + t.getName() + "\"");
    out.print(" Priority=" + t.getPriority());
    out.print(" Thread Id=" + t.getId());
    out.print(" CPUms=" + (cpuNanoSec/ 1000));
    State s = t.getState();
    String state = null;
    String color = "#000000";
    switch(s) {
        case NEW: state ="NEW"; color = "#00ff00"; break;
        case BLOCKED: state = "BLOCKED"; color = "#ff0000"; break;
        case RUNNABLE: state = "RUNNABLE"; color = "#00ff00"; break;
        case TERMINATED: state = "TERMINATED"; break;
        case TIMED_WAITING: state = "TIME WAITING"; color = "#FCA742"; break;
        case WAITING: state = "WAITING"; color = "#CC6666"; break;
    }
    out.print("<font color=\"" + color + "\"> In State : ");
    out.println(state + "</font><br/>");
    for (int i=0; i < elem.length; i++) {
        out.println("  at ");
        out.print(elem[i].toString());
        out.println("<br/>");
    }
    out.println("<hr/>");
}
out.print("<hr/>FINISHED");
%>
</div>
<%@include file="footer.jsp"%>

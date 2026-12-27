<%@page import="java.io.*" %>
<%@page import="java.util.*" %>
<%@page import="java.text.*" %>
<%@page import="com.ebay.cloud.reparo.config.*" %>
<%@page import="com.ebay.cloud.reparo.timer.*" %>
<%@page import="com.ebay.cloud.reparo.spc.SPCApi" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Counters</h2>
<%
    String type = request.getParameter("type");
    List<String> timers = RollingTimer.getAllTimerNames();
    List<String> spcs = SPCApi.SPCCounter.getSpcCounterNames();
    Boolean firstLine = true;
    for (String name : RollingCounter.getAllCounterNames())
    {
        if ((type != null) && !name.startsWith(type))
            continue;
        if ((type == null) && timers.contains(name)) 
            continue;
        if(spcs.contains(name)){
        	continue;
        }
        if(!firstLine) {
        	out.write("<br/ ><hr />");
        }
        Chart c = new Chart("counter", name);
        c.generate(out);
        firstLine = false;
    }
%>
</div>
<%@include file="footer.jsp"%>
